package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.editor.EditorHost;
import dev.deritu.blockgine.editor.EditorView;
import dev.deritu.blockgine.editor.Help;
import dev.deritu.blockgine.logic.Mover;
import dev.deritu.blockgine.logic.Trigger;
import dev.deritu.blockgine.project.Projects;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.ui.UiPainter;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.joml.Vector3f;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The first steps in the editor and the help of its values, with the pointer and the keys. */
class StepsTest {
    private static final float W = 1280, H = 720;

    /** Every text on screen, and the yellow frames. */
    private static final class Screen implements UiPainter {
        final List<String> texts = new ArrayList<>();
        final List<float[]> yellow = new ArrayList<>();

        public void rect(float x, float y, float w, float h, float radius, int color) {
            if (color == dev.deritu.blockgine.ui.GuiColors.YELLOW) yellow.add(new float[] {x, y, w, h});
        }

        public void ellipse(float x, float y, float w, float h, int color) {}

        public void text(String text, float x, float y, float w, float h, float size, int color, boolean bold, int align, int valign) {
            texts.add(text);
        }

        public void lines(List<Line> lines, float x, float y, float w, float h) {}

        public void image(String image, float x, float y, float w, float h, int tint) {}

        public float textWidth(String text, float size, boolean bold) {
            return 0;
        }

        boolean says(String start) {
            return texts.stream().anyMatch(text -> text.startsWith(start));
        }

        /** Whether the frame goes around this place. */
        boolean points(Vector3f at) {
            return yellow.stream().anyMatch(top -> at.x >= top[0] && at.x <= top[0] + top[2] && yellow.stream().anyMatch(side -> side[0] == top[0] && side[3] > side[2] && at.y >= side[1] && at.y <= side[1] + side[3]));
        }
    }

    @TempDir
    Path folder;
    private DepthsApp app;

    @BeforeEach
    void open() {
        app = new DepthsApp(DepthsAssets.open(), (name, volume, pitch, pan) -> {}, folder, "Ana", "en_us", () -> {});
    }

    @AfterEach
    void close() {
        app.close();
    }

    /** The camera is wherever the person leaves it, also with the place of the step behind the window. */
    @Test
    void theWindowMakesRoom() {
        app.action("editor");
        click("Start");
        click("Skip step");
        search("barrel");
        click("+ barrel");
        for (int x = 0; x < 40 && !(on(3, 0, 5).x < 400 && on(3, 0, 5).y < 140); x++) {
            if (on(3, 0, 5).x >= 400) view().camera().target.x += 0.5f;
            if (on(3, 0, 5).y >= 140) view().camera().target.z += 0.5f;
        }
        Vector3f at = on(3, 0, 5);
        assertTrue(at.x > 310 && at.x < 480 && at.y > 60 && at.y < 150, "it is where the window was: " + at);
        assertTrue(look().points(at));
        click(at);
        assertNotNull(view().editor().selected());
        assertTrue(frame().says("Done!"));
    }

    /** The game of the steps takes its name from the language, and a name that is not valid would leave them without a game. */
    @Test
    void theirGameHasANameInEveryLanguage() {
        var language = new dev.deritu.blockgine.core.Language();
        language.addShipped(dev.deritu.blockgine.core.Language.class, "/blockgine/lang", DepthsApp.LANGUAGES);
        for (String code : DepthsApp.LANGUAGES) {
            language.use(code);
            assertTrue(Projects.validName(language.tr("First steps")), code);
        }
    }

    private EditorView view() {
        return app.editor();
    }

    private Screen frame() {
        app.frame(0.05f, W, H);
        Screen screen = new Screen();
        app.drawInterface(screen);
        return screen;
    }

    /** Until the frame is seen, which blinks. */
    private Screen look() {
        for (int i = 0; i < 20; i++) {
            Screen screen = frame();
            if (screen.yellow.size() >= 4) return screen;
        }
        return frame();
    }

    private void click(String label) {
        frame();
        Vector3f at = view().find(label);
        click(at);
    }

    private void click(Vector3f at) {
        // Between two clicks there is always a picture, and the window of the steps makes room in it.
        frame();
        // The button may close this editor.
        EditorView view = view();
        view.pointer(at.x, at.y);
        view.press(0, false);
        view.release(0);
    }

    private Vector3f on(float x, float y, float z) {
        return view().camera().project(new Vector3f(x, y, z), W, H);
    }

    private void key(String key) {
        view().key(key, false, false);
        view().keyUp(key);
    }

    private void search(String text) {
        frame();
        assertTrue(look().points(view().find("Search")), "it points at Search for " + text);
        click("Search");
        // One letter at a time, over what was there.
        for (int i = 0; i < 20; i++) key("key.backspace");
        for (char letter : text.toCharArray()) view().typed("" + letter);
    }

    /** Looks for a piece in the way that the steps say, and places it. */
    private Entity place(String piece, float x, float z) {
        search(piece);
        assertTrue(look().points(view().find("+ " + piece)), "it points at " + piece);
        click("+ " + piece);
        Vector3f at = on(x, 0, z);
        assertTrue(at.x > 180 && at.x < W - 180 && at.y > 30 && at.y < H - 30, piece + " goes where the panels are: " + at);
        click(at);
        assertNotNull(view().editor().selected(), piece);
        assertEquals(x, view().editor().selected().transform.position.x, 0.51f);
        return view().editor().selected();
    }

    private void at(String title) {
        assertTrue(frame().says(title), title + " is not on screen: " + frame().texts);
    }

    /** The step says that it is done and gives way to the next one by itself. */
    private void next(String title) {
        assertTrue(frame().says("Done!"), "not done before " + title + ": " + frame().texts);
        for (int i = 0; i < 60; i++) frame();
        at(title);
    }

    private void start() {
        app.action("editor");
        assertTrue(frame().says("Is this your first time here?"));
        click("Start");
        at("Move the camera");
    }

    @Test
    void fromTheFirstClickToAFileForAFriend() throws Exception {
        // Something of the player, that has to stay as it is.
        app.action("editor");
        view().editor().change(() -> view().editor().scene().create("mine"));
        view().key("key.s", true, false);
        String mine = Files.readString(folder.resolve("project/scenes/dungeon.scene.json"));
        accept();

        Vector3f middle = new Vector3f(W / 2, H / 2, 0);
        view().pointer(middle.x, middle.y);
        view().press(1, false);
        view().pointer(middle.x + 60, middle.y);
        view().release(1);
        frame();
        assertFalse(frame().says("Done!"), "it did not move yet");
        view().pointer(middle.x, middle.y);
        view().key("key.w", false, false);
        frame();
        view().keyUp("key.w");
        view().scroll(-1);
        next("Place something");

        Entity barrel = place("barrel", 3, 5);
        next("Move it");

        Vector3f tip = on(barrel.transform.position.x + view().camera().distance * 0.08f, 0, barrel.transform.position.z);
        assertTrue(look().points(on(barrel.transform.position.x, 0, barrel.transform.position.z)));
        view().pointer(tip.x, tip.y);
        view().press(0, false);
        view().pointer(tip.x + 25, tip.y);
        view().pointer(tip.x + 50, tip.y);
        view().release(0);
        assertNotEquals(barrel.transform.position.x, 0);
        next("A second room");

        place("room", 6, -8);
        assertEquals(1, view().editor().selected().get(Area.class).order);
        next("A gate that opens");

        Entity button = place("button", 9, 5);
        assertFalse(frame().says("Done!"), "a button alone opens nothing");
        Entity gate = place("gate", 6, 0);
        assertEquals(button.get(Trigger.class).signal, gate.get(Mover.class).on);
        next("An enemy");

        place("minion", 6, -8);
        next("Save");

        assertTrue(look().points(view().find("Save *")));
        view().key("key.s", true, false);
        next("Play it");

        // What was made is a level that works, with nothing to say about it.
        DepthsEditor project = new DepthsEditor(folder.resolve("games/first-steps"), null, app.language(), open -> {}, level -> {}, () -> {});
        assertEquals(List.of(), project.problems(Level.serializer().read(view().editor().text())).stream().map(EditorHost.Problem::text).toList());

        assertTrue(look().points(view().find("Play")));
        click("Play");
        for (int i = 0; i < 20; i++) frame();
        assertNotNull(app.session(), "the match goes on");
        assertNull(app.editor());
        app.action("leave");
        next("Share it");

        assertTrue(look().points(view().find("Levels")));
        click("Levels");
        assertTrue(look().points(view().find("Share game")));
        click("Share game");
        assertTrue(frame().says("Saved in the folder blockgine/shared: First steps.mygame"));
        assertTrue(Files.isRegularFile(folder.resolve("shared/First steps.mygame")));
        assertTrue(frame().says("Done!"));
        for (int i = 0; i < 60; i++) frame();
        assertTrue(frame().says("That was all."));
        click("Close");
        assertFalse(frame().says("That was all."));

        assertEquals(mine, Files.readString(folder.resolve("project/scenes/dungeon.scene.json")), "the level of the player is as it was");
        click("Exit");
        assertTrue(app.inMenu());
        app.action("editor");
        assertTrue(view().editor().scene().entities().stream().anyMatch(entity -> entity.name.equals("mine")), "the editor opens the game of the player again");
        assertFalse(frame().says("Is this your first time here?"), "it is offered once");
    }

    /** The offer is on screen already. */
    private void accept() {
        assertTrue(frame().says("Is this your first time here?"));
        click("Start");
        at("Move the camera");
        assertTrue(Files.isRegularFile(folder.resolve("games/first-steps/scenes/dungeon.scene.json")));
    }

    @Test
    void theyWaitWhereTheyWereLeft() {
        start();
        click("Skip step");
        at("Place something");
        click("Skip step");
        at("Move it");
        click("Previous");
        at("Place something");
        click("Leave the first steps");
        assertFalse(frame().says("Place something"));
        click("First steps");
        at("Place something");
        click("Exit");
        close();
        open();
        app.action("editor");
        assertFalse(frame().says("Is this your first time here?"));
        assertFalse(frame().says("Place something"), "this is the game of the player");
        click("First steps");
        at("Place something");
        assertEquals(1, new Projects(folder, "", () -> "").list().stream().filter(game -> game.name().startsWith("First steps")).count());
    }

    @Test
    void theOfferTakesNoForAnAnswer() {
        app.action("editor");
        click("No, thanks");
        assertFalse(frame().says("Is this your first time here?"));
        assertFalse(Files.exists(folder.resolve("games")));
        click("Exit");
        app.action("editor");
        assertFalse(frame().says("Is this your first time here?"));
        // What is not saved is not lost for them.
        view().editor().change(() -> view().editor().scene().create("mine"));
        view().select(null);
        EditorView before = view();
        click("First steps");
        assertSame(before, view());
        assertTrue(frame().says("There are unsaved changes"));
        click("First steps");
        assertNotSame(before, view());
        at("Move the camera");
    }

    @Test
    void anotherWayAndUndoingAreFineToo() {
        start();
        for (int i = 0; i < 2; i++) click("Skip step");
        at("Move it");
        // Written, instead of dragged.
        Entity start = view().editor().scene().entities().stream().filter(entity -> entity.name.equals("start")).findFirst().orElseThrow();
        view().select(start);
        click("Position X");
        for (int i = 0; i < 6; i++) key("key.backspace");
        view().typed("4");
        key("key.enter");
        frame();
        view().key("key.z", true, false);
        next("A second room");

        // The gate first, so that nothing opens it, and then its signal by hand.
        click("Skip step");
        at("A gate that opens");
        click("Search");
        view().typed("gate");
        click("+ gate");
        click(on(6, 0, 0));
        assertEquals("", view().editor().selected().get(Mover.class).on);
        Entity gate = view().editor().selected();
        click("Clear the search");
        assertTrue(view().shows("Search"));
        search("button");
        click("+ button");
        click(on(9, 0, 5));
        Entity button = view().editor().selected();
        assertTrue(frame().says("The gate does not wait for the button."));
        view().editor().change(() -> gate.get(Mover.class).on = button.get(Trigger.class).signal);
        assertTrue(frame().says("Done!"));
        // Undone while it says so: it is not asked for again.
        view().key("key.z", true, false);
        next("An enemy");

        // The place of the steps is another level now, whose objects have the same numbers.
        click("Previous");
        click("Previous");
        click("Previous");
        at("Move it");
        view().select(null);
        view().key("key.s", true, false);
        click("Levels");
        click("New level");
        for (int i = 0; i < 80; i++) frame();
        at("Move it");
        assertFalse(frame().says("Done!"), "nobody moved anything");
    }

    @Test
    void theSecondTimeIsAnotherLevel() throws Exception {
        start();
        view().editor().change(() -> view().editor().scene().create("made here"));
        view().key("key.s", true, false);
        for (int i = 0; i < DepthsSteps.ALL.size(); i++) click(frame().says("Done!") ? "Next step" : "Skip step");
        at("That was all.");
        click("Close");
        click("First steps");
        at("Move the camera");
        assertTrue(Files.readString(folder.resolve("games/first-steps/scenes/dungeon.scene.json")).contains("made here"));
        assertTrue(Files.isRegularFile(folder.resolve("games/first-steps/scenes/level 2.scene.json")));
        assertTrue(view().editor().scene().entities().stream().noneMatch(entity -> entity.name.equals("made here")));
    }

    @Test
    void aGameThatIsGoneIsMadeAgain() throws Exception {
        start();
        click("Skip step");
        click("Exit");
        try (Stream<Path> files = Files.walk(folder.resolve("games/first-steps"))) {
            for (Path file : files.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(file);
        }
        app.action("editor");
        click("First steps");
        at("Move the camera");
    }

    @Test
    void itCanBePlayedFromTheBeginning() {
        for (Scene scene : List.of(Level.first(), Level.serializer().read(Level.serializer().write(Level.first())))) {
            var said = LevelCheck.of(scene, Level.serializer(), List.of(), model -> true, model -> List.of(), sound -> true);
            // The altar waits for its room, which is what one of the steps is about.
            assertEquals(List.of("altar"), said.stream().map(problem -> problem.entity().name).toList());
            assertFalse(said.getFirst().error());
        }
    }

    // ---- Help ----

    private static final String SCREENS = "../engine-core/src/main/java/dev/deritu/blockgine/editor/ScreenView.java";

    @Test
    void everyComponentIsExplained() throws Exception {
        List<String> missing = new ArrayList<>(), stale = new ArrayList<>();
        Map<String, String> all = new TreeMap<>(Help.texts());
        all.putAll(DepthsHelp.texts());
        all.keySet().removeIf(key -> key.startsWith("button.") || key.startsWith("object.") || key.startsWith("piece."));
        for (String type : Level.serializer().types()) {
            if (DepthsHelp.of(type) == null) missing.add(type);
            all.remove(type);
            explained(type, Level.serializer().create(type).getClass(), all, missing);
        }
        // The values of an element of a screen are not those of a component.
        String screens = Files.readString(Path.of(SCREENS));
        all.keySet().removeIf(key -> key.startsWith("design.") && screens.contains("\"" + key.substring(7) + "\""));
        assertEquals(List.of(), missing, "write them in Help or DepthsHelp");
        assertEquals(Map.of(), all, "nothing has these");
    }

    private static void explained(String type, Class<?> of, Map<String, String> all, List<String> missing) {
        for (var field : of.getFields()) {
            var parts = field.getAnnotation(dev.deritu.blockgine.scene.Parts.class);
            if (parts != null) explained(type + "." + field.getName(), parts.of(), all, missing);
            Class<?> kind = field.getType();
            if (Modifier.isStatic(field.getModifiers()) || Modifier.isTransient(field.getModifiers()) || kind != float.class && kind != int.class && kind != String.class && kind != boolean.class && kind != Boolean.class) continue;
            // A script is not written in a box.
            if (DepthsHelp.of(type + "." + field.getName()) == null && !Help.PLAIN.contains(field.getName())) missing.add(type + "." + field.getName());
            all.remove(type + "." + field.getName());
        }
    }

    @Test
    void theButtonsAndThePiecesThatAreExplainedAreThere() throws Exception {
        String view = Files.readString(Path.of("../engine-core/src/main/java/dev/deritu/blockgine/editor/EditorView.java")) + Files.readString(Path.of(SCREENS));
        for (String key : Help.texts().keySet()) if (key.startsWith("button.")) assertTrue(view.contains("\"" + key.substring(7).replace('_', ' ')), key);
        DepthsEditor editor = new DepthsEditor(folder, null, app.language(), open -> {}, level -> {}, () -> {});
        List<String> names = editor.palette().stream().map(EditorHost.Item::name).toList();
        for (EditorHost.Item item : editor.palette()) if (item.group().equals("Logic")) {
            boolean said = item.name().equals("ladder") || editor.help(item) != null;
            assertTrue(said, item.name());
        }
        for (String item : List.of("room", "door", "start", "altar", "chest")) assertTrue(names.contains(item) && DepthsHelp.item(item) != null, item);
    }

    @Test
    void thePointerAndTheKeyboardAskWhatAValueIs() {
        app.action("editor");
        click("No, thanks");
        Entity gate = view().editor().scene().entities().stream().filter(entity -> entity.name.equals("secret gate")).findFirst().orElseThrow();
        view().select(gate);
        frame();
        view().pointer(W - 20, 40);
        for (int i = 0; i < 60 && !view().shows("Then"); i++) {
            view().scroll(-1);
            frame();
        }
        Vector3f loop = view().find("Then");
        view().pointer(loop.x, loop.y);
        assertFalse(frame().says(Help.of("mover.then")), "not at once");
        for (int i = 0; i < 12; i++) frame();
        assertTrue(frame().says(Help.of("mover.then")));
        view().pointer(loop.x + 1, loop.y);
        assertFalse(frame().says(Help.of("mover.then")), "it goes when the pointer moves");

        click("Then");
        assertFalse(frame().says(Help.of("mover.then")), "who writes sees what they write");
        key("key.f1");
        assertTrue(frame().says(Help.of("mover.then")));
        key("key.tab");
        assertTrue(frame().says(Help.of("mover.moveX")));
        key("key.f1");
        assertFalse(frame().says(Help.of("mover.moveX")));
        key("key.escape");

        view().select(null);
        frame();
        Vector3f check = view().find("Check");
        view().pointer(check.x, check.y);
        for (int i = 0; i < 12; i++) frame();
        assertTrue(frame().says(Help.of("button.Check")));
    }

    /** A component of a plugin has no text, and that is no mistake. */
    @Test
    void whatIsUnknownSaysNothing() {
        assertNull(DepthsHelp.of("something of a plugin"));
        assertNull(DepthsHelp.of("something of a plugin.on"));
    }
}
