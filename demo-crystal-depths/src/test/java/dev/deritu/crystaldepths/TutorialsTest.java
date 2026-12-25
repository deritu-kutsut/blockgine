package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.editor.EditorView;
import dev.deritu.blockgine.editor.Guide;
import dev.deritu.blockgine.logic.Mover;
import dev.deritu.blockgine.logic.Script;
import dev.deritu.blockgine.project.Projects;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.PointLight;
import dev.deritu.blockgine.tutorial.Tutorial;
import dev.deritu.blockgine.ui.UiPainter;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.joml.Vector3f;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The tutorials of the editor by level: their texts, and each one done from its first step to its last. */
class TutorialsTest {
    private static final float W = 1280, H = 720;

    /** Every text on screen. */
    private static final class Screen implements UiPainter {
        final List<String> texts = new ArrayList<>();

        public void rect(float x, float y, float w, float h, float radius, int color) {}

        public void ellipse(float x, float y, float w, float h, int color) {}

        public void text(String text, float x, float y, float w, float h, float size, int color, boolean bold, int align, int valign) {
            texts.add(text);
        }

        public void lines(List<Line> lines, float x, float y, float w, float h) {}

        public void image(String image, float x, float y, float w, float h, int tint) {}

        public float textWidth(String text, float size, boolean bold) {
            return 0;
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

    @SuppressWarnings("unchecked")
    private static Set<String> words(String folder, String code) throws IOException {
        try (InputStream in = TutorialsTest.class.getResourceAsStream(folder + "/" + code + ".json")) {
            Map<String, String> read = new Gson().fromJson(new String(in.readAllBytes(), StandardCharsets.UTF_8), Map.class);
            return read.keySet();
        }
    }

    @Test
    void everyTextIsInEveryLanguage() throws IOException {
        Set<String> used = new TreeSet<>(List.of("Tutorials", "The tutorials wait in Levels, on the right", "Choose your level. Each tutorial has a game of its own: nothing of yours changes."));
        for (Guide.Course course : DepthsTutorials.COURSES) {
            used.addAll(List.of(course.label(), course.title()));
            Tutorial tutorial = DepthsTutorials.tutorial(course.id());
            assertEquals(course.id(), tutorial.id());
            assertEquals(course.title(), tutorial.title());
            for (Tutorial.Step step : tutorial.steps()) used.addAll(List.of(step.title(), step.description()));
        }
        Language language = new Language().addShipped(Language.class, "/blockgine/lang", DepthsApp.LANGUAGES).addShipped(DepthsAssets.class, DepthsTutorials.LANG, DepthsApp.LANGUAGES);
        for (String code : DepthsApp.LANGUAGES) {
            Set<String> known = new TreeSet<>(words("/blockgine/lang", code));
            known.addAll(words("/crystal-depths/lang", code));
            Set<String> own = words(DepthsTutorials.LANG, code);
            assertTrue(Collections.disjoint(known, own), code + " translates something twice");
            known.addAll(own);
            assertTrue(known.containsAll(used), code + " lacks " + used.stream().filter(text -> !known.contains(text)).toList());
            language.use(code);
            for (Guide.Course course : DepthsTutorials.COURSES) assertTrue(Projects.validName(language.tr(course.title())), code + " " + course.id());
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

    private void click(Vector3f at) {
        frame();
        EditorView view = view();
        view.pointer(at.x, at.y);
        view.press(0, false);
        view.release(0);
    }

    private void click(String label) {
        frame();
        click(view().find(label));
    }

    /** Scrolls the panel on the right until the button is there. */
    private void reveal(String label) {
        frame();
        view().pointer(W - 40, H / 2);
        for (int i = 0; i < 80 && !view().shows(label); i++) {
            view().scroll(-1);
            frame();
        }
        assertTrue(view().shows(label), label);
    }

    private void key(String key) {
        view().key(key, false, false);
        view().keyUp(key);
    }

    /** Writes over what a box says. */
    private void write(String box, String text) {
        click(box);
        for (int i = 0; i < 30; i++) key("key.backspace");
        for (char letter : text.toCharArray()) view().typed("" + letter);
    }

    /** Looks for a piece in the list and places it in the middle of the screen. */
    private Entity place(String piece, float x, float z) {
        write("Search", piece);
        for (int i = 0; i < 200 && !frameShows("+ " + piece); i++) pause();
        click("+ " + piece);
        view().camera().target.set(x, 0, z);
        click(view().camera().project(new Vector3f(x, 0, z), W, H));
        assertNotNull(view().editor().selected(), piece);
        return view().editor().selected();
    }

    private boolean frameShows(String label) {
        frame();
        return view().shows(label);
    }

    /** The list of what can be placed is read on another thread from time to time. */
    private static void pause() {
        try {
            Thread.sleep(5);
        } catch (InterruptedException e) {
            throw new AssertionError(e);
        }
    }

    private void start(String course, String first) {
        app.action("editor");
        click("No, thanks");
        click("Tutorials");
        click(course);
        frame();
        at(first);
    }

    /** A step is known by what it asks for. */
    private void at(String description) {
        List<String> texts = frame().texts;
        assertTrue(texts.contains(description), description + " is not on screen: " + texts);
    }

    /** The step says that it is done and gives way to the next one by itself. */
    private void next(String description) {
        assertTrue(frame().texts.contains("Done!"), "not done before " + description + ": " + frame().texts);
        for (int i = 0; i < 60; i++) frame();
        at(description);
    }

    private static String description(String course, int step) {
        return DepthsTutorials.tutorial(course).steps().get(step).description();
    }

    private void end() {
        assertTrue(frame().texts.contains("Done!"), "the last step: " + frame().texts);
        for (int i = 0; i < 60; i++) frame();
        assertTrue(frame().texts.stream().anyMatch(text -> text.startsWith("That was all.")));
    }

    private void play() {
        click("Play");
        // The match is made on another thread.
        for (int i = 0; i < 2000 && app.session() == null; i++) {
            frame();
            pause();
        }
        assertNotNull(app.session(), "no match: " + frame().texts);
        app.action("leave");
        frame();
    }

    @Test
    void beginnerFromStartToEnd() throws Exception {
        String id = "beginner";
        start("Beginner", description(id, 0));
        view().camera().yaw += 0.5f;
        view().camera().target.x += 2;
        next(description(id, 1));
        Entity barrel = place("barrel", 3, 5);
        next(description(id, 2));
        view().editor().change(() -> barrel.transform.position.x += 1);
        next(description(id, 3));
        write("Name", "loot");
        key("key.enter");
        next(description(id, 4));
        click("Duplicate");
        next(description(id, 5));
        click("Delete");
        next(description(id, 6));
        click("Undo");
        next(description(id, 7));
        view().key("key.s", true, false);
        next(description(id, 8));
        play();
        end();
        assertTrue(Files.isRegularFile(folder.resolve("games/beginner-tutorial/scenes/dungeon.scene.json")), "a game of its own");
    }

    @Test
    void intermediateFromStartToEnd() {
        String id = "intermediate";
        start("Intermediate", description(id, 0));
        place("button", 9, 5);
        next(description(id, 1));
        place("gate", 6, 0);
        next(description(id, 2));
        click("Signals");
        next(description(id, 3));
        Entity light = place("light", 3, 8);
        next(description(id, 4));
        view().editor().change(() -> light.get(PointLight.class).radius += 1);
        next(description(id, 5));
        reveal("+ Mover");
        click("+ Mover");
        next(description(id, 6));
        view().editor().change(() -> light.get(Mover.class).moveY = 2);
        next(description(id, 7));
        click("Check");
        next(description(id, 8));
        play();
        end();
    }

    @Test
    void professionalFromStartToEnd() {
        String id = "professional";
        start("Professional", description(id, 0));
        Entity script = place("script", 3, 5);
        next(description(id, 1));
        view().editor().change(() -> script.get(Script.class).text = Script.EXAMPLE.replace("Hello", "Hi"));
        next(description(id, 2));
        place("barrel", 9, 5);
        reveal("Make blueprint");
        write("Blueprint", "crate set");
        key("key.enter");
        reveal("Make blueprint");
        click("Make blueprint");
        next(description(id, 3));
        place("crate set", 3, 8);
        next(description(id, 4));
        Entity one = place("light", 2, 3), other = place("light", 9, 8);
        view().editor().selectAll(List.of(one, other));
        click("Group");
        next(description(id, 5));
        click("Check");
        next(description(id, 6));
        view().key("key.s", true, false);
        next(description(id, 7));
        play();
        next(description(id, 8));
        click("Levels");
        reveal("Share game");
        click("Share game");
        end();
    }

    @Test
    void aTutorialWaitsWhereItWasLeft() {
        start("Beginner", description("beginner", 0));
        click("Skip step");
        at(description("beginner", 1));
        click("Exit");
        close();
        open();
        app.action("editor");
        assertFalse(frame().texts.contains(description("beginner", 1)), "this is the game of the player");
        click("Tutorials");
        click("Beginner");
        at(description("beginner", 1));
    }
}
