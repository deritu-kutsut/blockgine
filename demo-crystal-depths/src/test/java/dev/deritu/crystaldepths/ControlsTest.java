package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.deritu.blockgine.audio.AudioOutput;
import dev.deritu.blockgine.core.SaveStore;
import dev.deritu.blockgine.input.InputMap;
import dev.deritu.blockgine.ui.UiPainter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What the player chose: the keys, and the options about hearing, seeing and playing. */
class ControlsTest {
    @TempDir
    Path folder;
    private final Map<String, Integer> texts = new HashMap<>();
    private final Map<String, Float> heard = new HashMap<>();

    private DepthsApp open() {
        AudioOutput audio = (name, volume, pitch, pan) -> heard.put(name, volume);
        DepthsApp app = new DepthsApp(DepthsAssets.open(), audio, folder, "Ana", "en_us", () -> {});
        frame(app);
        return app;
    }

    private void frame(DepthsApp app) {
        app.frame(0.034f, 1280, 720);
        texts.clear();
        app.drawInterface(new UiPainter() {
            public void rect(float x, float y, float w, float h, float radius, int color) {}

            public void ellipse(float x, float y, float w, float h, int color) {}

            public void text(String text, float x, float y, float w, float h, float size, int color, boolean bold, int align, int valign) {
                texts.put(text, color);
            }

            public void lines(List<Line> lines, float x, float y, float w, float h) {}

            public void image(String image, float x, float y, float w, float h, int tint) {}
        });
    }

    private void click(DepthsApp app, String label) {
        frame(app);
        // Whatever is further down comes with its row.
        for (int i = 0; i < 2; i++) {
            app.settingsWindow.board.hots().stream().filter(hot -> hot.label().equals(label) && hot.show() != null).forEach(hot -> hot.show().run());
            frame(app);
        }
        Board.Area area = app.settingsWindow.board.hots().stream().filter(hot -> hot.label().equals(label)).findFirst().orElseThrow(() -> new AssertionError(label)).area();
        app.click(area.x() + area.width() / 2, area.y() + area.height() / 2);
        app.released();
        frame(app);
    }

    private void write(String name, String text) throws Exception {
        Files.writeString(Files.createDirectories(folder.resolve("saves")).resolve(name), text);
    }

    @Test
    void everyActionHasANameAndNoneIsInTheWayOfAnother() {
        InputMap input = DepthsApp.bind(new InputMap());
        for (String action : input.actions()) {
            assertFalse(input.group(action).isEmpty(), action);
            for (boolean pad : new boolean[] {false, true}) assertEquals(List.of(), input.rivals(action, pad), action);
        }
        // What may be used by an action that is added.
        assertEquals(Set.of("ability2"), input.actions("pad.b"));
        for (int i = 1; i <= 4; i++) assertEquals(Set.of(), input.actions("pad.p" + i));
    }

    @Test
    void aKeyIsChosenAndKept() {
        try (DepthsApp app = open()) {
            app.action("controls");
            click(app, "key:dodge");
            assertTrue(texts.containsKey("> Space / Left Shift <") || texts.containsKey("> Space / Shift <"), texts.toString());
            app.key("key.f", false);
            frame(app);
            // It is the one of the potion, and both say it.
            assertEquals(List.of("potion"), app.input().rivals("dodge", false));
            assertTrue(texts.containsKey("[ F ]"), texts.toString());
            assertEquals(dev.deritu.blockgine.ui.GuiColors.RED, texts.get("[ F ]"));
            click(app, "key:potion");
            app.asks("mouse.5");
            click(app, "pad:spin");
            app.key("key.o", false);
            assertFalse(app.settingsWindow.waiting(), "a key is not for the gamepad");
            assertEquals(Set.of("pad.lt"), app.input().pads("spin"));
            click(app, "key:mark");
            assertTrue(app.back());
            assertEquals(Set.of(), app.input().inputs("mark"), "Escape leaves it without a key");
            click(app, "key:mark");
            app.key(DepthsApp.BACK_TAB, false);
            assertEquals(Set.of("key.tab"), app.input().inputs("mark"), "with Shift it is the same key");
            click(app, "key:mark");
            assertTrue(app.back());
            click(app, "Done");
            assertFalse(app.overlaid());
        }
        try (DepthsApp app = open()) {
            assertEquals(Set.of("key.f"), app.input().inputs("dodge"));
            assertEquals(Set.of("mouse.5"), app.input().inputs("potion"));
            assertEquals(Set.of(), app.input().inputs("mark"));
            app.action("controls");
            click(app, "reset:dodge");
            assertEquals(Set.of("key.space", "key.shift"), app.input().inputs("dodge"));
            click(app, "Reset keys");
            assertEquals(Set.of("mouse.5"), app.input().inputs("potion"), "once is not enough");
            click(app, "Reset keys");
            assertEquals(Set.of("key.f"), app.input().inputs("potion"));
        }
        assertFalse(new SaveStore(folder.resolve("saves"), Runnable::run).load(Controls.FILE, Controls.Saved.class).games.containsKey(Controls.OWN));
    }

    @Test
    void aDamagedFileLeavesTheGameAsItWas() throws Exception {
        for (String text : List.of("", "{", "[]", "{\"games\":null}", "{\"games\":{\"crystal-depths\":null}}", "{\"games\":7}")) {
            write("controls.json", text);
            try (DepthsApp app = open()) {
                assertEquals(Set.of("key.f"), app.input().inputs("potion"), text);
            }
        }
        // What is good in one with mistakes is used.
        write("controls.json", "{\"games\":{\"crystal-depths\":{\"potion\":{\"key\":\"../x\",\"pad\":\"key.a\"},\"dodge\":{\"key\":\"key.escape\"},\"spin\":{\"key\":\"key.u\"},\"nothing like that\":{\"key\":\"key.p\"},\"bag\":null}}}");
        try (DepthsApp app = open()) {
            assertEquals(Set.of("key.f"), app.input().inputs("potion"));
            assertEquals(Set.of("pad.y"), app.input().pads("potion"));
            assertEquals(Set.of("key.u"), app.input().inputs("spin"));
            assertTrue(app.input().inputs("dodge").contains("key.space"));
            assertFalse(app.input().actions().contains("nothing like that"));
        }
    }

    @Test
    void theNamesFollowTheLanguageAndTheKeyboard() {
        try (DepthsApp app = open()) {
            assertEquals("Click", app.input().label("attack"));
            for (int i = 0; i < 9 && !app.language().code().equals("es"); i++) app.action("language");
            assertEquals("Clic", app.input().label("attack"));
            app.keyNames(name -> name.equals("key.w") ? "Z" : null);
            assertEquals("Z", app.input().label("up"), "as on a French keyboard");
        }
    }

    @Test
    void theOptionsOfBeforeGoOn() throws Exception {
        write("settings.json", "{\"volume\":1,\"rayTracing\":false,\"language\":\"en\"}");
        try (DepthsApp app = open()) {
            assertEquals(0.25f, app.volume());
            assertEquals(0.25f, app.musicVolume());
        }
        write("settings.json", "{\"volume\":4,\"comfort\":{\"general\":900,\"music\":-5,\"effects\":50,\"shake\":9,\"flashes\":-1,\"texts\":40}}");
        try (DepthsApp app = open()) {
            assertEquals(1, app.volume());
            assertEquals(0, app.musicVolume());
            app.action("sounds");
            frame(app);
            assertTrue(texts.containsKey("Effects: 50%"), texts.toString());
            app.action("accessibility");
            frame(app);
            assertTrue(texts.containsKey("Larger") && texts.containsKey("Full") && texts.containsKey("No"), texts.toString());
        }
    }

    @Test
    void eachSoundHasItsVolume() {
        Comfort comfort = new Comfort().checked(4);
        comfort.voices = 20;
        comfort.effects = 60;
        comfort.windows = 0;
        assertEquals(0.2f, comfort.loud("minecraft:entity.zombie.ambient"), 0.001f);
        assertEquals(0.6f, comfort.loud("minecraft:entity.player.levelup"), 0.001f);
        assertEquals(0.6f, comfort.loud("minecraft:block.anvil.land"), 0.001f);
        assertEquals(0.6f, comfort.loud("swing"), 0.001f);
        assertEquals(0, comfort.windowsLoud());
        comfort.general = 50;
        assertEquals(0.1f, comfort.loud("minecraft:entity.zombie.ambient"), 0.001f);
    }

    @Test
    void theDangerIsSeenWithoutRedAndGreen() {
        Sight sight = new Sight();
        Comfort comfort = new Comfort();
        comfort.safe = true;
        comfort.shake = Comfort.LESS;
        comfort.flashes = Comfort.OFF;
        sight.set(comfort);
        assertEquals(0.5f, sight.shake);
        assertEquals(0, sight.flash);
        // As whoever has no red or no green sees them: the light and the blue are what is left.
        int[] all = {sight.danger(), sight.friend(), sight.player(0), sight.player(1), sight.player(2), sight.player(3), sight.player(4), sight.player(5)};
        for (int i = 0; i < all.length; i++) for (int j = 0; j < i; j++) {
            if (all[i] == all[j]) continue;
            float light = light(all[i]) - light(all[j]), blue = (all[i] & 255) - (all[j] & 255);
            assertTrue(Math.hypot(light, blue * 0.5f) > 25, Integer.toHexString(all[i]) + " and " + Integer.toHexString(all[j]));
        }
    }

    private static float light(int color) {
        return 0.45f * (color >> 16 & 255) + 0.5f * (color >> 8 & 255) + 0.05f * (color & 255);
    }
}
