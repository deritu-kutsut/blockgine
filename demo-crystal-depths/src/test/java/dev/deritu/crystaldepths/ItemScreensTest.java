package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.editor.EditorView;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.net.GameServer;
import dev.deritu.blockgine.net.InputCommand;
import dev.deritu.blockgine.net.NetGame;
import dev.deritu.blockgine.net.Secret;
import dev.deritu.blockgine.net.TcpListener;
import dev.deritu.blockgine.ui.UiPainter;
import dev.deritu.blockgine.ui.UiView;
import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.joml.Vector3f;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The slots at hand, the bag, the collection and the items in the editor, with clicks and keys. */
class ItemScreensTest {
    private static final int[][] SIZES = {{1280, 720}, {1024, 768}, {1920, 1080}, {2560, 1080}, {3840, 2160}};
    private static final int SWORD = Goods.of("diamond_sword").number, APPLE = Goods.of("apple").number, HELMET = Goods.of("iron_helmet").number, STONE = Goods.of("stone").number;

    @TempDir
    Path folder;
    private DepthsApp app;
    private float width = 1280, height = 720;
    /** One tick of the other side for each frame, or its queue would fill up. */
    private Runnable otherSide = () -> {};

    @BeforeEach
    void open() {
        app = new DepthsApp(DepthsAssets.open(), (name, volume, pitch, pan) -> {}, folder, "Ana", "en_us", () -> {});
        app.itemNames(id -> id.equals("minecraft:stone") ? "Pi\u00E9dra" : null);
    }

    @AfterEach
    void close() {
        app.close();
    }

    private record Drawn(String what, float x, float y, float width, float height) {}

    private static final class Pictures implements UiPainter {
        final List<Drawn> texts = new ArrayList<>(), images = new ArrayList<>();

        public void rect(float x, float y, float w, float h, float radius, int color) {}

        public void ellipse(float x, float y, float w, float h, int color) {}

        public void text(String text, float x, float y, float w, float h, float size, int color, boolean bold, int align, int valign) {
            texts.add(new Drawn(text, x, y, w, h));
        }

        public void lines(List<Line> lines, float x, float y, float w, float h) {}

        public void image(String image, float x, float y, float w, float h, int tint) {
            images.add(new Drawn(image, x, y, w, h));
        }

        boolean shows(String text) {
            return texts.stream().anyMatch(drawn -> drawn.what.equals(text));
        }
    }

    private Pictures draw() {
        otherSide.run();
        app.frame(0.034f, width, height);
        Pictures painter = new Pictures();
        app.drawInterface(painter);
        return painter;
    }

    private Board.Area area(String label) {
        draw();
        return app.items.hots().stream().filter(hot -> hot.label().equals(label)).findFirst().orElseThrow(() -> new AssertionError("Not on screen: " + label)).area();
    }

    private void point(String label) {
        Board.Area area = area(label);
        app.pointer(area.x() + area.width() / 2, area.y() + area.height() / 2);
    }

    private void click(String label, boolean shift, boolean twice) {
        Board.Area area = area(label);
        assertTrue(app.click(area.x() + area.width() / 2, area.y() + area.height() / 2, shift, twice));
    }

    private void click(String label) {
        click(label, false, false);
    }

    private static boolean overlap(float ax, float ay, float aw, float ah, float bx, float by, float bw, float bh) {
        return ax + aw > bx + 0.5f && bx + bw > ax + 0.5f && ay + ah > by + 0.5f && by + bh > ay + 0.5f;
    }

    private void fits(String what) {
        Pictures painter = draw();
        List<Drawn> all = new ArrayList<>(painter.texts);
        all.addAll(painter.images);
        for (Drawn one : all) assertTrue(one.x >= -0.5f && one.y >= -0.5f && one.x + one.width <= width + 0.5f && one.y + one.height <= height + 0.5f, what + " at " + width + ": " + one);
        List<Board.Hot> hots = app.items.hots();
        for (int i = 0; i < hots.size(); i++) {
            Board.Area a = hots.get(i).area();
            assertTrue(a.x() >= 0 && a.y() >= 0 && a.x() + a.width() <= width && a.y() + a.height() <= height, what + ": " + hots.get(i));
            for (int j = 0; j < i; j++) {
                Board.Area b = hots.get(j).area();
                assertFalse(overlap(a.x(), a.y(), a.width(), a.height(), b.x(), b.y(), b.width(), b.height()), what + ": " + hots.get(i) + " and " + hots.get(j));
            }
        }
    }

    /** The real game, with a bag that obeys as {@link Orders} says. It is what these screens need of the server. */
    private static final class Stand implements NetGame {
        final CrystalDepthsGame game;
        final int[] goods = new int[Orders.SLOTS], many = new int[Orders.SLOTS];
        final List<String> asked = new ArrayList<>();
        int held, moves, respawn, before;
        final List<GameEvent> news = new ArrayList<>();

        Stand(AssetDatabase assets) {
            game = new CrystalDepthsGame(DepthsAssets.level(assets), new Progress(), p -> {});
        }

        void put(int slot, int number, int count) {
            goods[slot] = number;
            many[slot] = count;
        }

        public String version() {
            return game.version();
        }

        public int maxPlayers() {
            return game.maxPlayers();
        }

        public void join(int player, String name) {
            game.join(player, name);
        }

        public void leave(int player) {
            game.leave(player);
        }

        public void input(int player, InputCommand command, float seconds) {
            game.input(player, command, seconds);
            if (command.moveX() != 0 || command.moveZ() != 0) moves++;
            int buttons = command.buttons(), from = Orders.from(buttons), to = Orders.to(buttons);
            if (Orders.held(buttons) >= 0) held = Orders.held(buttons);
            // As the real rules: what is asked twice in a row is heard once.
            boolean same = buttons >>> 9 == before >>> 9;
            before = buttons;
            if (Orders.what(buttons) == Orders.NOTHING || same) return;
            asked.add(new String[] {"", "move", "drop", "sell"}[Orders.what(buttons)] + " " + from + (Orders.what(buttons) == Orders.MOVE ? " " + to : ""));
            if (Orders.what(buttons) == Orders.MOVE) {
                int number = goods[from], count = many[from];
                put(from, goods[to], many[to]);
                put(to, number, count);
            } else if (Orders.what(buttons) == Orders.SELL || --many[from] == 0) put(from, 0, 0);
        }

        public void tick(float seconds) {
            game.tick(seconds);
        }

        public List<EntityState> entities() {
            return game.entities();
        }

        public Map<String, Float> stats(int player) {
            Map<String, Float> stats = new HashMap<>(game.stats(player));
            for (int slot = 0; slot < goods.length; slot++) {
                if (goods[slot] == 0) continue;
                stats.put("bag" + slot, (float) goods[slot]);
                stats.put("many" + slot, (float) many[slot]);
            }
            for (int slot = 0; slot < goods.length; slot++) if (goods[slot] == 0) stats.keySet().removeAll(List.of("bag" + slot, "many" + slot));
            stats.put("armor", goods[36] == HELMET ? 2f : 0);
            stats.put("held", (float) held);
            stats.put("respawn", (float) respawn);
            return stats;
        }

        public List<GameEvent> drainEvents() {
            List<GameEvent> events = new ArrayList<>(game.drainEvents());
            events.addAll(news);
            news.clear();
            return events;
        }
    }

    private interface Play {
        void with(Stand stand, Runnable news) throws Exception;
    }

    /** Joins a match with a stand-in for the server. {@code news} lets some ticks go by on both sides. */
    private void play(Play play) throws Exception {
        AssetDatabase assets = DepthsAssets.open();
        Stand stand = new Stand(assets);
        stand.put(0, SWORD, 1);
        stand.put(1, APPLE, 5);
        stand.put(9, HELMET, 1);
        stand.put(10, STONE, 64);
        GameServer server = new GameServer(stand, DepthsSession.TICK_RATE, assets, DepthsSession.manifest(assets));
        try (TcpListener listener = new TcpListener(InetAddress.getLoopbackAddress(), 0, Secret.random())) {
            app.address(listener.invitation().text());
            app.action("join");
            otherSide = () -> {
                for (var joined = listener.poll(); joined != null; joined = listener.poll()) server.accept(joined);
                server.tick();
            };
            Runnable news = () -> {
                for (int i = 0; i < 12; i++) {
                    draw();
                    try {
                        Thread.sleep(3);
                    } catch (InterruptedException e) {
                        throw new IllegalStateException(e);
                    }
                }
            };
            for (int i = 0; i < 200 && (app.view() == null || app.items.bag.goods(0) == null); i++) news.run();
            assertNotNull(app.items.bag.goods(0));
            play.with(stand, news);
        } finally {
            otherSide = () -> {};
            server.close("");
        }
    }

    @Test
    void theSlotsAtHandShowOverTheHud() throws Exception {
        play((stand, news) -> {
            for (int[] size : SIZES) {
                width = size[0];
                height = size[1];
                Pictures painter = draw();
                assertEquals(2, painter.images.stream().filter(image -> image.what.matches("item:\\d+")).count());
                assertTrue(painter.shows("5") && painter.shows("Diamond sword") && !painter.shows("Armor 0"));
                fits("HUD");
                UiView hud = new GameScreens(app.bindings(), new Language()).shipped(DepthsAssets.open(), GameScreens.Kind.HUD).view();
                hud.layout(width, height);
                UiView.Rect bar = hud.box("Hotbar");
                for (String other : List.of("Vitals", "Purse", "Objective", "Boss", "Hint", "Lives", "Message", "Skills", "Net", "Fallen title", "Fallen text")) {
                    UiView.Rect box = hud.box(other);
                    assertFalse(overlap(bar.x(), bar.y(), bar.width(), bar.height(), box.x(), box.y(), box.width(), box.height()), other + " at " + width);
                }
                for (String panel : List.of("Skills", "Hint", "Item name")) {
                    UiView.Rect a = hud.box(panel);
                    for (String other : List.of("Vitals", "Purse", "Message", "Lives", "Net", "Fallen title", "Fallen text")) {
                        // The controls go away while the hero is down.
                        if (panel.equals("Skills") && other.startsWith("Fallen")) continue;
                        UiView.Rect b = hud.box(other);
                        assertFalse(overlap(a.x(), a.y(), a.width(), a.height(), b.x(), b.y(), b.width(), b.height()), panel + " and " + other);
                    }
                }
            }
        });
    }

    @Test
    void theKeysAndTheWheelChooseWhatIsInTheHand() throws Exception {
        play((stand, news) -> {
            assertTrue(app.key("key.2", false));
            assertEquals(1, app.items.bag.held(), "at once");
            assertTrue(draw().shows("Apple"));
            news.run();
            assertEquals(1, stand.held);
            app.scroll(-1);
            app.scroll(-0.5f);
            app.scroll(-0.5f);
            news.run();
            assertEquals(3, stand.held);
            app.scroll(4);
            news.run();
            assertEquals(8, stand.held, "around the end");
            assertFalse(app.key("key.q", false), "it is the spin");
            // The server takes no orders of a fallen hero, so they wait.
            stand.respawn = 3;
            news.run();
            app.key("key.1", false);
            news.run();
            assertEquals(8, stand.held);
            stand.respawn = 0;
            news.run();
            assertEquals(0, stand.held);
            assertEquals(List.of(), stand.asked);
        });
    }

    @Test
    void theBagSendsTheRightOrders() throws Exception {
        play((stand, news) -> {
            assertTrue(app.key("key.i", false));
            assertTrue(app.items.isOpen());
            for (int[] size : SIZES) {
                width = size[0];
                height = size[1];
                for (String slot : List.of("slot 0", "slot 9", "slot 35", "slot 40")) {
                    point(slot);
                    fits("bag");
                }
            }
            point("slot 9");
            Pictures told = draw();
            assertTrue(told.shows("Iron helmet") && told.shows("minecraft:iron_helmet") && told.shows("Protects you while you wear it") && told.shows("Armor 2") && told.shows("Sells for " + Powers.price(Goods.at(HELMET)) + " coins"));

            // Taken and put.
            click("slot 1");
            point("Sell");
            assertTrue(draw().shows("Sell 5 for " + 5 * Powers.price(Goods.at(APPLE)) + "  [X]"));
            // Quick, but on another slot: not a double click.
            click("slot 20", false, true);
            news.run();
            assertEquals(List.of("move 1 20"), stand.asked);
            stand.asked.clear();
            click("slot 9");
            click("slot 9", false, true);
            click("slot 10", true, false);
            news.run();
            assertEquals(List.of("move 9 36", "move 10 0"), stand.asked, "worn, and to the hand");
            stand.asked.clear();
            assertTrue(draw().shows("Armor 2"));

            // Three equal orders in a row are three.
            point("slot 20");
            draw();
            for (int i = 0; i < 3; i++) app.key("key.q", false);
            app.key("key.q", true);
            click("slot 20");
            click("Drop");
            click("Sell");
            click("Sell");
            news.run();
            assertEquals(List.of("drop 20", "drop 20", "drop 20", "drop 20", "sell 20"), stand.asked);
            assertNull(app.items.bag.goods(20));

            // The match goes on, and the hero stands still.
            float time = app.stats().get("time");
            stand.moves = 0;
            app.input().press("key.d");
            news.run();
            assertTrue(app.stats().get("time") > time);
            assertEquals(0, stand.moves);
            assertTrue(app.back() && !app.items.isOpen() && !draw().shows("Paused"));
            app.input().press("key.d");
            news.run();
            assertTrue(stand.moves > 0);
            app.key("key.tab", false);
            app.key("key.i", false);
            assertFalse(app.items.isOpen());

            app.key("key.i", false);
            click("Collection");
            assertTrue(draw().shows("4 of 1685 found"), "what the match began with, also after it is sold");
            app.back();
            assertTrue(draw().shows("Bag"));
            click("Close");
            assertFalse(app.items.isOpen());
        });
    }

    @Test
    void theCollectionShowsAndFindsEverything() throws Exception {
        Progress progress = new Progress();
        BitSet had = new BitSet();
        had.set(SWORD);
        had.set(STONE);
        progress.found = Progress.text(had);
        Files.createDirectories(folder.resolve("saves"));
        Files.writeString(folder.resolve("saves/progress.json"), new com.google.gson.Gson().toJson(progress));
        app.close();
        open();
        draw();
        UiView.Rect button = app.menu().box("Collection");
        assertTrue(app.click(button.x() + 5, button.y() + 5));
        assertTrue(app.choosing() && app.addressBox() == null);
        for (int[] size : SIZES) {
            width = size[0];
            height = size[1];
            for (String item : List.of("item 1", "item 45")) {
                point(item);
                fits("collection");
            }
        }
        assertEquals(Goods.all(), app.items.shown());
        assertTrue(draw().shows("2 of 1685 found"));
        point("item " + STONE);
        assertTrue(draw().shows("Pi\u00E9dra"));
        point("item 2");
        assertTrue(draw().shows("Granite") && draw().shows("Not found yet"));
        // All the way down, and no further.
        click("Scroller");
        app.pointer(0, height);
        area("item 1685");
        app.released();
        app.pointer(0, 0);
        app.scroll(-50);
        area("item 1685");
        app.scroll(500);
        area("item 1");

        for (char c : "piedra".toCharArray()) assertTrue(app.typed("" + c));
        assertEquals(List.of(Goods.at(STONE)), app.items.shown(), "by the name of the player, without its accent");
        for (int i = 0; i < 6; i++) app.key("key.backspace", i > 0);
        app.typed("Diamond_SW");
        assertEquals(List.of(Goods.at(SWORD)), app.items.shown());
        click("EAT");
        assertTrue(app.items.shown().isEmpty() && draw().shows("No item is called like that"));
        for (int i = 0; i < 12; i++) app.key("key.backspace", false);
        assertFalse(app.items.shown().isEmpty());
        assertTrue(app.items.shown().stream().allMatch(goods -> goods.use == Goods.Use.EAT));
        click("All");
        assertEquals(1685, app.items.shown().size());
        assertTrue(app.back() && !app.items.isOpen() && !app.back());
        assertTrue(draw().shows("New game"));
    }

    /** The match of another player, that only says what is new. */
    @Test
    void whatAGuestFindsStaysOnTheirComputer() throws Exception {
        int trident = Goods.of("trident").number;
        play((stand, news) -> {
            news.run();
            int me = app.view() == null ? 0 : stand.entities().stream().filter(entity -> Look.of(entity.type()) != null).findFirst().orElseThrow().id();
            // The number may come before the event.
            stand.put(3, trident, 1);
            news.run();
            stand.news.add(new GameEvent("found", me, 0, 0, 0, trident));
            stand.news.add(new GameEvent("found", me + 1000, 0, 0, 0, trident + 1));
            stand.news.add(new GameEvent("found", me, 0, 0, 0, SWORD));
            stand.news.add(new GameEvent("found", me, 0, 0, 0, 1e9f));
            news.run();
            for (int[] size : SIZES) {
                width = size[0];
                height = size[1];
                Pictures painter = draw();
                Drawn text = painter.texts.stream().filter(drawn -> drawn.what.equals("New item  5 / 1685")).findFirst().orElseThrow();
                assertTrue(painter.shows("Trident"));
                fits("news");
                UiView hud = new GameScreens(app.bindings(), new Language()).shipped(DepthsAssets.open(), GameScreens.Kind.HUD).view();
                hud.layout(width, height);
                // On a small screen it covers the end of the bar of a boss for a moment, as in Minecraft.
                for (String other : List.of("Vitals", "Purse", "Objective", "Hint", "Lives", "Message", "Skills", "Net", "Fallen title", "Fallen text", "Hotbar")) {
                    UiView.Rect box = hud.box(other);
                    assertFalse(overlap(text.x - text.height, text.y, text.width + text.height, text.height, box.x(), box.y(), box.width(), box.height()), other + " at " + width);
                }
            }
            for (int i = 0; i < 100; i++) draw();
            assertTrue(draw().texts.stream().noneMatch(drawn -> drawn.what.startsWith("New item")));
        });
        app.close();
        open();
        app.action("collection");
        assertTrue(draw().shows("5 of 1685 found"));
    }

    @Test
    void aNewGameKeepsTheCollection() throws Exception {
        Progress progress = new Progress();
        BitSet had = new BitSet();
        had.set(STONE);
        progress.found = Progress.text(had);
        progress.coins = 70;
        Files.createDirectories(folder.resolve("saves"));
        Files.writeString(folder.resolve("saves/progress.json"), new com.google.gson.Gson().toJson(progress));
        app.close();
        open();
        app.action("new");
        for (int i = 0; i < 400 && (!app.items.bag.known() || app.stats().containsKey("choose")); i++) {
            draw();
            app.action("hero take");
            Thread.sleep(5);
        }
        assertEquals(0, app.stats().get("coins"));
        // The one of before, and the sword and the bread of a new hero.
        assertEquals(3, app.stats().get("found"));
        app.action("collection");
        assertTrue(draw().shows("3 of 1685 found"));
        app.back();
        app.key("key.i", false);

        // The bag with the real rules: three equal orders, and then a sale.
        Goods sword = app.items.bag.goods(0);
        assertEquals(3, app.items.bag.many(1));
        point("slot 1");
        draw();
        for (int i = 0; i < 3; i++) app.key("key.q", false);
        for (int i = 0; i < 400 && app.items.bag.goods(1) != null; i++) {
            draw();
            Thread.sleep(5);
        }
        assertNull(app.items.bag.goods(1));
        point("slot 0");
        draw();
        app.key("key.x", false);
        for (int i = 0; i < 400 && app.items.bag.goods(0) != null; i++) {
            draw();
            Thread.sleep(5);
        }
        assertNull(app.items.bag.goods(0));
        assertEquals(Powers.price(sword), app.stats().get("coins"));
    }

    @Test
    void anOlderHudKeepsItsPlace() {
        ClientBag bag = new ClientBag(() -> Map.of("bag0", (float) SWORD));
        Hotbar hotbar = new Hotbar(bag, new ItemTexts(new Language()));
        hotbar.update(0.1f);
        for (UiView.Rect none : new UiView.Rect[] {null, new UiView.Rect(5, 5, 0, 0)}) {
            Pictures painter = new Pictures();
            hotbar.draw(painter, none, null, 1920, 1080);
            assertEquals(none == null ? 1 : 0, painter.images.size());
            // The panels of that design began here.
            for (Drawn text : painter.texts) assertTrue(text.y + text.height < 850);
        }
    }

    @Test
    void aServerMaySayAnything() {
        ClientBag bag = new ClientBag(() -> Map.of("bag0", 1e9f, "bag1", Float.NaN, "bag2", (float) STONE, "many2", -4f, "held", 77f));
        assertNull(bag.goods(0));
        assertNull(bag.goods(1));
        assertEquals(1, bag.many(2));
        assertEquals(8, bag.held());
        bag.drop(0);
        assertEquals(0, bag.next());
    }

    @Test
    void theEditorPlacesAnItemFoundByItsName() {
        app.action("editor");
        EditorView view = app.editor();
        draw();
        press(view, "Search");
        view.typed("minecraft item");
        draw();
        press(view, "+ Minecraft item");
        Vector3f at = view.camera().project(new Vector3f(10, 0, 8), width, height);
        view.pointer(at.x, at.y);
        view.press(0, false);
        view.release(0);
        Pickup item = view.editor().selected().get(Pickup.class);
        view.pointer(width - 10, height / 2);
        for (int i = 0; i < 40 && !on(view, "Item"); i++) {
            view.scroll(-1);
            draw();
        }
        press(view, "Item");
        assertTrue(draw().images.stream().anyMatch(image -> image.what.equals("item:" + SWORD)));
        for (int i = 0; i < 40; i++) view.key("key.backspace", false, false);
        view.typed("golden app");
        Pictures list = draw();
        assertTrue(list.shows("Golden apple") && list.shows("minecraft:enchanted_golden_apple"));
        press(view, "minecraft:golden_apple");
        assertEquals("minecraft:golden_apple", item.item);
        assertTrue(draw().shows("Golden apple"));
        view.editor().undo();
        assertEquals("minecraft:diamond_sword", view.editor().selected().get(Pickup.class).item, "one step back");

        // Enter takes the first one of the list.
        draw();
        press(view, "Item");
        for (int i = 0; i < 40; i++) view.key("key.backspace", false, false);
        view.typed("pi\u00C9dra");
        view.key("key.enter", false, false);
        item = view.editor().selected().get(Pickup.class);
        assertEquals("minecraft:stone", item.item);
        item.count = 500;
        assertEquals(64, item.checked(Items.USUAL).count);
        assertEquals("minecraft:stone", item.checked(Items.USUAL).item);
        item.item = "no such thing";
        assertEquals("", item.checked(Items.USUAL).item);
    }

    private static boolean on(EditorView view, String label) {
        try {
            view.find(label);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static void press(EditorView view, String label) {
        Vector3f at = view.find(label);
        view.pointer(at.x, at.y);
        view.press(0, false);
        view.release(0);
    }
}
