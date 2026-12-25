package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.audio.AudioOutput;
import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.core.SaveStore;
import dev.deritu.blockgine.editor.EditorView;
import dev.deritu.blockgine.minecraft.MinecraftFiles;
import dev.deritu.blockgine.plugin.Extensions;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.ui.UiPainter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.BooleanSupplier;
import org.joml.Vector3f;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What the player does while the disk is still at work with what was asked before. */
class WritingTest {
    private static final float FRAME = 1 / 60f;
    @TempDir
    Path folder;
    private final Deque<Runnable> disk = new ArrayDeque<>();
    private final List<String> done = new ArrayList<>(), texts = new ArrayList<>();
    private DepthsEditor host;
    private EditorView view;

    /** Only keeps the words. */
    private final UiPainter painter = new UiPainter() {
        @Override
        public void rect(float x, float y, float w, float h, float radius, int color) {}

        @Override
        public void ellipse(float x, float y, float w, float h, int color) {}

        @Override
        public void text(String text, float x, float y, float w, float h, float size, int color, boolean bold, int align, int valign) {
            texts.add(text);
        }

        @Override
        public void lines(List<Line> lines, float x, float y, float w, float h) {}

        @Override
        public void image(String image, float x, float y, float w, float h, int tint) {}
    };

    @BeforeEach
    void open() {
        Language language = new Language();
        host = new DepthsEditor(new Extensions(), folder, null, language, new ItemTexts(language), new Things(), new SaveStore(folder, disk::add), open -> done.add("play"), level -> done.add(level), () -> done.add("exit"));
        view = new EditorView(host, host.scene());
        frame();
    }

    private void frame() {
        view.update(FRAME, 1600, 900);
        texts.clear();
        view.drawInterface(painter);
    }

    private void click(String button) {
        frame();
        Vector3f at = view.find(button);
        assertNotNull(at, button);
        view.pointer(at.x, at.y);
        view.press(0, false);
        view.release(0);
    }

    private void write() {
        while (!disk.isEmpty()) disk.poll().run();
        frame();
    }

    private void edit(String name) {
        view.editor().change(() -> view.editor().scene().create(name));
    }

    private boolean shown(String text) {
        frame();
        return texts.stream().anyMatch(t -> t.startsWith(text));
    }

    private Scene saved(String level) {
        return host.serializer().read(host.read(level));
    }

    private static boolean has(Scene scene, String name) {
        return scene.entities().stream().anyMatch(e -> e.name.equals(name));
    }

    @Test
    void theEditorLeavesOnlyOnceTheLevelIsThere() {
        edit("one");
        view.key("key.s", true, false);
        edit("two");
        view.key("key.s", true, false);
        assertFalse(shown("Saved") || view.editor().unsaved());
        click("Exit");
        assertTrue(done.isEmpty() && view.writing());
        write();
        assertEquals(List.of("exit"), done);
        assertTrue(has(saved(DepthsAssets.MAIN), "two") && !view.writing());
    }

    @Test
    void playWaitsForTheLevelAndAnotherOneIsOpenedAfterIt() {
        edit("one");
        click("Play");
        frame();
        assertEquals(List.of(), done);
        write();
        assertEquals(List.of("play"), done);
        click("Levels");
        click("New level");
        assertEquals(List.of("play"), done);
        write();
        assertEquals(List.of("play", "level 2"), done);
        assertTrue(shown("Now editing level 2") && !view.editor().unsaved());
    }

    @Test
    void whatCouldNotBeWrittenIsStillInTheEditor() throws Exception {
        // A file in the place of the folder.
        Files.writeString(folder.resolve("scenes"), "");
        edit("one");
        view.key("key.s", true, false);
        click("Exit");
        write();
        assertTrue(shown("Could not save:"), texts::toString);
        assertTrue(done.isEmpty() && view.editor().unsaved() && has(view.editor().scene(), "one"));
        click("Play");
        write();
        assertTrue(done.isEmpty(), "the level from before is not the one that was asked for");
        Files.delete(folder.resolve("scenes"));
        view.key("key.s", true, false);
        write();
        assertTrue(shown("Saved") && !view.editor().unsaved() && has(saved(DepthsAssets.MAIN), "one"));
    }

    /** The level of the example is written and its rules are not, and it would be another game without them. */
    @Test
    void theRulesOfAnExampleThatCouldNotBeWrittenAreSaid() throws Exception {
        click("Levels");
        click("Example <");
        click("Start from this example");
        click("Start from this example");
        Files.createDirectories(folder.resolve("rules.json/in the way"));
        write();
        assertTrue(shown("Could not save:"), texts::toString);
    }

    @Test
    void piecesOnTheirWayKeepTheirNames() {
        assertEquals("piece", host.keep("piece", "1"));
        assertEquals("piece 2", host.keep("piece", "2"));
        write();
        for (String name : List.of("piece", "piece 2")) assertTrue(Files.isRegularFile(folder.resolve("pieces/" + name + ".piece.json")));
    }

    private static void until(DepthsApp app, BooleanSupplier done) throws InterruptedException {
        for (int i = 0; i < 4000 && !done.getAsBoolean(); i++) {
            app.frame(FRAME, 1280, 720);
            Thread.sleep(5);
        }
        assertTrue(done.getAsBoolean());
    }

    private DepthsApp app() {
        // Any source has threads of its own, and one for the saves.
        return new DepthsApp(DepthsAssets.open(), AudioOutput.SILENT, folder, "One", "en", () -> {}, new Things(new Things.Source() {
            @Override
            public MinecraftFiles files() {
                return path -> null;
            }

            @Override
            public Things.Skin skin() {
                return null;
            }

            @Override
            public int version() {
                return 0;
            }
        }));
    }

    @Test
    void gamesAreSharedAndDeletedWhileTheMenuGoesOn() throws Exception {
        DepthsApp app = app();
        app.action("games");
        app.action("game create");
        app.gameName("Castle");
        app.action("game name save");
        app.action("game share");
        assertTrue(app.writing());
        app.action("game delete");
        app.drop(List.of(folder.resolve("shared/Castle.mygame")));
        until(app, () -> !app.writing());
        assertTrue(Files.isRegularFile(folder.resolve("shared/Castle.mygame")));
        assertFalse(Files.exists(folder.resolve("games/castle")), "nothing else was done meanwhile");
        app.action("game delete");
        app.action("game delete");
        until(app, () -> !app.writing());
        assertTrue(Files.isDirectory(folder.resolve("deleted/my-game-2")));
        // One without levels says so, as before.
        app.action("game share");
        until(app, () -> !app.writing());
        app.frame(FRAME, 1280, 720);
        texts.clear();
        app.drawInterface(painter);
        assertTrue(texts.stream().anyMatch(t -> t.startsWith("Save a level")), texts::toString);
        app.close();
    }

    @Test
    void allIsWrittenBeforeItCloses() throws Exception {
        DepthsApp app = app();
        app.action("new");
        until(app, () -> app.view() != null);
        app.action("leave");
        assertTrue(app.inMenu());
        app.action("sound");
        app.action("games");
        app.action("game create");
        app.action("game share");
        app.close();
        assertNotNull(new SaveStore(folder.resolve("saves")).load("progress", Progress.class).moment);
        try (var files = Files.walk(folder)) {
            List<String> names = files.map(f -> f.getFileName().toString()).toList();
            assertTrue(names.contains("settings.json") && names.stream().anyMatch(n -> n.endsWith(".mygame")) && names.stream().noneMatch(n -> n.endsWith(".tmp")), names::toString);
        }
    }
}
