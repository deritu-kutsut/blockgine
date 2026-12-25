package dev.deritu.blockgine;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.asset.AssetException;
import dev.deritu.blockgine.asset.ModelData;
import dev.deritu.blockgine.asset.ModelImporter;
import dev.deritu.blockgine.core.EventBus;
import dev.deritu.blockgine.core.ResourceId;
import dev.deritu.blockgine.core.SaveStore;
import dev.deritu.blockgine.logic.LevelLogic;
import dev.deritu.blockgine.logic.Mover;
import dev.deritu.blockgine.logic.ServerComponent;
import dev.deritu.blockgine.physics.Body;
import dev.deritu.blockgine.physics.PhysicsWorld;
import dev.deritu.blockgine.plugin.Extensions;
import dev.deritu.blockgine.plugin.Plugin;
import dev.deritu.blockgine.plugin.PluginContext;
import dev.deritu.blockgine.plugin.PluginFolder;
import dev.deritu.blockgine.plugin.PluginFolder.State;
import dev.deritu.blockgine.plugin.PluginHost;
import dev.deritu.blockgine.plugin.PluginManifest;
import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.scene.SceneSerializer;
import dev.deritu.blockgine.scene.UnknownComponentException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PluginFolderTest {
    /** What the plugins of the test did. */
    private static final List<String> RAN = new ArrayList<>();

    public static class Simple implements Plugin {
        @Override
        public void enable(PluginContext context) {
            RAN.add("+simple");
        }

        @Override
        public void disable() {
            RAN.add("-simple");
        }
    }

    public static class Throws implements Plugin {
        @Override
        public void enable(PluginContext context) {
            context.addItem("left behind", e -> {});
            throw new IllegalStateException("no\nluck");
        }
    }

    public static class Broken implements Plugin {
        @Override
        public void enable(PluginContext context) {
            throw new NoClassDefFoundError("some/Library");
        }
    }

    public static class Pulse extends Component implements ServerComponent {
        public String signal = "";
        public int ticks;
        private transient int left = -1;

        @Override
        public void tick(float seconds, Consumer<String> send) {
            if (left < 0) left = ticks;
            if (--left == 0) send.accept(signal);
        }

        @Override
        public void hear(String signal) {
            if (signal.equals("break")) throw new NoSuchMethodError("old engine");
            RAN.add(signal);
        }
    }

    public static class NoDefault extends Component {
        public NoDefault(int needed) {}
    }

    public static class Full implements Plugin {
        @Override
        public void enable(PluginContext context) {
            for (Runnable wrong : List.<Runnable>of(() -> context.addComponent("mover", Mover.class), () -> context.addComponent("a:b", Pulse.class),
                    () -> context.addComponent("none", NoDefault.class), () -> context.addImporter(new Fake("glb")))) {
                assertThrows(RuntimeException.class, wrong::run);
            }
            context.addComponent("pulse", Pulse.class);
            assertThrows(IllegalArgumentException.class, () -> context.addComponent("again", Pulse.class));
            context.addItem("beat", e -> e.add(new Pulse()));
            context.addImporter(new Fake("fake"));
            context.on(String.class, text -> {
                RAN.add(text);
                throw new IllegalStateException("a listener that fails");
            });
        }
    }

    private record Fake(String extension) implements ModelImporter {
        @Override
        public List<String> extensions() {
            return List.of(extension);
        }

        @Override
        public ModelData load(String name, byte[] file, Siblings siblings) {
            if (file.length == 0) throw new NoClassDefFoundError("x");
            return new ModelData(name);
        }
    }

    @TempDir
    Path root;
    private Path folder;
    private final Extensions extensions = new Extensions();
    private final EventBus events = new EventBus();
    private PluginFolder plugins;

    @BeforeEach
    void open() throws IOException {
        RAN.clear();
        folder = Files.createDirectories(root.resolve("plugins"));
        reopen();
    }

    @AfterEach
    void close() {
        plugins.close();
    }

    private void reopen() {
        if (plugins != null) plugins.close();
        plugins = new PluginFolder(folder, new SaveStore(root.resolve("saves")), new PluginHost(new AssetDatabase(extensions), events));
        plugins.scan();
    }

    private void jar(String file, String manifest) throws IOException {
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(folder.resolve(file)))) {
            out.putNextEntry(new JarEntry("blockgine-plugin.json"));
            out.write(manifest.getBytes());
        }
    }

    /** The classes are those of this test and not in the jar, so none of these plugins is contained. */
    private void jar(String id, Class<?> main, String more) throws IOException {
        more = more.contains("\"permissions\":[") ? more.replace("\"permissions\":[", "\"permissions\":[\"FULL_ACCESS\",") : more + ",\"permissions\":[\"FULL_ACCESS\"]";
        jar(id + ".jar", "{\"id\":\"" + id + "\",\"version\":\"1\",\"engine\":\"0.1.0\",\"main\":\"" + main.getName() + "\"" + more + "}");
    }

    private PluginFolder.Entry entry(String id) {
        return plugins.entries().stream().filter(e -> e.file().equals(id + ".jar")).findFirst().orElseThrow();
    }

    private void failed(String id, String reason) {
        assertEquals(State.FAILED, entry(id).state());
        assertTrue(entry(id).reason().contains(reason), entry(id).reason());
        assertFalse(entry(id).canAccept());
    }

    @Test
    void nothingRunsUntilItIsAcceptedAndAChangeAsksAgain() throws IOException {
        jar("simple", Simple.class, "");
        plugins.scan();
        assertEquals(State.WAITING, entry("simple").state());
        reopen();
        assertEquals(List.of(), RAN);
        plugins.accept("simple.jar");
        assertEquals(State.ON, entry("simple").state());
        plugins.scan();
        assertEquals(List.of("+simple"), RAN, "looking again does not start it twice");
        reopen();
        assertEquals(List.of("+simple", "-simple", "+simple"), RAN, "the answer is remembered");
        // The jar is not in use, so it can be replaced while the plugin runs.
        jar("simple", Simple.class, ",\"permissions\":[\"EVENTS\"]");
        plugins.scan();
        assertEquals(State.WAITING, entry("simple").state());
        assertFalse(entry("simple").reason().isEmpty());
        assertEquals("-simple", RAN.getLast());
        reopen();
        assertEquals(4, RAN.size(), "the new one does not run");
        // What changes after the person saw it does not run either.
        jar("simple", Simple.class, ",\"permissions\":[\"IMPORTERS\"]");
        plugins.accept("simple.jar");
        failed("simple", "just changed");
        assertEquals(4, RAN.size());
        plugins.scan();
        assertEquals(State.WAITING, entry("simple").state());
        plugins.accept("simple.jar");
        plugins.turnOff("simple.jar");
        reopen();
        assertEquals(State.OFF, entry("simple").state());
        assertEquals("-simple", RAN.getLast());
        plugins.accept("simple.jar");
        assertEquals(State.ON, entry("simple").state());
        plugins.forget("simple.jar");
        assertEquals(State.WAITING, entry("simple").state());
        assertEquals("", entry("simple").reason());
        plugins.accept("simple.jar");
        Files.delete(folder.resolve("simple.jar"));
        plugins.scan();
        assertEquals("-simple", RAN.getLast(), "without its jar it stops");
        assertEquals(List.of(), plugins.entries());
    }

    @Test
    void damagedAnswersAreNoAnswer() throws IOException {
        jar("simple", Simple.class, "");
        for (String text : List.of("{", "{\"plugins\":null}", "{\"plugins\":{\"simple\":null}}", "{\"plugins\":{\"simple\":{\"on\":true}}}")) {
            Files.createDirectories(root.resolve("saves"));
            Files.writeString(root.resolve("saves/plugins.json"), text);
            reopen();
            assertEquals(State.WAITING, entry("simple").state(), text);
        }
        assertEquals(List.of(), RAN);
    }

    @Test
    void eachFailureHasItsReason() throws IOException {
        Files.writeString(folder.resolve("damaged.jar"), "not a jar");
        Files.writeString(folder.resolve("notes.txt"), "not even close");
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(folder.resolve("other.jar")))) {
            out.putNextEntry(new JarEntry("readme.txt"));
        }
        jar("permission", Simple.class, ",\"permissions\":[\"EVERYTHING\"]");
        jar("text.jar", "null");
        jar("id.jar", "{\"id\":\"Bad Id\"}");
        jar("future.jar", "{\"id\":\"future\",\"version\":\"1\",\"engine\":\"9.0\",\"main\":\"x\"}");
        jar("one.jar", "{\"id\":\"twin\",\"version\":\"1\",\"engine\":\"0.1\",\"main\":\"x\"}");
        jar("two.jar", "{\"id\":\"twin\",\"version\":\"2\",\"engine\":\"0.1\",\"main\":\"x\"}");
        jar("throws", Throws.class, ",\"permissions\":[\"COMPONENTS\"]");
        jar("broken", Broken.class, "");
        jar("notplugin", String.class, "");
        jar("missing", Object.class, "");
        jar("missing.jar", "{\"id\":\"missing\",\"version\":\"1\",\"engine\":\"0.1\",\"main\":\"no.such.Main\",\"permissions\":[\"FULL_ACCESS\"]}");
        plugins.scan();
        assertEquals(12, plugins.entries().size());
        for (String id : List.of("throws", "broken", "notplugin", "missing")) {
            assertTrue(entry(id).canAccept());
            plugins.accept(id + ".jar");
        }
        failed("damaged", "damaged");
        failed("other", "it has no blockgine-plugin.json");
        failed("permission", "unknown permission");
        failed("text", "Invalid plugin manifest");
        failed("id", "Invalid plugin id: Bad Id");
        failed("future", "9.0");
        failed("one", "two.jar");
        failed("two", "one.jar");
        failed("throws", "IllegalStateException - no luck");
        failed("broken", "NoClassDefFoundError - some/Library");
        failed("notplugin", "does not implement Plugin");
        failed("missing", "ClassNotFoundException - no.such.Main");
        assertEquals(List.of(), extensions.items(), "one that fails leaves nothing behind");
        assertTrue(entry("throws").accepted(), "so it can be turned off");
        plugins.turnOff("throws.jar");
        assertEquals(State.OFF, entry("throws").state());
        reopen();
        failed("broken", "NoClassDefFoundError");
    }

    @Test
    void dependenciesGoFirstWhateverTheirNames() throws IOException {
        jar("a", Simple.class, ",\"dependencies\":[\"z\"]");
        jar("z", Simple.class, "");
        jar("loop", Simple.class, ",\"dependencies\":[\"loop\"]");
        plugins.scan();
        plugins.accept("a.jar");
        plugins.accept("loop.jar");
        failed("a", "It needs another plugin to be on: z");
        failed("loop", "to be on: loop");
        plugins.accept("z.jar");
        assertEquals(State.ON, entry("a").state(), "it was only waiting for the other");
        reopen();
        assertEquals(State.ON, entry("a").state());
        plugins.turnOff("z.jar");
        failed("a", "It needs another plugin to be on: z");
        plugins.accept("z.jar");
        assertEquals(State.ON, entry("a").state());
    }

    @Test
    void whatAPluginAddsReachesEveryDatabaseAndGoesAway() throws IOException {
        jar("full", Full.class, ",\"name\":\"Full one\",\"permissions\":[\"IMPORTERS\",\"EVENTS\",\"COMPONENTS\"]");
        AssetDatabase before = new AssetDatabase(extensions);
        before.mount("t", path -> new byte[path.startsWith("bad") ? 0 : 1]);
        plugins.scan();
        plugins.accept("full.jar");
        assertEquals(State.ON, entry("full").state(), entry("full").reason());
        ResourceId model = ResourceId.parse("t:a.fake");
        assertNotNull(before.model(model));
        assertThrows(AssetException.class, () -> before.model(ResourceId.parse("t:bad.fake")));
        events.post("hello");
        events.post("again");
        assertEquals(List.of("hello"), RAN, "a listener that fails is not called again");
        assertEquals(List.of("Full one"), extensions.items().stream().map(item -> item.group()).toList());

        SceneSerializer serializer = extensions.register(new SceneSerializer());
        Scene scene = new Scene();
        Extensions.fill(e -> {
            extensions.items().getFirst().fill().accept(e);
            e.add(new Component() {});
            throw new IllegalStateException("half way");
        }, serializer, scene.create("beat"));
        String saved = serializer.write(scene);
        assertTrue(saved.contains("\"full:pulse\""));
        assertInstanceOf(Pulse.class, serializer.read(saved).entity(1).components().getFirst());

        plugins.turnOff("full.jar");
        assertThrows(AssetException.class, () -> before.model(model), "not even the one read before");
        assertEquals(List.of(), extensions.items());
        var missing = assertThrows(UnknownComponentException.class, () -> extensions.register(new SceneSerializer()).read(saved));
        assertTrue(missing.getMessage().endsWith("full:pulse"), missing.getMessage());
        assertThrows(IllegalArgumentException.class, () -> new SceneSerializer().read(saved.replace("full:pulse", Pulse.class.getName())), "a file never chooses a class");
    }

    @Test
    void aComponentActsInTheMatchAndOneThatFailsStops() {
        Scene scene = new Scene();
        Pulse pulse = scene.create("pulse").add(new Pulse()), bad = scene.create("bad").add(new Pulse());
        pulse.signal = "Go";
        pulse.ticks = 2;
        bad.signal = "break";
        bad.ticks = 1;
        List<String> heard = new ArrayList<>();
        LevelLogic logic = new LevelLogic(scene, new PhysicsWorld(), new LevelLogic.Host() {
            public void hurt(Body player, float damage) {}

            public void message(Entity entity) {}

            public void signal(String name) {
                heard.add(name);
            }

            public void happened(String name, Entity entity) {}
        });
        for (int i = 0; i < 5; i++) logic.tick(0.1f, List.of());
        assertEquals(List.of(), heard, "the level has not begun");
        for (int i = 0; i < 5; i++) logic.tick(0.1f, List.of(new Body(1, 1)));
        assertEquals(List.of("start", "break"), heard, "both stopped at the signal that breaks them, and the level goes on");
    }

    @Test
    void theNameOnScreenCannotHideAnything() {
        for (String name : List.of("a\\nb", "a\\u202eb", "x".repeat(41))) {
            assertThrows(IllegalArgumentException.class, () -> PluginManifest.parse("{\"id\":\"a\",\"name\":\"" + name + "\",\"version\":\"1\",\"engine\":\"0.1\",\"main\":\"x\"}"), name);
        }
    }
}
