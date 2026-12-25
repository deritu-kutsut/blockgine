package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.ui.UiPainter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The windows of a villager and of an enchanting table with the real server, from the key that opens them to what is in the bag. */
class MarketScreensTest {
    @TempDir
    Path folder;
    private DepthsApp app;
    private final List<String> texts = new ArrayList<>(), images = new ArrayList<>(), sounds = new ArrayList<>();

    private void draw(int frames) {
        for (int i = 0; i < frames; i++) app.frame(0.05f, 1280, 720);
        texts.clear();
        images.clear();
        app.drawInterface(new UiPainter() {
            public void rect(float x, float y, float w, float h, float radius, int color) {}

            public void ellipse(float x, float y, float w, float h, int color) {}

            public void lines(List<Line> lines, float x, float y, float w, float h) {}

            public void text(String text, float x, float y, float w, float h, float size, int color, boolean bold, int align, int valign) {
                texts.add(text);
            }

            public void image(String image, float x, float y, float w, float h, int tint) {
                images.add(image);
            }
        });
    }

    private void key(String key) {
        if (!app.key(key, false)) {
            app.input().press(key);
            draw(1);
            app.input().release(key);
        }
        draw(6);
    }

    private boolean has(String label) {
        return app.items.hots().stream().anyMatch(hot -> hot.label().equals(label));
    }

    private void click(String label, boolean shift, boolean twice) {
        Board.Area area = app.items.hots().stream().filter(hot -> hot.label().equals(label)).findFirst().orElseThrow(() -> new AssertionError("Not on screen: " + label)).area();
        app.pointer(area.x() + area.width() / 2, area.y() + area.height() / 2);
        app.click(area.x() + area.width() / 2, area.y() + area.height() / 2, shift, twice);
        draw(6);
    }

    @Test
    void theWindowsDoWhatTheySay() throws Exception {
        Scene level = Level.blank(1);
        var at = Rooms.of(level).entrance(0);
        // Everything that is needed lies where the player begins.
        for (int i = 0; i < 2; i++) {
            Pickup item = level.create("gift").add(new Pickup());
            if (i == 0) item.coins = 300;
            else {
                item.item = Enchanting.LAPIS.id;
                item.count = 6;
            }
            item.entity().transform.position.set(at.x, at.y + 0.5f, at.z);
        }
        Merchant merchant = level.create("villager").add(new Merchant());
        merchant.profession = "farmer";
        merchant.entity().transform.position.set(at.x, at.y, at.z + 1.5f);
        Path file = Files.createDirectories(folder.resolve("project/scenes")).resolve("one.scene.json");
        Files.writeString(file, Level.serializer().write(level));
        try (DepthsApp opened = new DepthsApp(DepthsAssets.open(), (name, volume, pitch, pan) -> sounds.add(name), folder, "Ana", "en_us", () -> {})) {
            app = opened;
            app.action("levels");
            app.action("level play");
            draw(40);
            float coins = app.stats().get("coins");
            assertTrue(coins >= 300);
            assertTrue(texts.contains("E  Trade"), texts.toString());
            key("key.e");
            assertTrue(app.items.isOpen() && texts.contains("Farmer - Novice"), texts.toString());
            assertTrue(sounds.contains("trade open"));
            List<Trades.Offer> offers = Trades.of(merchant);
            int sells = 0;
            while (offers.get(sells).buys()) sells++;
            // One click only shows it.
            click("offer " + (sells + 1), false, false);
            assertEquals(coins, app.stats().get("coins"));
            click("gets", false, false);
            assertEquals(coins - offers.get(sells).coins(), app.stats().get("coins"));
            assertEquals(offers.get(sells).many() + (offers.get(sells).ware().equals(Ware.of("bread")) ? 3 : 0), app.items.bag.count(offers.get(sells).ware()));
            assertTrue(sounds.contains("trade"));
            // Until there are none, and nothing more happens after that.
            for (int i = 0; i < 6; i++) click("offer " + (sells + 1), true, false);
            assertEquals(coins - offers.get(sells).stock() * offers.get(sells).coins(), app.stats().get("coins"));
            assertTrue(sounds.contains("refuse"));
            // Without anything to sell it is not even asked for.
            click("offer 1", true, false);
            assertEquals(coins - offers.get(sells).stock() * offers.get(sells).coins(), app.stats().get("coins"));
            key("key.e");
            assertFalse(app.items.isOpen());

            key("key.e");
            assertTrue(app.items.isOpen());
            app.items.close();
            app.action("leave");
        }
        merchant.entity().remove();
        Enchanter table = level.create("table").add(new Enchanter());
        table.entity().transform.position.set(at.x, at.y, at.z + 1.5f);
        Files.writeString(file, Level.serializer().write(level));
        try (DepthsApp opened = new DepthsApp(DepthsAssets.open(), (name, volume, pitch, pan) -> sounds.add(name), folder, "Ana", "en_us", () -> {})) {
            app = opened;
            app.action("levels");
            app.action("level play");
            draw(40);
            float coins = app.stats().get("coins");
            assertTrue(texts.contains("E  Enchant an item"), texts.toString());
            Ware before = app.items.bag.ware(0);
            key("key.e");
            // What is in the hand is there already.
            assertTrue(has("offer 3"), texts.toString());
            Ware into = Enchanting.offer(table, 0, before, 1);
            click("offer 2", false, false);
            assertEquals(into, app.items.bag.ware(0));
            assertEquals(coins - Enchanting.price(1, 1), app.stats().get("coins"));
            assertEquals(4, app.items.bag.count(Ware.of(Enchanting.LAPIS)));
            assertFalse(has("offer 1"), "it only takes plain things");
            assertTrue(images.contains(ItemTexts.icon(into)) && ItemTexts.icon(into).endsWith("*"), images.toString());
            // The bag says what it has now.
            key("key.e");
            key("key.i");
            click("slot 5", false, false);
            Board.Area area = app.items.hots().stream().filter(hot -> hot.label().equals("slot 0")).findFirst().orElseThrow().area();
            app.pointer(area.x() + 5, area.y() + 5);
            draw(1);
            Enchant first = into.enchants().getFirst();
            assertTrue(texts.contains(app.items.texts.enchant(first, into.level(first))), texts.toString());
        }
    }
}
