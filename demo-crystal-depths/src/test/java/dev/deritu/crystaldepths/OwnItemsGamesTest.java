package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.editor.EditorView;
import dev.deritu.blockgine.editor.SceneEditor;
import dev.deritu.blockgine.net.AssetCache;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.PlayerKey;
import dev.deritu.blockgine.net.TcpConnection;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.ui.UiPainter;
import java.io.IOException;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.joml.Vector3f;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The items of a game from the editor to the match, to another computer and back. */
class OwnItemsGamesTest {
    private static final float W = 1280, H = 720;

    private static final class Texts implements UiPainter {
        final Map<String, float[]> at = new HashMap<>();

        public void rect(float x, float y, float w, float h, float radius, int color) {}

        public void ellipse(float x, float y, float w, float h, int color) {}

        public void text(String text, float x, float y, float w, float h, float size, int color, boolean bold, int align, int valign) {
            at.putIfAbsent(text, new float[] {x + w / 2, y + h / 2});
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
    private EditorView view;

    @BeforeEach
    void open() {
        app = new DepthsApp(DepthsAssets.open(), (name, volume, pitch, pan) -> {}, folder, "Ana", "en_us", () -> {});
        app.action("editor");
        view = app.editor();
        frame();
    }

    private Texts frame() {
        app.frame(0.05f, W, H);
        if (app.scene() != null) {
            app.scene().still();
            app.scene().draw();
        }
        Texts texts = new Texts();
        app.drawInterface(texts);
        return texts;
    }

    private boolean shows(String text) {
        return frame().at.keySet().stream().anyMatch(shown -> shown.startsWith(text));
    }

    private void press(String label) {
        frame();
        Vector3f at = view.find(label);
        click(at.x, at.y, false);
    }

    private void click(float x, float y, boolean shift) {
        view.pointer(x, y);
        view.press(0, shift);
        view.release(0);
    }

    private void write(String text) {
        for (int i = 0; i < 40; i++) view.key("key.backspace", false, false);
        view.typed(text);
        view.key("key.enter", false, false);
    }

    private void save() {
        view.key("key.s", true, false);
        frame();
    }

    private SceneEditor editor() {
        return view.editor();
    }

    private Entity put(String piece, float x, float z) {
        frame();
        press("Search");
        write(piece);
        press("+ " + piece);
        for (int i = 0; i < 100 && !view.ready(); i++) frame();
        Vector3f at = view.camera().project(new Vector3f(x, 0, z), W, H);
        click(at.x, at.y, false);
        Entity entity = editor().selected();
        assertEquals(piece, entity.name);
        press("Search");
        write("");
        return entity;
    }

    /** One field of what is selected, as somebody writes it. */
    private void set(String field, String value) {
        press(field);
        write(value);
        frame();
    }

    private void items() {
        editor().select(null);
        press("Items of the game");
        frame();
    }

    /** Pictures of the palette come from another thread. */
    private void settle() {
        for (int i = 0; i < 50; i++) frame();
    }

    private Path file() {
        return folder.resolve("project/items/items.json");
    }

    private List<GameItem> saved() throws IOException {
        return DepthsAssets.readItems(Level.serializer(), Files.readString(file()));
    }

    /** A hammer, made as anybody would do it. */
    private void hammer() {
        items();
        Entity made = put("hammer", 0, 0);
        assertEquals("hammer", made.get(GameItem.class).name);
        set("Name", "Moon Hammer");
        set("Damage", "700");
        set("Speed", "2");
        set("Effect", "freez");
        assertEquals("freezing", made.get(GameItem.class).effect, "what was written finds it");
        save();
        assertTrue(shows("Saved"));
        press("Back");
        settle();
    }

    @Test
    void aWeaponIsMadePlacedAndUsedInEveryLevel() throws IOException {
        save();
        byte[] before = game().read(DepthsAssets.id("scenes/dungeon.scene.json"));
        hammer();
        assertEquals(List.of("Moon Hammer", GameItem.MELEE, "freezing"), List.of(saved().getFirst().name, saved().getFirst().kind, saved().getFirst().effect));
        assertTrue(new String(game().read(DepthsAssets.id("scenes/dungeon.scene.json")), StandardCharsets.UTF_8).contains("Moon Hammer"), "the match finds it in the level");
        assertTrue(before.length > 0);
        assertFalse(editor().unsaved(), "the level did not change");

        Entity lying = put("Moon Hammer", 3, 6);
        assertEquals("Moon Hammer", lying.get(Pickup.class).item);
        assertNotNull(view.find("Item"));
        save();
        press("Play");
        assertNotNull(app.session());
        assertEquals(1, app.session().level().all(GameItem.class).size());
        assertEquals("own:moon_hammer", Items.of(app.session().level()).find("moon hammer").id);
        app.action("leave");
        press("Levels");
        press("Copy level");
        assertTrue(shows("Now editing level 2"));
        press("Levels");
        items();
        assertEquals(1, editor().scene().all(GameItem.class).size(), "it is once for the game");
        editor().select(editor().scene().entities().iterator().next());
        set("Damage", "55");
        save();
        press("Back");
        for (String level : List.of("dungeon", "level 2")) {
            AssetDatabase files = DepthsAssets.open(folder.resolve("project"), () -> level, new dev.deritu.blockgine.plugin.Extensions());
            assertEquals(55, DepthsAssets.level(files).all(GameItem.class).getFirst().damage, level);
        }
    }

    @Test
    void theWindowOfTheItemsOnlyHasWhatIsForThem() {
        hammer();
        items();
        for (String gone : List.of("Play", "Build", "Levels", "Original level", "Group", "+ minion")) assertThrows(IllegalArgumentException.class, () -> view.find(gone), gone);
        assertNotNull(view.find("Check"));
        editor().select(editor().scene().entities().iterator().next());
        frame();
        for (String gone : List.of("Save as piece", "Make blueprint", "x", "+ model", "Position X", "Projectile", "Health", "Armor", "Signal")) assertThrows(IllegalArgumentException.class, () -> view.find(gone), gone);
        assertNotNull(view.find("Reach"));
        set("Kind", "ranged");
        assertNotNull(view.find("Projectile"));
        assertThrows(IllegalArgumentException.class, () -> view.find("Reach"));
        // The keys of what is not here do nothing.
        for (String key : List.of("key.b", "key.g")) view.key(key, false, false);
        frame();
        assertThrows(IllegalArgumentException.class, () -> view.find("Brush"));
        view.key("key.c", true, false);
        press("Back");
        assertTrue(shows("There are unsaved changes"));
        press("Back");
        view.key("key.v", true, false);
        assertTrue(shows("What was copied does not belong here"));
        editor().select(editor().scene().entities().iterator().next());
        frame();
        assertThrows(IllegalArgumentException.class, () -> view.find("+ game item"), "they are not things of a level");
    }

    @Test
    void theCheckFindsWhatIsWrongInItems() {
        items();
        put("sword", 0, 0);
        set("Name", "Bow");
        set("Damage", "5000");
        put("gun", 3, 0);
        set("Name", " bow!");
        set("Ammo", "");
        editor().change(() -> editor().selected().get(GameItem.class).ammo = "bullets");
        put("key item", -3, 0);
        set("Near", "nobody");
        editor().change(() -> editor().selected().get(GameItem.class).rarity = "best");
        save();
        press("Check");
        settle();
        String said = frame().at.keySet().toString().replaceAll("\\s+", " ");
        for (String wrong : List.of("This does not work", "Another item is called", "Minecraft has an item called bow", "Damage goes from 0 to 1000", "There is no item called bullets", "No level has an object", "Rarity cannot be best")) {
            assertTrue(said.contains(wrong), wrong + " in " + said);
        }
        press("Back");
        editor().change(() -> {
            Entity chest = editor().scene().all(Spawner.class).stream().filter(spawner -> spawner.kind.equals("chest")).findFirst().orElseThrow().entity();
            chest.get(Spawner.class).gives = "bow, sord 3";
        });
        press("Check");
        settle();
        said = frame().at.keySet().toString().replaceAll("\\s+", " ");
        assertTrue(said.contains("There are no items like this: sord 3"), said);
        assertFalse(said.contains("like this: bow"), said);
    }

    @Test
    void deletingTheLastOneLeavesTheGameAsBefore() throws IOException {
        save();
        byte[] before = game().read(DepthsAssets.id("scenes/dungeon.scene.json"));
        assertArrayEquals(Files.readAllBytes(folder.resolve("project/scenes/dungeon.scene.json")), before);
        hammer();
        items();
        editor().select(editor().scene().entities().iterator().next());
        view.key("key.delete", false, false);
        save();
        assertFalse(Files.exists(file()));
        assertArrayEquals(before, game().read(DepthsAssets.id("scenes/dungeon.scene.json")));
    }

    @Test
    void aDamagedFileIsSaidAndNothingIsLost() throws IOException {
        Files.createDirectories(file().getParent());
        Files.writeString(file(), "{ no");
        settle();
        items();
        assertTrue(shows("Cannot open it"));
        press("Check");
        settle();
        assertTrue(shows("The items of the game cannot be read") || shows("The items of the"), frame().at.keySet().toString());
        press("Play");
        settle();
        assertNull(app.session());
        assertEquals("{ no", Files.readString(file()));
    }

    private AssetDatabase game() {
        return DepthsAssets.open(folder.resolve("project"));
    }

    /** Whoever joins has nothing of the game, and gets its items with the level and their models. */
    @Test
    void aGuestGetsTheItemsAndTheirModels() throws Exception {
        Files.createDirectories(folder.resolve("project/models"));
        Files.writeString(folder.resolve("project/models/spike.obj"), "v 0 0 0\nv 1 0 0\nv 0 2 0\nv 0 0 1\nf 1 2 3\nf 1 3 4\nf 1 4 2\nf 2 4 3\n");
        items();
        put("sword", 0, 0);
        set("Name", "Spike");
        editor().change(() -> {
            GameItem spike = editor().selected().get(GameItem.class);
            spike.model = "project:models/spike.obj";
            spike.size = 1.5f;
        });
        put("gun", 3, 0);
        set("Name", "Broken");
        editor().change(() -> editor().selected().get(GameItem.class).projectile = "project:models/gone.obj");
        save();
        press("Back");
        put("Spike", 3, 6);
        save();
        try (DepthsSession host = DepthsSession.host(game(), "Ana", new Progress(), p -> {}, InetAddress.getLoopbackAddress(), 0);
                DepthsSession guest = DepthsSession.join(DepthsAssets.open(), TcpConnection.connect(host.invitation(), PlayerKey.random(), 2000), "Leo", "", new AssetCache(folder.resolve("guest")))) {
            long limit = System.currentTimeMillis() + 5000;
            while (guest.client().phase() != GameClient.Phase.PLAYING && System.currentTimeMillis() < limit) {
                host.update(0.034f, () -> {});
                guest.update(0.034f, () -> {});
                Thread.sleep(2);
            }
            assertEquals(GameClient.Phase.PLAYING, guest.client().phase());
            Items items = Items.of(guest.level());
            assertEquals(List.of("Spike", "Broken"), items.own().stream().map(goods -> goods.own.name).toList());
            OwnLooks looks = new OwnLooks(items, guest.assets(), new Things());
            Things.Item spike = looks.item(items.find("spike").number, false);
            assertNotNull(spike, "its model is here");
            assertEquals(4, spike.mesh().vertexCount, "and it is that one");
            assertNotEquals(4, looks.item(items.find("broken").number, false).mesh().vertexCount, "the look of Minecraft in the place of what is not there");
        }
    }

    @Test
    void theyTravelInASharedGame() throws IOException {
        app.action("leave");
        app.action("games");
        app.action("game create");
        app.gameName("Forge");
        app.action("game name save");
        app.action("editor");
        view = app.editor();
        save();
        press("Exit");
        app.action("game share");
        Path file = folder.resolve("shared/Forge.mygame");
        assertTrue(manifest(file).contains("\"format\": 1"), "without items it is as always");
        app.action("editor");
        view = app.editor();
        items();
        put("bomb", 0, 0);
        save();
        press("Back");
        press("Exit");
        app.action("game share");
        assertTrue(manifest(file).contains("\"format\": 4"));
        app.drop(List.of(file));
        assertTrue(shows("Installed Forge 2"));
        assertEquals("bomb", DepthsAssets.level(DepthsAssets.open(folder.resolve("games/forge-2"))).all(GameItem.class).getFirst().name);

        String level = Level.serializer().write(Level.blank(1));
        for (String bad : List.of("{ no", "{\"format\":1,\"entities\":[{\"id\":1,\"name\":\"x\",\"position\":[0,0,0],\"rotation\":[0,0,0,1],\"scale\":[1,1,1],\"components\":[{\"type\":\"game item\",\"data\":{\"damage\":1e30}}]}]}")) {
            Path stranger = folder.resolve("bad.mygame");
            try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(stranger))) {
                for (String[] entry : new String[][] {{"game.json", "{\"format\":4,\"name\":\"Bad\"}"}, {"scenes/dungeon.scene.json", level}, {"items/items.json", bad}}) {
                    zip.putNextEntry(new ZipEntry(entry[0]));
                    zip.write(entry[1].getBytes(StandardCharsets.UTF_8));
                }
            }
            app.drop(List.of(stranger));
            assertTrue(shows("The items of the game cannot be read"), bad);
            assertFalse(Files.exists(folder.resolve("games/bad")));
        }
    }

    private static String manifest(Path file) throws IOException {
        try (var zip = new java.util.zip.ZipFile(file.toFile())) {
            return new String(zip.getInputStream(zip.getEntry("game.json")).readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** The bag, its texts and the collection of a match, with the keys of the player. */
    @Test
    void theBagAndTheCollectionShowThem() {
        items();
        put("sword", 0, 0);
        set("Name", "Moon Blade");
        set("Text", "It shines at night");
        set("Damage", "33");
        set("Effect", "poison");
        put("key item", -3, 0);
        set("Name", "Lost key");
        save();
        press("Back");
        settle();
        Entity lying = put("Moon Blade", 3, 6);
        editor().change(() -> lying.transform.position.set(2.5f, 0.6f, 6));
        press("Play");
        for (int i = 0; i < 40; i++) frame();
        Goods blade = app.items.bag.items.find("moon blade");
        assertTrue(app.items.deeds.records.items().isEmpty(), "the statistics are of the items of Minecraft");
        app.key("key.i", false);
        assertTrue(java.util.stream.IntStream.range(0, Orders.BAG).anyMatch(i -> app.items.bag.goods(i) == blade), app.session().client().entities() + " " + app.session().client().stats());
        int slot = java.util.stream.IntStream.range(0, Orders.BAG).filter(i -> app.items.bag.goods(i) == blade).findFirst().orElseThrow();
        point("slot " + slot);
        for (String text : List.of("Moon Blade", "It shines at night", "own:moon_blade")) assertTrue(frame().at.containsKey(text), text + " in " + frame().at.keySet());
        assertTrue(shows("Damage 33"));
        assertTrue(shows("On hit: "));
        click2("Collection");
        click2("KEY");
        assertTrue(shows("1 of 2 found"), frame().at.keySet().toString());
        assertEquals(List.of("Moon Blade", "Lost key"), app.items.shown().stream().map(goods -> goods.own.name).toList());
        point("item " + blade.number);
        assertTrue(shows("Got 1 times"));
        app.items.search("lost");
        assertEquals(1, app.items.shown().size());
        app.items.search("");
        click2("WEAPON");
        assertTrue(app.items.shown().stream().allMatch(goods -> goods.own == null), "the rest is as always");
    }

    private Board.Area area(String label) {
        frame();
        return app.items.hots().stream().filter(hot -> hot.label().equals(label)).findFirst().orElseThrow(() -> new AssertionError("Not on screen: " + label)).area();
    }

    private void point(String label) {
        Board.Area area = area(label);
        app.pointer(area.x() + area.width() / 2, area.y() + area.height() / 2);
    }

    private void click2(String label) {
        Board.Area area = area(label);
        assertTrue(app.click(area.x() + area.width() / 2, area.y() + area.height() / 2, false, false));
    }

    /** What each computer remembers of the items of the games. */
    @Test
    void whatAPlayerGotIsRemembered() {
        dev.deritu.blockgine.core.SaveStore saves = new dev.deritu.blockgine.core.SaveStore(folder.resolve("saves"), Runnable::run);
        GameItem made = new GameItem();
        made.name = "Moon Blade";
        Items items = Items.of(List.of(made));
        Goods blade = items.own().getFirst();
        OwnItems own = new OwnItems(saves);
        own.begin("game:a", items, true);
        assertTrue(own.add(blade));
        assertFalse(own.add(blade));
        own.begin("game:b", items, true);
        assertEquals(0, own.got(blade), "each game has its own");
        own.begin("game:a", items, false);
        own.add(blade);
        own = new OwnItems(saves);
        own.begin("game:a", items, true);
        assertEquals(2, own.got(blade), "what is tried in the editor does not count");
        assertEquals(1, own.count());
        own.begin("game:a", Items.USUAL, true);
        assertEquals(0, own.count());
        saves.save("own-items", Map.of("games", Map.of("game:a", Map.of("got", Map.of("moon_blade", -5, "NO!", 3)), "x".repeat(500), Map.of("got", Map.of("a", 1)))));
        own = new OwnItems(saves);
        own.begin("game:a", items, true);
        assertEquals(0, own.got(blade));
    }
}
