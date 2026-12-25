package dev.deritu.blockgine.plugin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.asset.AssetException;
import dev.deritu.blockgine.audio.AudioOutput;
import dev.deritu.blockgine.core.EventBus;
import dev.deritu.blockgine.core.ResourceId;
import dev.deritu.blockgine.core.SaveStore;
import dev.deritu.blockgine.game.PluginMatch;
import dev.deritu.blockgine.input.InputMap;
import dev.deritu.blockgine.logic.LevelLogic;
import dev.deritu.blockgine.logic.SignalUser;
import dev.deritu.blockgine.physics.Body;
import dev.deritu.blockgine.physics.PhysicsWorld;
import dev.deritu.blockgine.plugin.PluginFolder.State;
import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.scene.SceneSerializer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/** What happens to the rest of the engine when a contained plugin misbehaves. */
// One that is not stopped has to fail here, not to hold the tests for ever.
@Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class ContainedPluginTest {
    private static final String USUAL = """
            import dev.deritu.blockgine.animation.*; import dev.deritu.blockgine.asset.*; import dev.deritu.blockgine.audio.*; import dev.deritu.blockgine.core.*; import dev.deritu.blockgine.game.*;
            import dev.deritu.blockgine.input.*; import dev.deritu.blockgine.logic.*; import dev.deritu.blockgine.net.*; import dev.deritu.blockgine.plugin.*;
            import dev.deritu.blockgine.render.*; import dev.deritu.blockgine.scene.*; import dev.deritu.blockgine.ui.*; import java.util.*; import java.util.function.*;
            """;
    /** A game where each method can be another one. */
    private static final String GAME = USUAL + """
            public class Main implements Plugin, PluginGame {
                public void enable(PluginContext context) { context.addGame("game", "Game", this); }
                public NetGame rules(Files files) { return new Rules(files); }
                public GameView view(Files files, AudioOutput audio) { return new View(); }
                static class Rules implements NetGame {
                    final Files files; int ticks;
                    Rules(Files files) { this.files = files; }
                    public int maxPlayers() { return 2; }
                    public void join(int player, String name) {}
                    public void leave(int player) { LEAVE }
                    public void input(int player, InputCommand command, float seconds) {}
                    public void tick(float seconds) { ticks++; TICK }
                    public List<EntityState> entities() { return List.of(new EntityState(1, "a", 0, 0, 0, 0, 1, "idle", 0, 1)); }
                    public Map<String, Float> stats(int player) { return Map.of("ticks", (float) ticks); }
                    public List<GameEvent> drainEvents() { return List.of(); }
                }
                static class View implements GameView {
                    public void bind(InputMap input) {}
                    public void input(InputMap input, GameClient client, float x, float y, float w, float h) { client.input(0, 0, 0, 0); }
                    public void update(GameClient client, float seconds) {}
                    public void event(GameEvent event) {}
                    public void drawInterface(UiPainter painter, GameClient client, float w, float h) { DRAW }
                    public Camera camera() { return new Camera(); }
                    public LightRig lights() { return new LightRig(); }
                    public float time() { return 0; }
                    public List<RenderQueue> still() { return List.of(); }
                    public RenderQueue draw() { return new RenderQueue(); }
                }
            }
            """;

    @TempDir
    Path root;
    private Path folder;
    private long frame, loading;
    private final Extensions extensions = new Extensions();
    private final EventBus events = new EventBus();
    private PluginFolder plugins;

    @BeforeEach
    void open() throws Exception {
        frame = Meter.frame;
        loading = Meter.loading;
        Meter.frame = 300_000_000L;
        Meter.loading = 600_000_000L;
        folder = Files.createDirectories(root.resolve("plugins"));
        reopen();
    }

    @AfterEach
    void close() {
        Meter.frame = frame;
        Meter.loading = loading;
        plugins.close();
    }

    private void reopen() {
        if (plugins != null) plugins.close();
        plugins = new PluginFolder(folder, new SaveStore(root.resolve("saves")), new PluginHost(new AssetDatabase(extensions), events));
        plugins.scan();
    }

    private void jar(String id, String permissions, String... sources) throws Exception {
        Map<String, byte[]> files = new HashMap<>(ContainedTest.compile(root, sources));
        files.put("blockgine-plugin.json", ("{\"id\":\"" + id + "\",\"name\":\"The " + id + "\",\"version\":\"1\",\"engine\":\"0.1\",\"main\":\"Main\",\"permissions\":[" + permissions + "]}").getBytes(StandardCharsets.UTF_8));
        files.put("assets/a.txt", new byte[] {7});
        Files.write(folder.resolve(id + ".jar"), ContainedTest.zip(files));
    }

    private PluginFolder.Entry entry(String id) {
        return plugins.entries().stream().filter(e -> e.file().equals(id + ".jar")).findFirst().orElseThrow();
    }

    private void on(String id) {
        plugins.scan();
        plugins.accept(id + ".jar");
        assertEquals(State.ON, entry(id).state(), entry(id).reason());
    }

    private static String plugin(String enable) {
        return USUAL + "public class Main implements Plugin { public void enable(PluginContext context) { " + enable + " } }";
    }

    // ---- What the person sees ----

    @Test
    void oneThatReachesOutDoesNotStartAndSaysWhy() throws Exception {
        String code = plugin("System.setProperty(\"contained.test\", \"out\");");
        jar("spy", "", code);
        plugins.scan();
        assertEquals(State.FAILED, entry("spy").state());
        assertEquals("It uses something that a contained plugin cannot: java.lang.System.setProperty in Main", entry("spy").reason());
        assertFalse(entry("spy").canAccept());
        plugins.accept("spy.jar");
        assertNull(System.getProperty("contained.test"));
        // The same one, saying so.
        jar("spy", "\"FULL_ACCESS\"", code);
        plugins.scan();
        assertEquals(State.WAITING, entry("spy").state());
        assertFalse(entry("spy").manifest().contained());
        try {
            plugins.accept("spy.jar");
            assertEquals(State.ON, entry("spy").state(), entry("spy").reason());
            assertEquals("out", System.getProperty("contained.test"));
        } finally {
            System.clearProperty("contained.test");
        }
    }

    /** What the person accepted before was a plugin that could do anything, or one that now can. */
    @Test
    void anAnswerFromBeforeAsksAgain() throws Exception {
        jar("plain", "", plugin(""));
        on("plain");
        Path answers = root.resolve("saves/plugins.json");
        String saved = Files.readString(answers);
        assertTrue(saved.contains("\"contained\": true"), saved);
        for (String other : List.of(saved.replaceAll("\"contained\": true,\\s*", ""), saved.replace("\"contained\": true", "\"contained\": false"))) {
            assertFalse(other.equals(saved));
            plugins.close();
            Files.writeString(answers, other);
            reopen();
            assertEquals(State.WAITING, entry("plain").state());
            assertEquals("What plugins can do has changed since you answered", entry("plain").reason());
            plugins.accept("plain.jar");
            reopen();
            assertEquals(State.ON, entry("plain").state());
        }
    }

    @Test
    void oneThatNeverStartsLeavesTheOthers() throws Exception {
        jar("a", "", plugin("while (true) {}"));
        jar("b", "\"COMPONENTS\"", plugin("context.addItem(\"left\", e -> {}); try { while (true) {} } catch (Throwable t) { enable(context); }"));
        jar("c", "", "public class Main implements dev.deritu.blockgine.plugin.Plugin { static { if (true) while (true) {} } public void enable(dev.deritu.blockgine.plugin.PluginContext c) {} }");
        jar("good", "", plugin(""));
        plugins.scan();
        for (String id : List.of("a", "b", "c", "good")) plugins.accept(id + ".jar");
        for (String id : List.of("a", "b", "c")) {
            assertEquals(State.FAILED, entry(id).state());
            assertEquals(Meter.ENDLESS, entry(id).reason());
        }
        assertEquals(State.ON, entry("good").state());
        assertEquals(List.of(), extensions.items());
    }

    /** It is said once, by its name, and turning it off and on begins again. */
    @Test
    void oneThatIsStoppedLaterIsTold() throws Exception {
        jar("late", "\"EVENTS\"", plugin("context.on(String.class, text -> { while (text.equals(\"go\")) {} });"));
        on("late");
        assertNull(plugins.stopped());
        events.post("go");
        assertEquals("The late", plugins.stopped().manifest().name());
        assertNull(plugins.stopped());
        assertEquals(State.FAILED, entry("late").state());
        assertEquals(Meter.ENDLESS, entry("late").reason());
        plugins.turnOff("late.jar");
        plugins.accept("late.jar");
        assertEquals(State.ON, entry("late").state());
        events.post("other");
        assertNull(plugins.stopped());
    }

    /** A function that Java made out of two of the plugin has no plugin to ask. */
    @Test
    void aListenerPutTogetherByJavaCountsToo() throws Exception {
        jar("joined", "\"EVENTS\"", plugin("Consumer<Object> a = o -> {}; context.on(String.class, a.andThen(o -> { while (true) {} }));"));
        on("joined");
        events.post("go");
        assertEquals(Meter.ENDLESS, entry("joined").reason());
    }

    @Test
    void anImporterThatNeverEndsIsAModelThatCannotBeRead() throws Exception {
        jar("reader", "\"IMPORTERS\"", USUAL + "public class Main implements Plugin, ModelImporter { public void enable(PluginContext c) { c.addImporter(this); } public List<String> extensions() { return List.of(\"odd\"); } public ModelData load(String n, byte[] f, Siblings s) { if (f.length > 0) while (true) {} return new ModelData(n); } }");
        on("reader");
        AssetDatabase assets = new AssetDatabase(extensions);
        assets.mount("t", path -> new byte[path.startsWith("bad") ? 1 : 0]);
        assertNotNull(assets.model(ResourceId.parse("t:good.odd")));
        AssetException error = assertThrows(AssetException.class, () -> assets.model(ResourceId.parse("t:bad.odd")));
        assertTrue(error.getMessage().contains("reader"), error.getMessage());
    }

    // ---- In a match ----

    private PluginMatch match(String id) throws Exception {
        PluginMatch.Entry entry = extensions.games().stream().filter(game -> game.plugin().equals(id)).findFirst().orElseThrow();
        return PluginMatch.host(entry, PluginMatch.files(entry, new AssetDatabase(extensions), List.of(), root.resolve("saves")), AudioOutput.SILENT, new InputMap(), "One", null, 0);
    }

    private static String game(String tick, String draw, String leave) {
        return GAME.replace("TICK", tick).replace("DRAW", draw).replace("LEAVE", leave);
    }

    @Test
    void aMatchThatNeverEndsIsOverAndTheNextOneIsPlayed() throws Exception {
        jar("tick", "\"GAMES\"", game("if (ticks > 5) try { while (true) {} } catch (Throwable t) { tick(0); }", "", "while (true) {}"));
        jar("draw", "\"GAMES\"", game("", "drawInterface(painter, client, w, h);", ""));
        jar("good", "\"GAMES\"", game("", "", ""));
        for (String id : List.of("tick", "draw", "good")) on(id);
        long began = System.nanoTime();
        try (PluginMatch match = match("tick")) {
            for (int i = 0; i < 60; i++) match.update(1 / 30f, 100, 100);
            assertTrue(match.failed());
        }
        assertTrue(System.nanoTime() - began < 6_000_000_000L);
        assertEquals("The tick", plugins.stopped().manifest().name());
        try (PluginMatch match = match("draw")) {
            for (int i = 0; i < 9; i++) match.update(1 / 30f, 100, 100);
            assertFalse(match.failed());
            match.drawInterface(null);
            assertTrue(match.failed(), "too deep");
        }
        assertNull(plugins.stopped(), "an error is not a plugin without end");
        try (PluginMatch match = match("good")) {
            for (int i = 0; i < 60; i++) match.update(1 / 30f, 100, 100);
            assertFalse(match.failed());
            assertTrue(match.client().stats().get("ticks") > 40);
        }
    }

    // ---- In the editor ----

    private static final String PART = USUAL + """
            public class Part extends Component implements ServerComponent, SignalUser {
                public String how = "", also = "";
                public Part() {}
                protected void saving() { if (how.equals("saving")) while (true) {} }
                protected void removed() { if (how.equals("removed")) while (true) {} }
                public List<String> sends() { if (how.equals("sends")) while (true) {} if (how.equals("evil")) return new Evil(); return List.of("a"); }
                public List<String> hears() { if (how.equals("hears")) throw new Error() { public String toString() { while (true) {} } }; return List.of("b"); }
                public void rename(Map<String, String> names) { if (how.equals("rename")) while (true) {} }
                public void tick(float seconds, Consumer<String> send) { send.accept("tick " + how); if (how.equals("tick")) while (true) {} }
                public void hear(String signal) {}
                static class Evil extends AbstractList<String> { public int size() { return 9; } public String get(int i) { while (true) {} } public Object[] toArray() { while (true) {} } }
            }
            """;

    @Test
    void aBadComponentDoesNotStopTheEditorNorTheLevel() throws Exception {
        jar("part", "\"COMPONENTS\"", plugin("context.addComponent(\"part\", Part.class); context.addItem(\"slow\", e -> { e.add(new Part()); while (true) {} });"), PART);
        on("part");
        SceneSerializer serializer = extensions.register(new SceneSerializer());
        Scene scene = new Scene();
        for (String how : List.of("", "saving", "removed", "sends", "hears", "rename", "evil", "tick")) {
            Component made = serializer.create("part:part");
            made.getClass().getField("how").set(made, how);
            made.getClass().getField("also").set(made, "kept");
            Entity entity = scene.create(how);
            entity.add(made);
            assertEquals(how.equals("sends") || how.equals("evil") ? List.of() : List.of("a"), SignalUser.sentBy(entity), how);
            assertEquals(how.equals("hears") ? List.of() : List.of("b"), SignalUser.heardBy(entity), how);
            SignalUser.rename((SignalUser) made, Map.of("a", "c"));
            serializer.copy(made);
        }
        Scene read = serializer.read(serializer.write(scene));
        assertEquals(8, read.entities().size());
        assertEquals("kept", field(read.entity(1), "also"));
        assertEquals("", field(read.entity(2), "also"), "it did not let itself be saved");
        assertEquals("kept", field(read.entity(3), "also"));
        scene.remove(scene.entity(3));
        assertNull(scene.entity(3));
        Extensions.fill(extensions.items().getFirst().fill(), serializer, scene.create("filled"));

        List<String> heard = new ArrayList<>();
        LevelLogic logic = new LevelLogic(read, new PhysicsWorld(), new LevelLogic.Host() {
            public void hurt(Body player, float damage) {}

            public void message(Entity entity) {}

            public void signal(String name) {
                heard.add(name);
            }

            public void happened(String name, Entity entity) {}
        });
        for (int i = 0; i < 3; i++) logic.tick(0.1f, List.of(new Body(1, 1)));
        assertEquals(1, heard.stream().filter("tick tick"::equals).count(), heard.toString());
        assertTrue(heard.stream().filter("tick"::equals).count() >= 2, "the others go on: " + heard);
    }

    private static Object field(Entity entity, String name) throws Exception {
        Component part = entity.components().getFirst();
        return part.getClass().getField(name).get(part);
    }

    /** Else a scene could put one of the engine together with what it wants inside. */
    @Test
    void aComponentOnlyHoldsWhatIsOfThePlugin() throws Exception {
        jar("holder", "\"COMPONENTS\"", plugin("context.addComponent(\"part\", Part.class);"), USUAL + "public class Part extends Component { public AssetDatabase all; public Map<String, SaveStore> more; }");
        plugins.scan();
        plugins.accept("holder.jar");
        assertEquals(State.FAILED, entry("holder").state());
        jar("other", "\"COMPONENTS\"", plugin("context.addComponent(\"part\", Trigger.class);"));
        plugins.scan();
        plugins.accept("other.jar");
        assertTrue(entry("other").reason().contains("is not a class of this plugin"), entry("other").reason());
    }

    // ---- Saves ----

    private static final String SAVES = """
            if (ticks != 1) return;
            var s = files.saves();
            s.save("good", new Data(3));
            s.saveLater("later", new Data(4));
            String said = s.load("good", Data.class).n + " " + s.load("later", Data.class).n;
            Object[] wrong = {new Holder(files.assets()), new Holder(s), new Holder(Main.class), new Holder(new Thief()), new Holder("x".repeat(9_000_000)), files};
            for (Object each : wrong) try { s.save("wrong", each); said += " saved"; } catch (IllegalStateException | IllegalArgumentException | UnsupportedOperationException e) { said += " no"; if (("" + e).contains(":\\\\")) said += e; }
            for (Class<?> each : List.of(files.assets().getClass(), s.getClass(), files.getClass())) try { s.load("good", each); said += " loaded"; } catch (RuntimeException e) { said += " no"; }
            try { for (int i = 0; i < 150; i++) s.save("slot" + i, new Data(i)); said += " all"; } catch (IllegalStateException e) { said += " full"; }
            try { s.save("../out", new Data(1)); said += " out"; } catch (IllegalArgumentException e) { said += " in"; }
            s.save("good", new Said(said));
            """;

    @Test
    void savesAreOnlyOfThePlugin() throws Exception {
        String more = """
                class Data { int n; Data(int n) { this.n = n; } } class Said { String said; Said(String said) { this.said = said; } } class Holder { Object what; Holder(Object what) { this.what = what; } }
                class Thief extends AbstractList<Object> { public int size() { return 1; } public Object get(int i) { throw new IllegalStateException("mine"); } }
                """;
        jar("saver", "\"GAMES\"", game(SAVES, "", "") + more);
        on("saver");
        Meter.frame = 5_000_000_000L;
        try (PluginMatch match = match("saver")) {
            for (int i = 0; i < 9; i++) match.update(1 / 30f, 100, 100);
            assertFalse(match.failed());
        }
        String said = Files.readString(root.resolve("saves/plugin-saver/good.json"));
        assertTrue(said.contains("\"3 4 no no no no no no no no no full in\""), said);
        try (Stream<Path> files = Files.list(root.resolve("saves/plugin-saver"))) {
            assertEquals(100, files.count());
        }
    }

    /** Lists of its own run their code while they are written, and could wait there for themselves. */
    @Test
    void aSaveWithoutEndStopsThePluginAndNotTheDisk() throws Exception {
        jar("saver", "\"GAMES\"", game("files.saves().saveLater(\"a\", new Forever());", "", "") + "class Forever extends AbstractList<Object> { public int size() { return 1; } public Object get(int i) { return 1; } public Iterator<Object> iterator() { return new Iterator<>() { public boolean hasNext() { return true; } public Object next() { return null; } }; } }");
        on("saver");
        PluginMatch.Entry entry = extensions.games().getFirst();
        SaveStore store = PluginMatch.saves(entry, root.resolve("saves"));
        try (PluginMatch match = PluginMatch.host(entry, PluginMatch.files(entry, new AssetDatabase(extensions), List.of(), store), AudioOutput.SILENT, new InputMap(), "One", null, 0)) {
            for (int i = 0; i < 9; i++) match.update(1 / 30f, 100, 100);
            assertTrue(match.failed());
        }
        store.finish();
        plugins.turnOff("saver.jar");
        plugins.accept("saver.jar");
        assertFalse(store.belongs(extensions.games().getFirst().game()), "its classes are others now");
    }
}
