package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.editor.EditorView;
import dev.deritu.blockgine.editor.SceneEditor;
import dev.deritu.blockgine.logic.Mover;
import dev.deritu.blockgine.logic.Relay;
import dev.deritu.blockgine.logic.Script;
import dev.deritu.blockgine.logic.SignalUser;
import dev.deritu.blockgine.logic.Talker;
import dev.deritu.blockgine.logic.Tasks;
import dev.deritu.blockgine.logic.Trigger;
import dev.deritu.blockgine.scene.Blueprint;
import dev.deritu.blockgine.scene.BoxCollider;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.ui.UiPainter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.joml.Vector3f;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The signals in the editor: choosing them, seeing who uses them and changing their names. Also the names of things, and the panels around them. */
class EditorSignalsTest {
    private static final float W = 1280, H = 720;

    private static class Texts implements UiPainter {
        final Map<String, float[]> at = new LinkedHashMap<>();
        int lines;

        public void rect(float x, float y, float w, float h, float radius, int color) {}

        public void ellipse(float x, float y, float w, float h, int color) {}

        public void text(String text, float x, float y, float w, float h, float size, int color, boolean bold, int align, int valign) {
            at.putIfAbsent(text, new float[] {x, y, w, h, size});
        }

        public void lines(List<Line> lines, float x, float y, float w, float h) {
            this.lines += lines.size();
        }

        public void image(String image, float x, float y, float w, float h, int tint) {}

        public float textWidth(String text, float size, boolean bold) {
            return 0;
        }
    }

    @TempDir
    Path folder;
    private DepthsApp app;
    private EditorView view;

    @BeforeEach
    void open() {
        app = new DepthsApp(DepthsAssets.open(), (name, volume, pitch, pan) -> {}, folder, "Ana", "en_us", () -> {});
        reopen();
        if (view.shows("No, thanks")) press("No, thanks");
        editor().replace(Level.serializer().write(Level.blank(1)));
    }

    private void reopen() {
        app.action("editor");
        view = app.editor();
        frame();
    }

    private Texts frame() {
        app.frame(0.05f, W, H);
        Texts texts = new Texts();
        app.drawInterface(texts);
        return texts;
    }

    private boolean says(String text) {
        return frame().at.keySet().stream().anyMatch(shown -> shown.contains(text));
    }

    private void press(String label) {
        press(label, false);
    }

    private void press(String label, boolean shift) {
        frame();
        for (int i = 0; i < 40 && !view.shows(label); i++) {
            view.pointer(W - 20, H / 2);
            view.scroll(i < 20 ? -1 : 1);
            frame();
        }
        Vector3f at = view.find(label);
        view.pointer(at.x, at.y);
        view.press(0, shift);
        view.release(0);
        frame();
    }

    private void clear() {
        for (int i = 0; i < 70; i++) view.key("key.backspace", false, false);
    }

    private void write(String text) {
        clear();
        view.typed(text);
        view.key("key.enter", false, false);
        frame();
    }

    private SceneEditor editor() {
        return view.editor();
    }

    private Entity make(String name, java.util.function.Consumer<Entity> fill) {
        Entity[] made = new Entity[1];
        editor().change(() -> {
            made[0] = editor().scene().create(name);
            made[0].transform.position.set(6 + made[0].id() % 5, 0, 6);
            fill.accept(made[0]);
        });
        return made[0];
    }

    private Entity sender(String name, String signal) {
        return make(name, e -> e.add(new Trigger()).signal = signal);
    }

    private Entity hearer(String name, String on) {
        return make(name, e -> e.add(new Mover()).on = on);
    }

    private Entity now(Entity entity) {
        return editor().scene().entity(entity.id());
    }

    private void select(Entity entity) {
        editor().select(now(entity));
        frame();
    }

    private Path project() {
        return folder.resolve("project");
    }

    /** Every file of the game with what it says. */
    private Map<String, String> files() throws IOException {
        Map<String, String> all = new TreeMap<>();
        try (Stream<Path> files = Files.walk(project())) {
            for (Path file : files.filter(Files::isRegularFile).toList()) all.put(project().relativize(file).toString().replace('\\', '/'), Files.readString(file));
        }
        return all;
    }

    private void rename(String from, String to) {
        // From an object, its signal is the way to the list of all of them.
        if (!view.shows("Rename " + from)) press("Signal " + from);
        press("Rename " + from);
        write(to);
        for (int i = 0; i < 200 && says("Looking for"); i++) Thread.yield();
        long until = System.nanoTime() + 5_000_000_000L;
        while (!says("is now") && !says("already") && !says("has a mistake") && !says("Other files") && !says("cannot be read") && !says("up to 60") && System.nanoTime() < until) Thread.onSpinWait();
    }

    // ---- Choosing one ----

    @Test
    void aSignalIsChosenWithTheMouse() {
        sender("lever", "Bridge Down");
        sender("plate", "trap");
        Entity gate = hearer("gate", "");
        select(gate);
        press("On");
        assertTrue(view.shows("bridge down") && view.shows("trap") && view.shows("start") && view.shows("room 0 cleared"), "those of the level and those of the game");
        assertTrue(says("lever"), "and who sends each one");
        press("trap");
        assertEquals("trap", now(gate).get(Mover.class).on);
        assertFalse(view.shows("bridge down"), "the list closes");

        // Several, one after the other, and one goes away again.
        press("On");
        press("bridge down", true);
        assertEquals("trap, bridge down", now(gate).get(Mover.class).on);
        press("trap", true);
        assertEquals("bridge down", now(gate).get(Mover.class).on);
        view.key("key.escape", false, false);
        editor().undo();
        assertEquals("trap, bridge down", now(gate).get(Mover.class).on);
    }

    @Test
    void aSignalIsChosenWithTheKeys() {
        sender("lever", "bridge");
        sender("plate", "trap");
        Entity gate = hearer("gate", "");
        select(gate);
        press("On");
        clear();
        view.typed("tr");
        view.key("key.down", false, false);
        view.key("key.enter", false, false);
        assertEquals("trap", now(gate).get(Mover.class).on);
        // After a comma, only the last one is looked for.
        press("On");
        view.typed(", bri");
        frame();
        assertTrue(view.shows("bridge"));
        assertFalse(view.shows("trap"));
        view.key("key.up", false, false);
        view.key("key.enter", false, false);
        assertEquals("trap, bridge", now(gate).get(Mover.class).on);
        // Enter alone takes what is written, and not something like it.
        press("On");
        clear();
        view.typed("bri");
        view.key("key.enter", false, false);
        assertEquals("bri", now(gate).get(Mover.class).on);
    }

    @Test
    void aNewOneSaysThatNobodyAnswers() {
        sender("lever", "bridge");
        Entity gate = hearer("gate", "");
        select(gate);
        press("On");
        clear();
        view.typed("bridgee");
        assertTrue(says("New signal: bridgee"));
        press("New signal");
        assertEquals("bridgee", now(gate).get(Mover.class).on);
        assertTrue(says("Nobody sends bridgee yet.  Did you mean bridge?"));
        assertTrue(says("Nobody sends it"), "the panel says so too");
        press("Did you mean bridge");
        assertEquals("bridge", now(gate).get(Mover.class).on);
        assertFalse(says("Nobody sends it"));
        // A name that is known has nothing to say.
        press("On");
        write("start");
        assertFalse(says("Nobody sends start"));
    }

    @Test
    void theCheckSaysWhichOneWasMeant() {
        sender("lever", "bridge");
        hearer("gate", "brigde");
        hearer("lamp", "something else");
        press("Check");
        for (int i = 0; i < 100 && !says("Perhaps it should be bridge"); i++) Thread.yield();
        assertTrue(says("It waits for brigde, and nobody sends it. Perhaps it should be bridge"));
        assertTrue(says("It waits for something else, and nobody sends it"));
        assertNull(SignalUser.like("room 2 cleared", List.of("room 1 cleared")), "two rooms are two on purpose");
        assertNull(SignalUser.like("on", List.of("off")));
        assertEquals("puente", SignalUser.like("puemte", List.of("trampa", "puente")));
    }

    @Test
    void theSceneTheTalkAndTheTasksOfferThemToo() {
        sender("lever", "bridge");
        Entity who = make("Mira", e -> {
            Talker talker = e.add(new Talker());
            Talker.Line line = new Talker.Line(1, "Hello");
            line.begins = true;
            line.when.add(new Talker.When(Talker.When.Kind.SIGNAL, "", 1));
            line.does.add(new Talker.Deed(Talker.Deed.Kind.SIGNAL, "", 1));
            talker.lines.add(line);
        });
        select(who);
        press("Edit conversation");
        press("Line 1");
        press("Signal");
        press("bridge");
        assertEquals("bridge", now(who).get(Talker.class).lines.getFirst().when.getFirst().text);
        view.key("key.escape", false, false);
        frame();
        if (view.shows("Save")) view.key("key.s", true, false);
        press("Levels");
        press("Tasks of the game");
        press("+ Task");
        press("Begins on");
        assertTrue(view.shows("bridge"), "the signals of the level that was open");
        press("bridge");
        assertEquals("bridge", editor().scene().all(Tasks.class).getFirst().tasks.getFirst().on);
    }

    // ---- Who uses it ----

    @Test
    void theLinksOfAnObjectAreSeenAndFollowed() {
        Entity lever = sender("lever", "bridge"), gate = hearer("gate", "bridge"), lonely = sender("bell", "nobody hears this");
        editor().select(null);
        // The grid and the gizmo have lines of their own.
        int none = frame().lines;
        assertFalse(says("bridge down"));
        select(gate);
        assertTrue(says("Waits for bridge"));
        press("< lever  #" + lever.id());
        assertSame(now(lever), editor().selected());
        assertTrue(says("Sends bridge"));
        Texts texts = frame();
        assertTrue(texts.lines > none, "lines to whoever hears it");
        assertTrue(inScene(texts, "bridge"), "with the name of the signal");
        press("> gate  #" + gate.id());
        assertSame(now(gate), editor().selected());
        select(lonely);
        assertTrue(says("Nobody waits for it"));
        assertTrue(inScene(frame(), "nobody hears this  (nobody waits for it)"));
    }

    private static boolean inScene(Texts texts, String text) {
        float side = 432 * H / 1080;
        return texts.at.entrySet().stream().anyMatch(each -> each.getKey().equals(text) && each.getValue()[0] > side && each.getValue()[0] < W - side);
    }

    @Test
    void theListOfSignalsOpensOverAnObject() {
        Entity lever = sender("lever", "bridge"), gate = hearer("gate", "bridge");
        select(lever);
        press("Signals");
        assertSame(now(lever), editor().selected(), "nothing has to be let go");
        press("Signals");
        press("Signals");
        press("bridge");
        press("> gate  #" + gate.id());
        assertSame(now(gate), editor().selected());
        assertTrue(says("Waits for bridge"), "and its values are there");
        // The panels are there with something selected, and a second press goes back.
        for (String panel : List.of("Levels", "Check")) {
            press(panel);
            assertSame(now(gate), editor().selected());
            assertFalse(says("Waits for bridge"));
            press(panel);
            assertTrue(says("Waits for bridge"));
        }
        press("Levels");
        select(lever);
        assertTrue(says("Sends bridge"), "another object takes its place");
        press("Object");
        assertTrue(says("Sends bridge"));
    }

    // ---- Another name ----

    @Test
    void oneStepRenamesItInEverythingOfTheLevel() {
        Entity lever = sender("lever", "Bridge"), gate = hearer("gate", "bridge, other"), relay = make("relay", e -> {
            e.add(new Relay()).on = "bridge";
            e.get(Relay.class).signal = "after";
        });
        Entity script = make("script", e -> e.add(new Script()).text = "# bridge stays here\non signal \"bridge\"\n  send \"bridge\"\nend\n");
        Entity who = make("Mira", e -> {
            Talker talker = e.add(new Talker());
            Talker.Line line = new Talker.Line(1, "The bridge is up");
            line.does.add(new Talker.Deed(Talker.Deed.Kind.SIGNAL, "bridge", 1));
            talker.lines.add(line);
        });
        assertNull(now(script).get(Script.class).mistake(), "the script of this test is right");
        String before = editor().text();
        select(lever);
        rename("bridge", "Draw Bridge");
        assertEquals("Draw Bridge", now(lever).get(Trigger.class).signal);
        assertEquals("Draw Bridge, other", now(gate).get(Mover.class).on);
        assertEquals("Draw Bridge", now(relay).get(Relay.class).on);
        assertTrue(SignalUser.sentBy(now(script)).contains("draw bridge") && SignalUser.heardBy(now(script)).contains("draw bridge"), now(script).get(Script.class).text);
        assertTrue(now(script).get(Script.class).text.contains("# bridge stays here"));
        assertEquals("Draw Bridge", now(who).get(Talker.class).lines.getFirst().does.getFirst().text);
        assertEquals("The bridge is up", now(who).get(Talker.class).lines.getFirst().text);
        assertFalse(editor().scene().all(Mover.class).stream().anyMatch(mover -> SignalUser.names(mover.on).contains("bridge")));
        String after = editor().text();
        view.key("key.z", true, false);
        assertEquals(before, editor().text(), "one undo takes back all of it");
        view.key("key.y", true, false);
        assertEquals(after, editor().text());
    }

    @Test
    void theWholeGameFollowsAndUndoTakesItBack() throws Exception {
        Path folder = project();
        // A key of the game, a task and another level use it. A fourth file has nothing to do with it.
        Scene items = new Scene();
        GameItem key = items.create("Key").add(new GameItem());
        key.name = "Old key";
        key.kind = GameItem.KEY;
        key.signal = "vault";
        Files.createDirectories(folder.resolve("items"));
        Files.writeString(DepthsAssets.items(folder), Level.serializer().write(items));
        Scene other = Level.blank(1);
        other.create("door").add(new Mover()).on = "vault, start";
        Files.createDirectories(folder.resolve("scenes"));
        Files.writeString(DepthsAssets.scene(folder, "level 2"), Level.serializer().write(other));
        // As somebody wrote it by hand: what has no such signal stays letter by letter.
        Files.writeString(DepthsAssets.scene(folder, "level 3"), Level.serializer().write(Level.blank(2)).replace("\n", "\r\n"));
        Files.writeString(folder.resolve("scenes/broken.scene.json"), "{ damaged vault");
        Scene tasks = new Scene();
        Tasks all = tasks.create("Tasks").add(new Tasks());
        Tasks.Task task = new Tasks.Task();
        task.name = "rob";
        task.on = "vault";
        all.tasks.add(task);
        Files.writeString(folder.resolve(DepthsAssets.TASKS), Level.serializer().write(tasks));
        Entity gate = hearer("gate", "vault");
        view.key("key.s", true, false);
        press("Exit");
        reopen();
        for (int i = 0; i < 100 && !says("Search"); i++) Thread.yield();
        view.key("key.s", true, false);
        Map<String, String> before = files();
        select(gate);
        assertTrue(says("< Items of the game"), "an item sends it");
        rename("vault", "Treasury");
        assertTrue(says("The signal vault is now Treasury"));
        Map<String, String> after = files();
        assertEquals("Treasury", now(gate).get(Mover.class).on);
        assertFalse(editor().unsaved(), "the file of the level has it too");
        for (String file : List.of("items/items.json", "scenes/level 2.scene.json", DepthsAssets.TASKS)) {
            assertTrue(after.get(file).contains("Treasury"), file);
            assertFalse(after.get(file).contains("vault"), file);
        }
        assertEquals("Treasury, start", Level.serializer().read(after.get("scenes/level 2.scene.json")).all(Mover.class).getFirst().on);
        for (String file : List.of("scenes/level 3.scene.json", "scenes/broken.scene.json")) assertEquals(before.get(file), after.get(file), file);
        assertEquals(before.keySet(), after.keySet());

        view.key("key.z", true, false);
        assertEquals("vault", now(gate).get(Mover.class).on);
        for (var file : files().entrySet()) if (!file.getKey().contains("level 2")) assertEquals(parsed(before.get(file.getKey())), parsed(file.getValue()), file.getKey());
        assertEquals("vault, start", Level.serializer().read(files().get("scenes/level 2.scene.json")).all(Mover.class).getFirst().on);
        view.key("key.y", true, false);
        assertEquals(after, files());
        // What the editor says is what is on the disk.
        view.key("key.s", true, false);
        assertEquals(after, files());
    }

    @Test
    void whenAFileCannotBeWrittenNoneIs() throws Exception {
        hearer("gate", "v");
        view.key("key.s", true, false);
        Scene tasks = new Scene();
        tasks.create("Tasks").add(new Tasks());
        Files.writeString(project().resolve(DepthsAssets.TASKS), Level.serializer().write(tasks));
        Map<String, String> before = files();
        DepthsEditor host = new DepthsEditor(project(), null, app.language(), open -> {}, level -> {}, () -> {});
        assertEquals(List.of(DepthsAssets.MAIN, "Tasks of the game"), host.documents().stream().map(dev.deritu.blockgine.editor.EditorHost.Document::name).toList());
        host.rewrite(document -> document.name().equals(DepthsAssets.MAIN) ? "{}" : " ".repeat(DepthsAssets.MAX_TASKS + 1));
        assertTrue(host.written().isCompletedExceptionally());
        assertEquals(before, files(), "the level was ready, and it was not written either");
        host.rewrite(document -> document.name().equals(DepthsAssets.MAIN) ? "{}" : document.text());
        assertEquals("{}", files().get("scenes/dungeon.scene.json"));
    }

    /** The lines and the names of what is selected are made in every frame, however many hear it. */
    @Test
    void aSignalOfThousandsLeavesLittleGarbage() {
        Scene level = Level.blank(1);
        Entity lever = level.create("lever");
        lever.add(new Trigger()).signal = "go";
        for (int i = 0; i < 4000; i++) level.create("gate").add(new dev.deritu.blockgine.logic.Relay()).on = "go";
        editor().replace(Level.serializer().write(level));
        select(lever);
        for (int i = 0; i < 40; i++) frame();
        var threads = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        long before = threads.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < 20; i++) frame();
        long each = (threads.getCurrentThreadAllocatedBytes() - before) / 20 / 1024;
        assertTrue(each < 1000, each + " KB in each frame");
        assertTrue(says("go"));
    }

    /** Another program has it, or it is not a text: nothing changes, and the author knows which one it was. */
    @Test
    void aFileThatCannotBeReadIsTold() throws Exception {
        Entity gate = hearer("gate", "vault");
        Scene other = Level.blank(1);
        other.create("door").add(new Mover()).on = "vault";
        Files.createDirectories(project().resolve("scenes"));
        Files.writeString(DepthsAssets.scene(project(), "level 2"), Level.serializer().write(other));
        Scene tasks = new Scene();
        Tasks.Task task = new Tasks.Task();
        task.name = "rob";
        task.on = "vault";
        tasks.create("Tasks").add(new Tasks()).tasks.add(task);
        Files.writeString(project().resolve(DepthsAssets.TASKS), Level.serializer().write(tasks));
        view.key("key.s", true, false);
        press("Exit");
        reopen();
        for (int i = 0; i < 100 && !says("Search"); i++) Thread.yield();
        byte[] good = Files.readAllBytes(DepthsAssets.scene(project(), "level 2")), bad = java.util.Arrays.copyOf(good, good.length + 1);
        bad[good.length] = (byte) 0xFF;
        Files.write(DepthsAssets.scene(project(), "level 2"), bad);
        select(gate);
        rename("vault", "Treasury");
        assertTrue(says("level 2"), "it says which one " + frame().at.keySet());
        assertFalse(says("is now"));
        assertEquals("vault", now(gate).get(Mover.class).on);
        assertArrayEquals(bad, Files.readAllBytes(DepthsAssets.scene(project(), "level 2")));
        // One that was found and is lost when it has to be written.
        DepthsEditor host = new DepthsEditor(project(), null, app.language(), open -> {}, level -> {}, () -> {});
        byte[] main = Files.readAllBytes(DepthsAssets.scene(project(), DepthsAssets.MAIN));
        host.rewrite(document -> document.text().replace("vault", "treasury"));
        assertTrue(host.written().isCompletedExceptionally());
        assertArrayEquals(main, Files.readAllBytes(DepthsAssets.scene(project(), DepthsAssets.MAIN)));
        // What is damaged stays as it is, and whoever wrote it knows.
        Files.writeString(DepthsAssets.scene(project(), "level 2"), "{ damaged Vault");
        rename("vault", "Treasury");
        assertTrue(says("is now Treasury"));
        assertTrue(says("level 2"));
    }

    /** One that fails while the others are already on the disk: they get back what they had, or an undo would not know of them. */
    @Test
    void whenTheDiskFailsHalfWayTheFilesAreAsBefore() throws Exception {
        Entity gate = hearer("gate", "vault");
        view.key("key.s", true, false);
        Scene other = Level.blank(1);
        other.create("door").add(new Mover()).on = "vault";
        Files.writeString(DepthsAssets.scene(project(), "level 2"), Level.serializer().write(other));
        Scene tasks = new Scene();
        Tasks.Task task = new Tasks.Task();
        task.name = "rob";
        task.on = "vault";
        tasks.create("Tasks").add(new Tasks()).tasks.add(task);
        Path file = project().resolve(DepthsAssets.TASKS);
        Files.writeString(file, Level.serializer().write(tasks));
        Map<String, String> before = files();
        DepthsEditor host = new DepthsEditor(project(), null, app.language(), open -> {}, level -> {}, () -> {});
        var blueprints = editor().blueprints();
        host.rewrite(document -> {
            // The last one of all. Something else takes its place after it was read.
            if (document.name().equals("Tasks of the game")) try {
                Files.delete(file);
                Files.createDirectories(file.resolve("busy"));
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            return blueprints.renamed(document.text(), Map.of("vault", "Treasury"), false);
        });
        assertTrue(host.written().isCompletedExceptionally());
        before.remove(DepthsAssets.TASKS);
        assertEquals(before, files());
        assertEquals("vault", now(gate).get(Mover.class).on);
    }

    @Test
    void aSharedGameHasTheNewName() throws Exception {
        press("Exit");
        app.action("leave");
        app.action("games");
        app.action("game create");
        app.gameName("Castle");
        app.action("game name save");
        reopen();
        sender("lever", "bridge");
        Entity gate = hearer("gate", "bridge");
        Entity script = make("spell", e -> e.add(new Script()).text = "on signal \"bridge\"\n  send \"done\"\nend");
        view.key("key.s", true, false);
        select(gate);
        rename("bridge", "drawbridge");
        view.key("key.s", true, false);
        press("Exit");
        app.action("game share");
        app.drop(List.of(folder.resolve("shared/Castle.mygame")));
        Scene there = DepthsAssets.level(DepthsAssets.open(folder.resolve("games/castle-2")));
        assertEquals("drawbridge", there.entity(gate.id()).get(Mover.class).on);
        assertEquals("drawbridge", there.all(Trigger.class).getFirst().signal);
        assertEquals("on signal \"drawbridge\"\n  send \"done\"\nend", there.entity(script.id()).get(Script.class).text);
    }

    private static Object parsed(String text) {
        try {
            return com.google.gson.JsonParser.parseString(text);
        } catch (RuntimeException e) {
            return text;
        }
    }

    @Test
    void aSharedSignalOfABlueprintGoesWithIt() throws Exception {
        Entity lever = sender("lever", "open"), door = hearer("door", "open");
        make("wall", e -> e.add(new BoxCollider(1, 1, 1)));
        editor().change(() -> now(lever).get(Trigger.class).leave = "closed");
        editor().selectAll(List.of(now(lever), now(door)));
        frame();
        press("Make blueprint");
        String name = editor().selected().get(dev.deritu.blockgine.scene.Placed.class).blueprint;
        int placed = editor().selected().id();
        // Whoever is in it reads its signals as in the blueprint, and an object of the level has to say which one.
        select(lever);
        assertTrue(says("Sends closed"));
        assertFalse(says("closed @"));
        Entity bell = hearer("bell", "");
        select(bell);
        press("On");
        assertTrue(says("closed @" + placed));
        press("closed @" + placed);
        assertEquals("closed @" + placed, now(bell).get(Mover.class).on);
        assertTrue(says("Waits for closed @" + placed));
        editor().undo();
        editor().undo();
        editor().select(editor().scene().entity(placed));
        press("Edit blueprint");
        editor().change(() -> editor().scene().all(Blueprint.class).getFirst().shared = "open");
        press("Signals");
        press("open");
        assertTrue(says("The levels that use it"));
        // Its own ones change here, and the shared ones in a level.
        press("closed");
        rename("closed", "shut");
        assertEquals("shut", editor().scene().all(Trigger.class).getFirst().leave);
        press("open");
        rename("open", "unlocked");
        assertTrue(says("Other files of the game use open too"));
        assertEquals("open", editor().scene().all(Trigger.class).getFirst().signal);
        view.key("key.s", true, false);
        press("Back");
        Entity lamp = hearer("lamp", "open");
        view.key("key.s", true, false);
        Map<String, String> before = files();
        select(lamp);
        rename("open", "unlocked");
        assertTrue(says("The signal open is now unlocked"));
        assertEquals("unlocked", now(lamp).get(Mover.class).on);
        String drawn = files().get("blueprints/" + name + ".blueprint.json");
        assertTrue(drawn.contains("unlocked") && !drawn.contains("\"open"), drawn);
        assertEquals("unlocked", now(lever).get(Trigger.class).signal, "in the placed one of this level");
        assertNotNull(editor().scene().entity(placed));
        // It is the same level for whoever opens it now.
        String shown = editor().text();
        assertFalse(editor().unsaved());
        press("Exit");
        reopen();
        assertEquals(shown, editor().text());
        assertEquals("unlocked", now(lamp).get(Mover.class).on);
        assertNotEquals(before, files());
    }

    @Test
    void someNamesCannotBe() {
        Entity lever = sender("lever", "bridge"), gate = hearer("gate", "start, room 0 cleared, bridge");
        sender("plate", "trap");
        select(gate);
        for (String game : List.of("start", "room 0 cleared")) {
            press("Signal " + game);
            assertTrue(says("< The game"));
            assertFalse(view.shows("Rename " + game), "those of the game");
            press("Object");
        }
        String before = editor().text();
        for (String wrong : List.of("trap", "TRAP", "start", "a, b", "say \"hi\"", "x".repeat(61), " ", "bridge")) {
            select(lever);
            rename2("bridge", wrong);
            assertEquals(before, editor().text(), wrong);
        }
        // Three of them in a box where only a hundred letters fit.
        String rest = ", " + "y".repeat(50) + ", z";
        Entity who = make("Mira", e -> {
            Talker.Line line = new Talker.Line(1, "Hello");
            line.does.add(new Talker.Deed(Talker.Deed.Kind.SIGNAL, "bridge" + rest, 1));
            e.add(new Talker()).lines.add(line);
        });
        before = editor().text();
        select(lever);
        rename2("bridge", "w".repeat(50));
        assertTrue(says("they would not fit"));
        assertEquals(before, editor().text());
        editor().change(() -> now(who).remove(now(who).get(Talker.class)));
        Entity script = make("spell", e -> e.add(new Script()).text = "on signal \"bridge\"\n  this is no order\nend\n");
        before = editor().text();
        select(lever);
        rename("bridge", "other");
        assertTrue(says("The script of spell #" + script.id() + " has a mistake"));
        assertEquals(before, editor().text(), "nothing is half done");
    }

    private void rename2(String from, String to) {
        if (!view.shows("Rename " + from)) press("Signal " + from);
        press("Rename " + from);
        write(to);
    }

    // ---- Names that are read ----

    @Test
    void thingsHaveNamesInTheLanguageOfWhoeverPlays() {
        app.language().use("es");
        Entity floor = make("crates_stacked", e -> {}), mine = make("Casa de Ana", e -> {}), mob = make("boss iron_golem", e -> {}), wall = make("secret button 2", e -> {});
        String saved = editor().text();
        press("Search");
        view.typed("pila de");
        assertTrue(says("Pila de cajas  #" + floor.id()));
        assertTrue(view.shows("crates_stacked  #" + floor.id()), "scripts and tests still know it");
        clear();
        view.typed("crates_st");
        assertTrue(says("Pila de cajas  #" + floor.id()), "the name of before finds it too");
        clear();
        view.typed("secreto");
        assertTrue(says("Botón secreto 2  #" + wall.id()));
        clear();
        view.typed("casa");
        assertTrue(says("Casa de Ana  #" + mine.id()));
        clear();
        view.typed("jefe");
        assertTrue(says("Jefe: "), "a boss with its mob");
        view.key("key.enter", false, false);
        assertEquals(saved, editor().text(), "nothing of it is saved");
        assertEquals("boss iron_golem", now(mob).name);
        app.language().use("en");
        assertEquals("Stack of crates", new DepthsEditor(folder, null, app.language(), open -> {}, level -> {}, () -> {}).called(now(floor)));
    }

    @Test
    void aLevelFromBeforeIsSavedAsItWas() throws Exception {
        // The one that comes with the game, which has all kinds of things.
        String old = DepthsAssets.text(DepthsAssets.open(), dev.deritu.blockgine.core.ResourceId.parse(Level.SCENE).path());
        Path file = DepthsAssets.scene(project(), DepthsAssets.MAIN);
        Files.createDirectories(file.getParent());
        Files.writeString(file, old);
        press("Exit");
        reopen();
        String first = editor().text();
        for (String panel : List.of("Signals", "Levels", "Check", "Object")) press(panel);
        for (Entity entity : List.copyOf(editor().scene().entities())) {
            editor().select(entity);
            if (entity.id() % 5 == 0) frame();
        }
        assertFalse(editor().unsaved(), "to look changes nothing");
        view.key("key.s", true, false);
        assertEquals(first, Files.readString(file));
        assertEquals(parsed(old), parsed(Files.readString(file)));
    }

    // ---- The bar at the top ----

    @Test
    void theBarHasRoomInEveryLanguageAndWindow() {
        view.key("key.s", true, false);
        List<String> all = List.of("Save", "Undo", "Redo", "Duplicate", "Delete", "Snap 0.5", "Solids off", "Build", "Play", "Play co-op", "Exit");
        for (String code : DepthsApp.LANGUAGES) for (float[] size : new float[][] {{512, 300}, {854, 480}, {1024, 768}, {1280, 720}, {1920, 1080}, {2560, 1080}}) {
            app.language().use(code);
            List<float[]> texts = new ArrayList<>();
            Texts painter = new Texts() {
                public float textWidth(String text, float size, boolean bold) {
                    return (float) text.chars().mapToDouble(c -> c >= 0x2E80 ? 1 : 0.6).sum() * size;
                }

                public void text(String text, float x, float y, float w, float h, float size, int color, boolean bold, int align, int valign) {
                    super.text(text, x, y, w, h, size, color, bold, align, valign);
                    // What does not fit has to move from side to side.
                    if (y < size && textWidth(text, size, bold) > w + 0.5f) texts.add(new float[] {x});
                }
            };
            String where = code + " " + size[0] + " x " + size[1];
            app.frame(0.05f, size[0], size[1]);
            app.drawInterface(painter);
            float last = 0;
            for (String label : all) {
                String shown = label.startsWith("Snap") ? all.get(5) : label;
                assertTrue(view.shows(shown), where + ": " + shown);
                Vector3f at = view.find(shown);
                assertTrue(at.x > last && at.x < size[0], where + ": " + shown + " is after the others");
                last = at.x;
            }
            assertEquals(List.of(), texts, where);
            for (String label : List.of("Play", "Save", "Build")) assertTrue(painter.at.containsKey(app.language().tr(label)), where + ": the word of " + label);
            for (String panel : List.of("Object", "Signals", "Levels", "Check")) assertTrue(view.shows(panel), where + ": " + panel);
        }
    }

    @Test
    void whatCannotBeDoneSaysSo() {
        editor().select(null);
        String before = editor().text();
        press("Duplicate");
        press("Delete");
        assertEquals(before, editor().text());
        assertFalse(editor().redoes());
        assertTrue(editor().undoes());
        press("Undo");
        assertTrue(editor().redoes());
        press("Redo");
        assertEquals(before, editor().text());
    }
}
