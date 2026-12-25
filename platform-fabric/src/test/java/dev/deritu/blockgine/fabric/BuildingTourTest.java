package dev.deritu.blockgine.fabric;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.crystaldepths.DepthsApp;
import dev.deritu.crystaldepths.DepthsAssets;
import dev.deritu.blockgine.ui.UiPainter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The steps of the tour in the real game, without its window. */
class BuildingTourTest {
    @TempDir
    Path folder;

    @Test
    void everyStepDoesWhatItSays() throws Exception {
        goes(hands -> new BuildingTour(hands, folder), 15);
    }

    @Test
    void theOneOfTheBlueprintsToo() throws Exception {
        goes(BlueprintTour::new, 11);
    }

    @Test
    void theOneOfTheWaterToo() throws Exception {
        goes(WaterTour::new, 9);
    }

    /** The signal is chosen with the keys, renamed and taken back. */
    @Test
    void theSignalsAreJoined() throws Exception {
        goes(SignalsTour::new, 3);
    }

    @Test
    void theScreensAreDesigned() throws Exception {
        goes(ScreensTour::new, 8);
    }

    @Test
    void theOneOfTheExamplesToo() throws Exception {
        List<String> pictures = goes(SamplesTour::new, -1);
        assertTrue(pictures.containsAll(List.of("example-last_stand-start", "example-long_run-won", "example-up_the_cliff-jump")), pictures.toString());
    }

    @Test
    void theOneOfTheRulesToo() throws Exception {
        assertEquals(List.of("rules-of-an-example", "rules-one-hit", "rules-match", "rules-usual"), goes(RulesTour::new, -1));
    }

    @Test
    void theOneOfTheItemsToo() throws Exception {
        goes(ItemsTour::new, 9);
    }

    @Test
    void theOneOfTheMovesToo() throws Exception {
        List<String> pictures = goes(MovesTour::new, -1);
        assertEquals(java.util.Set.of("moves-level", "moves-jump", "moves-climb", "moves-swim"), java.util.Set.copyOf(pictures));
    }

    /** The bot wins, and each attack that it saw has a picture. */
    @Test
    void theOneOfTheEnemiesToo() throws Exception {
        List<String> pictures = goes(FoesTour::new, -1);
        assertTrue(pictures.containsAll(List.of("enemies-boss", "enemies-placing", "enemies-placed", "enemies-fallen")) && pictures.size() >= 6, pictures.toString());
    }

    /** The self test runs in the language of the player. The one of the screens goes through each, and the others through one more. */
    @Test
    void theyGoInTheOtherLanguagesToo() throws Exception {
        Map<String, Function<BuildingTour.Hands, Tour>> more = Map.of("de", RulesTour::new, "es", SignalsTour::new, "fr", ItemsTour::new, "ja", BlueprintTour::new);
        for (String language : List.of("de", "es", "fr", "ja", "pt_br", "zh_cn")) {
            goes(ScreensTour::new, 8, language, Files.createDirectories(folder.resolve(language)));
            if (more.containsKey(language)) goes(more.get(language), -1, language, Files.createDirectories(folder.resolve(language + " more")));
        }
    }

    private List<String> goes(Function<BuildingTour.Hands, Tour> made, int seen) throws Exception {
        return goes(made, seen, "en_us", folder);
    }

    private List<String> goes(Function<BuildingTour.Hands, Tour> made, int seen, String language, Path folder) throws Exception {
        List<String> wrong = new ArrayList<>(), pictures = new ArrayList<>();
        DepthsApp app = new DepthsApp(DepthsAssets.open(), (name, volume, pitch, pan) -> {}, folder, "Ana", language, () -> {});
        app.action("editor");
        Tour tour = made.apply(new BuildingTour.Hands() {
            public DepthsApp app() {
                return app;
            }

            public float width() {
                return 1280;
            }

            public float height() {
                return 720;
            }

            public void move(float x, float y) {
                if (app.editor() != null) app.editor().pointer(x, y);
                else app.pointer(x, y);
            }

            public void button(int button, boolean down) {
                if (down) app.editor().press(button, false);
                else if (app.editor() != null) app.editor().release(button);
            }

            public void key(int key, int modifiers, boolean down) {
                if (app.editor() == null) {
                    if (down) app.input().press(EngineScreen.editorKey(key));
                    else app.input().release(EngineScreen.editorKey(key));
                } else if (down) app.editor().key(EngineScreen.editorKey(key), modifiers != 0, false);
                else app.editor().keyUp(EngineScreen.editorKey(key));
            }

            public void type(String text) {
                app.editor().typed(text);
            }

            public void drop(Path file) {
                app.drop(List.of(file));
            }

            public void picture(String name) {
                pictures.add(name);
            }

            public void doing(String what) {}

            public void wrong(String what) {
                wrong.add(what);
            }
        });
        UiPainter nothing = new UiPainter() {
            public void rect(float x, float y, float w, float h, float radius, int color) {}

            public void ellipse(float x, float y, float w, float h, int color) {}

            public void text(String text, float x, float y, float w, float h, float size, int color, boolean bold, int align, int valign) {}

            /** The letters of Minecraft take less than six of its pixels each, and the page of the screens warns of what does not fit. */
            public float textWidth(String text, float size, boolean bold) {
                return text.length() * size * 0.55f;
            }

            public void lines(List<Line> lines, float x, float y, float w, float h) {}

            public void image(String image, float x, float y, float w, float h, int tint) {}
        };
        // The first steps are offered once, in front of the scene.
        app.frame(1 / 60f, 1280, 720);
        app.drawInterface(nothing);
        var no = app.editor().find("No, thanks");
        app.editor().pointer(no.x, no.y);
        app.editor().press(0, false);
        app.editor().release(0);
        do {
            for (int i = 0; i < 3; i++) {
                app.frame(1 / 60f, 1280, 720);
                if (app.scene() != null) app.scene().still();
                app.drawInterface(nothing);
            }
            // The match goes at its own pace.
            Thread.sleep(app.session() == null ? 5 : 50);
        } while (tour.next());
        app.close();
        assertEquals(List.of(), wrong, language);
        if (seen >= 0) assertEquals(seen, pictures.size(), pictures.toString());
        assertNotNull(app.editor(), "it comes back to the editor");
        return pictures;
    }
}
