package dev.deritu.blockgine;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.asset.ModelData;
import dev.deritu.blockgine.asset.ModelImporter;
import dev.deritu.blockgine.core.Engine;
import dev.deritu.blockgine.core.EngineModule;
import dev.deritu.blockgine.core.EventBus;
import dev.deritu.blockgine.core.ResourceId;
import dev.deritu.blockgine.core.SaveStore;
import dev.deritu.blockgine.input.InputMap;
import dev.deritu.blockgine.plugin.Permission;
import dev.deritu.blockgine.plugin.Plugin;
import dev.deritu.blockgine.plugin.PluginContext;
import dev.deritu.blockgine.plugin.PluginHost;
import dev.deritu.blockgine.plugin.PluginManifest;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CoreTest {
    private final List<String> log = new ArrayList<>();

    private EngineModule module(String id, String... needs) {
        return new EngineModule() {
            public String id() {
                return id;
            }

            public List<String> dependsOn() {
                return List.of(needs);
            }

            public void start(Engine engine) {
                if (id.equals("bad")) throw new IllegalStateException("boom");
                log.add("+" + id);
            }

            public void stop() {
                log.add("-" + id);
            }
        };
    }

    @Test
    void modulesStartInOrderAndStopBackwards() {
        Engine engine = new Engine().add(module("render", "assets")).add(module("assets"));
        engine.start();
        engine.stop();
        assertEquals(List.of("+assets", "+render", "-render", "-assets"), log);
        assertThrows(IllegalStateException.class, () -> new Engine().add(module("a", "b")).add(module("b", "a")).start());
        assertThrows(IllegalStateException.class, () -> new Engine().add(module("a", "missing")).start());
        log.clear();
        assertThrows(IllegalStateException.class, () -> new Engine().add(module("a")).add(module("bad", "a")).start());
        assertEquals(List.of("+a", "-a"), log);
    }

    @Test
    void resourceIdsCannotEscape() {
        assertEquals("a:b/c.glb", ResourceId.parse("a:b/c.glb").toString());
        for (String bad : List.of("a:../b", "a:/b", "a:b/../../c", "a:C:/x", "a:b\\c", "nocolon", "a:", "a:.hidden")) {
            assertThrows(IllegalArgumentException.class, () -> ResourceId.parse(bad), bad);
        }
    }

    @Test
    void assetVersionFollowsTheContent(@TempDir Path folder) throws Exception {
        AssetDatabase assets = new AssetDatabase();
        assets.mount("t", AssetDatabase.folder(folder));
        Files.writeString(folder.resolve("m.mtl"), "newmtl a\nKd 1 0 0\n");
        Files.writeString(folder.resolve("m.obj"), "mtllib m.mtl\nv 0 0 0\nv 1 0 0\nv 0 1 0\nusemtl a\nf 1 2 3\n");
        ResourceId id = ResourceId.parse("t:m.obj"), mtl = ResourceId.parse("t:m.mtl");
        ModelData first = assets.model(id);
        assertSame(first, assets.model(id));
        assertEquals(Set.of(mtl), assets.entry(id).dependencies());
        assertEquals(1, assets.register(id).version());
        Files.writeString(folder.resolve("m.mtl"), "newmtl a\nKd 0 1 0\n");
        assertEquals(2, assets.register(mtl).version());
        assertNotSame(first, assets.model(id), "changing the material must reload the model");
        assertEquals(1, assets.model(id).materials.get(assets.model(id).primitives.getFirst().material()).green());
    }

    static class Save {
        int coins = 3;
    }

    @Test
    void savesSurviveAndBrokenOnesAreSetAside(@TempDir Path folder) throws Exception {
        SaveStore store = new SaveStore(folder);
        assertNull(store.load("one", Save.class));
        Save save = new Save();
        save.coins = 42;
        store.save("one", save);
        assertEquals(42, store.load("one", Save.class).coins);
        Files.writeString(folder.resolve("one.json"), "{broken");
        assertNull(store.load("one", Save.class));
        assertTrue(Files.exists(folder.resolve("one.broken")));
        assertThrows(IllegalArgumentException.class, () -> store.save("../x", save));
    }

    @Test
    void nobodyWaitsForTheDiskToReadWhatIsOnItsWay(@TempDir Path folder) throws Exception {
        java.util.ArrayDeque<Runnable> work = new java.util.ArrayDeque<>();
        SaveStore store = new SaveStore(folder, work::add);
        for (int i = 1; i <= 2; i++) {
            Save save = new Save();
            save.coins = i;
            store.saveLater("one", save);
        }
        var after = store.later(() -> Files.exists(folder.resolve("one.json")));
        Save read = store.load("one", Save.class);
        assertEquals(2, read.coins);
        read.coins = 9;
        assertEquals(2, store.load("one", Save.class).coins, "each one gets its own");
        assertFalse(Files.exists(folder.resolve("one.json")) || after.isDone());
        work.poll().run();
        assertEquals(2, store.load("one", Save.class).coins, "not the older one, which is the one on the disk");
        while (!work.isEmpty()) work.poll().run();
        store.finish();
        assertTrue(after.join(), "in the order of the calls");
        assertEquals(2, new SaveStore(folder).load("one", Save.class).coins);
    }

    @Test
    void aFileThatCannotBeWrittenKeepsTheOneFromBefore(@TempDir Path folder) throws Exception {
        Files.createDirectories(folder.resolve("one.txt/inside"));
        assertThrows(java.io.UncheckedIOException.class, () -> SaveStore.write(folder.resolve("one.txt"), "new"));
        try (var files = Files.list(folder)) {
            assertEquals(List.of("one.txt"), files.map(f -> f.getFileName().toString()).toList());
        }
        SaveStore store = new SaveStore(folder);
        var failed = store.later(() -> {
            throw new IllegalStateException("full");
        });
        store.finish();
        assertTrue(failed.isCompletedExceptionally(), "whoever asked hears of it, and the rest goes on");
    }

    @Test
    void laterSavesKeepTheirOrderAndAreThereWhenAsked(@TempDir Path folder) throws Exception {
        SaveStore store = new SaveStore(folder);
        for (int i = 1; i <= 50; i++) {
            Save save = new Save();
            save.coins = i;
            store.saveLater("one", save);
        }
        assertEquals(50, store.load("one", Save.class).coins);
        store.saveLater("one", new Save());
        store.delete("one");
        assertNull(store.load("one", Save.class));
        store.saveLater("two", java.util.Map.of("impossible", String.class));
        store.saveLater("three", new Save());
        store.finish();
        assertNotNull(store.load("three", Save.class), "one that fails does not stop the rest");
        assertThrows(IllegalArgumentException.class, () -> store.saveLater("../x", new Save()));
        try (var files = Files.list(folder)) {
            assertTrue(files.noneMatch(f -> f.toString().endsWith(".tmp")));
        }
    }

    @Test
    void inputContextsAndRebinding() {
        InputMap input = new InputMap().bind("game", "jump", "key.space").bind("game", "fire", "key.f").bind("menu", "ok", "key.space");
        input.press("key.space");
        assertTrue(input.down("jump") && input.pressed("jump") && !input.down("ok"));
        input.release("key.space");
        assertTrue(input.pressed("jump"), "a quick tap must not get lost");
        input.endFrame();
        assertFalse(input.pressed("jump"));
        input.rebind("jump", "key.f");
        input.press("key.f");
        assertTrue(input.down("jump") && !input.down("fire"));
        input.context("menu");
        assertFalse(input.down("jump"));
    }

    private static final ModelImporter FAKE = new ModelImporter() {
        public List<String> extensions() {
            return List.of("fake");
        }

        public ModelData load(String name, byte[] file, Siblings siblings) {
            return new ModelData(name);
        }
    };

    private static PluginManifest manifest(String id, String engine, List<String> needs, List<Permission> permissions) {
        return new PluginManifest(id, id, "1.0", engine, "x.Main", needs, permissions);
    }

    @Test
    void pluginsOnlyDoWhatWasGranted() {
        AssetDatabase assets = new AssetDatabase();
        assets.mount("t", path -> new byte[1]);
        EventBus events = new EventBus();
        PluginHost host = new PluginHost(assets, events);
        Plugin adds = context -> {
            context.addImporter(FAKE);
            context.on(String.class, log::add);
        };
        ResourceId id = ResourceId.parse("t:a.fake");
        var all = List.of(Permission.IMPORTERS, Permission.EVENTS);
        assertThrows(SecurityException.class, () -> host.add(manifest("p", "0.1", null, all), adds, Set.of(Permission.EVENTS)));
        assertThrows(SecurityException.class, () -> host.add(manifest("p", "0.1", null, List.of(Permission.IMPORTERS)), adds, Set.of(Permission.IMPORTERS)));
        assertThrows(RuntimeException.class, () -> assets.model(id), "a plugin that failed must leave nothing behind");
        assertThrows(IllegalStateException.class, () -> host.add(manifest("p", "9.0", null, null), context -> {}, Set.of()));
        assertThrows(IllegalStateException.class, () -> host.add(manifest("p", "0.1", List.of("other"), null), context -> {}, Set.of()));
        host.add(manifest("p", "0.1", null, all), adds, Set.copyOf(all));
        host.add(manifest("q", "0.1", List.of("p"), null), context -> {}, Set.of());
        assertNotNull(assets.model(id));
        events.post("hello");
        host.unload("p");
        events.post("bye");
        assertEquals(List.of("hello"), log);
        assertTrue(host.loaded().isEmpty(), "the plugin that needed it goes too");
        assertThrows(RuntimeException.class, () -> assets.model(ResourceId.parse("t:b.fake")));
    }

    /** Public and with a no-argument constructor, as a real plugin. */
    public static class JarPlugin implements Plugin {
        @Override
        public void enable(PluginContext context) {
            context.addImporter(FAKE);
        }
    }

    @Test
    void loadsAPluginFromAJar(@TempDir Path folder) throws Exception {
        Path jar = folder.resolve("p.jar");
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar))) {
            out.putNextEntry(new JarEntry("blockgine-plugin.json"));
            out.write(("{\"id\":\"jar\",\"version\":\"1\",\"engine\":\"0.1.0\",\"main\":\"" + JarPlugin.class.getName() + "\",\"permissions\":[\"IMPORTERS\",\"FULL_ACCESS\"]}").getBytes());
        }
        AssetDatabase assets = new AssetDatabase();
        assets.mount("t", path -> new byte[1]);
        PluginHost host = new PluginHost(assets, new EventBus());
        // Its class is that of the test and not in the jar, so it cannot be contained.
        assertEquals(List.of(Permission.IMPORTERS, Permission.FULL_ACCESS), PluginHost.inspect(jar).permissions());
        assertThrows(SecurityException.class, () -> host.load(jar, Set.of()));
        assertThrows(SecurityException.class, () -> host.load(jar, Set.of(Permission.IMPORTERS)));
        host.load(jar, Set.of(Permission.IMPORTERS, Permission.FULL_ACCESS));
        assertNotNull(assets.model(ResourceId.parse("t:a.fake")));
        host.unload("jar");
        Files.delete(jar);
    }
}
