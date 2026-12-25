package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.editor.EditorView;
import dev.deritu.blockgine.editor.SceneEditor;
import dev.deritu.blockgine.input.Pad;
import dev.deritu.blockgine.net.AssetCache;
import dev.deritu.blockgine.net.EntityState;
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

/** The abilities of a game from the editor to the match, to another computer and back. */
class OwnAbilitiesGamesTest {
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
        // What it opened may have to come up.
        frame();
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
        try {
            press("No, thanks");
        } catch (IllegalArgumentException e) {
            // The first steps are offered once.
        }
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
        frame();
        for (int i = 0; i < 30; i++) {
            try {
                view.find(field);
                break;
            } catch (IllegalArgumentException e) {
                // Further down.
                view.pointer(W - 60, H / 2);
                view.scroll(-1);
                frame();
            }
        }
        press(field);
        write(value);
        frame();
    }

    private void abilities() {
        editor().select(null);
        press("Abilities of the game");
        frame();
    }

    private void settle() {
        for (int i = 0; i < 50; i++) frame();
    }

    private Path file() {
        return folder.resolve("project/abilities/abilities.json");
    }

    private List<GameAbility> saved() throws IOException {
        return DepthsAssets.readAbilities(Level.serializer(), Files.readString(file()));
    }

    private AssetDatabase game() {
        return DepthsAssets.open(folder.resolve("project"));
    }

    private String said() {
        return frame().at.keySet().toString().replaceAll("\\s+", " ");
    }

    private GameAbility chosen() {
        return editor().selected().get(GameAbility.class);
    }

    private void fails(String field) {
        assertThrows(IllegalArgumentException.class, () -> view.find(field), field);
    }

    /** Made, copied, changed and deleted as anybody would do it. */
    @Test
    void oneIsMadeFromPiecesAndUndone() throws IOException {
        abilities();
        put("Fireball", 0, 0);
        assertEquals("Fireball 2", chosen().name, "the name of one of always is taken");
        set("Name", "Hail");
        assertNotNull(view.find("Throws item"));
        fails("Stays");
        set("Shape", "Point");
        assertEquals("Pointer", chosen().shape);
        fails("Throws item");
        set("Stays", "4");
        set("Cost", "12");
        press("Effect 1");
        set("Amount", "9");
        fails("Calls");
        press("Effect 1");
        press("+ Effect");
        set("Kind", "Call");
        set("Calls", "wol");
        assertEquals("wolf", chosen().does.getLast().calls);
        assertEquals(3, chosen().does.size());
        view.key("key.d", true, false);
        frame();
        assertEquals(2, editor().scene().all(GameAbility.class).size());
        set("Name", "Hail 2");
        view.key("key.delete", false, false);
        save();
        assertTrue(shows("Saved"));
        GameAbility kept = saved().getFirst();
        assertEquals(List.of(1, "Hail", "Pointer", 4f, 12f, 9f, "wolf"), List.of(saved().size(), kept.name, kept.shape, kept.stays, kept.cost, kept.does.getFirst().amount, kept.does.getLast().calls));
        for (int i = 0; i < 40 && !editor().scene().all(GameAbility.class).isEmpty(); i++) view.key("key.z", true, false);
        assertEquals(0, editor().scene().all(GameAbility.class).size(), "all of it, one step at a time");
        save();
        assertFalse(Files.exists(file()), "a game without any is as one that never had them");
    }

    /** A level is the same byte by byte until one is made, and a hero of it names it. */
    @Test
    void aHeroHasItInTheMatch() throws IOException {
        save();
        byte[] before = game().read(DepthsAssets.id("scenes/dungeon.scene.json"));
        abilities();
        put("Leap", 0, 0);
        set("Name", "Bound");
        set("Text", "Up and away");
        save();
        press("Back");
        settle();
        Entity hero = put("Mage", 3, 6);
        set("First", "Bou");
        assertEquals("Bound", hero.get(HeroKind.class).first);
        save();
        press("Check");
        settle();
        assertFalse(said().contains("There is no ability"), said());
        press("Play");
        assertNotNull(app.session());
        settle();
        GameAbility met = OwnAbilities.of(app.session().level()).own().getFirst();
        assertEquals("Bound", met.name);
        assertEquals(met.number, app.session().client().stats().get("ability1").intValue());
        float mana = app.session().client().stats().get("mana");
        app.input().press("key.q");
        for (int i = 0; i < 10; i++) frame();
        app.input().release("key.q");
        assertEquals(mana - met.cost, app.session().client().stats().get("mana"), 6);
        app.action("leave");
        frame();
        press("Object");
        // Renamed or gone, the hero has nothing there, and the check names what is missing.
        abilities();
        editor().select(editor().scene().entities().iterator().next());
        view.key("key.delete", false, false);
        save();
        press("Back");
        settle();
        press("Check");
        settle();
        assertTrue(said().contains("There is no ability called Bound"), said());
        press("Play");
        settle();
        assertFalse(app.session().client().stats().containsKey("ability1"));
        app.action("leave");
        editor().select(editor().scene().entity(hero.id()));
        view.key("key.delete", false, false);
        save();
        assertArrayEquals(before, game().read(DepthsAssets.id("scenes/dungeon.scene.json")));
    }

    /** The middle of the window shows what the ability does, and nothing there is to be clicked or moved. */
    @Test
    void theMiddleShowsWhatItDoes() {
        settle();
        var before = app.scene().still();
        float yaw = app.scene().camera().yaw;
        abilities();
        press("+ Frost ray");
        assertEquals("Frost ray", chosen().name, "where it goes has no meaning, so nobody is asked");
        settle();
        assertFalse(app.scene().still().isEmpty(), "no floor");
        assertNotSame(before, app.scene().still());
        assertFalse(app.scene().draw().batches().isEmpty(), "nobody on it");
        Vector3f at = new Vector3f(chosen().entity().transform.position);
        view.pointer(W / 2, H / 2);
        view.press(0, false);
        view.pointer(W / 2 + 90, H / 2 + 60);
        view.release(0);
        assertEquals("Frost ray", chosen().name);
        assertEquals(at, chosen().entity().transform.position);
        save();
        press("Back");
        settle();
        assertEquals(yaw, app.scene().camera().yaw);
    }

    /** Try starts a place of its own, and what comes back is the window where it was made. */
    @Test
    void oneIsTriedWithEnemies() throws IOException {
        abilities();
        press("Try");
        assertNull(app.session(), "there is none yet");
        put("Healing circle", 0, 0);
        put("Fireball", 4, 0);
        set("Name", "Hail");
        press("Try");
        assertNotNull(app.session(), said());
        settle();
        assertEquals("Hail", saved().getLast().name, "saved before");
        HeroKind hero = HeroKind.of(app.session().level(), false).getFirst();
        assertEquals(List.of("Hail", "Hail"), List.of(hero.name, hero.first));
        assertTrue(shows("Trying: Hail"), said());
        assertEquals(1, frame().at.keySet().stream().filter(text -> text.contains("Hail")).count(), "only in the corner, and no level that nobody made");
        for (int i = 0; i < 100; i++) frame();
        assertTrue(app.session().client().entities().values().stream().anyMatch(e -> e.type().startsWith(Foe.TYPE)));
        for (int i = 0; i < 20; i++) {
            app.input().press("key.q");
            frame();
            app.input().release("key.q");
            frame();
        }
        assertTrue(app.session().client().stats().containsKey("rest1"));
        app.action("leave");
        frame();
        assertEquals("Hail", chosen().name);
        press("Back");
        // The level is still the one of the project.
        press("Play");
        settle();
        assertNull(app.session().level().all(HeroKind.class).stream().filter(kind -> kind.name.equals("Hail")).findFirst().orElse(null));
        assertEquals(DepthsAssets.level(game()).all(Goal.class).size(), app.session().level().all(Goal.class).size());
    }

    /** A game may have no fighting, no abilities or few lives. The place to try one is for trying it. */
    @Test
    void oneIsTriedWhateverTheRulesOfTheGameTakeAway() throws IOException {
        GameRules rules = new GameRules();
        rules.abilities = rules.fighting = false;
        rules.lives = 1;
        Files.createDirectories(folder.resolve("project"));
        Files.writeString(folder.resolve("project/rules.json"), DepthsAssets.write(rules));
        abilities();
        put("Fireball", 0, 0);
        press("Try");
        settle();
        var level = app.session().level();
        assertEquals(chosenName(), HeroKind.of(level, false).getFirst().first);
        assertFalse(Goal.of(level).noFighting);
        assertEquals(0, Goal.of(level).lives());
        app.action("leave");
        frame();
        press("Back");
        press("Play");
        settle();
        assertTrue(Goal.of(app.session().level()).noFighting, "the level still has them");
    }

    private String chosenName() {
        return app.session().level().all(GameAbility.class).getLast().name;
    }

    /** With a gamepad the right stick says where, and the circle comes there. After a defeat it goes on in the same place. */
    @Test
    void aGamepadUsesItWhereItPoints() {
        abilities();
        put("Healing circle", 0, 0);
        set("Name", "Rain");
        press("Try");
        settle();
        Pad.State now = new Pad.State();
        app.pad(state -> {
            System.arraycopy(now.down, 0, state.down, 0, now.down.length);
            state.rightX = now.rightX;
            state.rightY = now.rightY;
            state.leftTrigger = now.leftTrigger;
            return true;
        });
        now.rightX = 1;
        for (int i = 0; i < 20; i++) frame();
        now.leftTrigger = 1;
        EntityState zone = null, me = null;
        for (int i = 0; i < 20 && zone == null; i++) {
            frame();
            var all = app.session().client().entities();
            zone = all.values().stream().filter(e -> e.type().startsWith(Look.ZONE)).findFirst().orElse(null);
            me = all.get(app.session().client().player());
        }
        assertNotNull(zone, "nothing on the floor");
        float far = (float) Math.hypot(zone.x() - me.x(), zone.z() - me.z());
        GameAbility rain = OwnAbilities.of(app.session().level()).own().getFirst();
        assertTrue(far > 1.5f && far <= rain.range + 0.5f, "at " + far);
        // To the right of the screen, wherever the camera looks from.
        float yaw = app.view().camera.yaw;
        assertTrue((zone.x() - me.x()) * Math.cos(yaw) - (zone.z() - me.z()) * Math.sin(yaw) > far * 0.8f, "to another side");
        app.action("leave");
        frame();
        assertEquals("Rain", chosen().name);
    }

    @Test
    void theOnesOfThePaletteAreFine() {
        abilities();
        for (var item : AbilityShelf.items(from -> from, text -> text)) if (!item.name().equals("empty ability")) put(item.name(), 0, 0);
        press("Check");
        settle();
        assertTrue(shows("Nothing"), said());
    }

    @Test
    void theCheckFindsWhatIsWrongInThem() {
        abilities();
        put("Fireball", 0, 0);
        editor().change(() -> {
            GameAbility ability = chosen();
            ability.name = "leap";
            ability.cost = -5;
            ability.range = 900;
            ability.item = "minecraft:excalibur";
            ability.particles = "glitter";
            ability.sound = "boing";
            ability.does.getFirst().amount = 1e6f;
            ability.does.getFirst().kind = "Explode";
            ability.does.getLast().status = "love";
            ability.does.add(new GameAbility.Effect());
            ability.does.getLast().kind = "Signal";
            ability.does.add(new GameAbility.Effect());
            ability.does.getLast().kind = "Call";
            ability.does.getLast().calls = "ender_dragon";
        });
        put("empty ability", 3, 0);
        set("Name", "Same");
        put("Blink", 3, 3);
        set("Name", " same");
        editor().change(() -> chosen().shape = "Spiral");
        put("Blink", 6, 3);
        editor().change(() -> chosen().name = " ");
        save();
        press("Check");
        settle();
        String said = LevelCheck.ofAbilities(editor().scene(), Level.serializer(), sound -> !sound.equals("boing")).stream().map(p -> new dev.deritu.blockgine.core.Language().tr(p.text(), p.values().stream().map(OwnAbilitiesGamesTest::word).toArray())).toList().toString();
        for (String wrong : List.of("There is already an ability called leap", "Cost goes from 0 to 1000", "Range goes from 1 to 20", "There is no item called minecraft:excalibur", "There is no particle called glitter", "There is no sound called boing", "Effect 1: Kind cannot be Explode", "Effect 1: Amount goes from 0 to 1000",
                "Effect 2: There is no effect called love", "Effect 3: It does not say which signal", "Effect 4: ender_dragon cannot be called", "It has no effects", "Another ability is called", "Shape cannot be spiral", "It has no name")) {
            assertTrue(said.contains(wrong), wrong + " in " + said);
        }
        assertTrue(said().contains("Cost goes from 0 to 1000"), said());
    }

    private static Object word(Object value) {
        return value instanceof dev.deritu.blockgine.editor.EditorHost.Problem p ? new dev.deritu.blockgine.core.Language().tr(p.text(), p.values().stream().map(OwnAbilitiesGamesTest::word).toArray()) : value;
    }

    @Test
    void aDamagedFileIsSaidAndNothingIsLost() throws IOException {
        Files.createDirectories(file().getParent());
        Files.writeString(file(), "{ no");
        settle();
        abilities();
        assertTrue(shows("Cannot open it"));
        press("Check");
        settle();
        assertTrue(said().contains("The abilities of the game cannot"), said());
        assertEquals("{ no", Files.readString(file()));
    }

    @Test
    void aGuestGetsThemWithTheLevel() throws Exception {
        abilities();
        put("Explosion", 0, 0);
        save();
        press("Back");
        settle();
        put("Mage", 3, 6);
        set("First", "Explo");
        save();
        try (DepthsSession host = DepthsSession.host(game(), "Ana", new Progress(), p -> {}, InetAddress.getLoopbackAddress(), 0);
                DepthsSession guest = DepthsSession.join(DepthsAssets.open(), TcpConnection.connect(host.invitation(), PlayerKey.random(), 2000), "Leo", "", new AssetCache(folder.resolve("guest")))) {
            long limit = System.currentTimeMillis() + 5000;
            while ((guest.client().phase() != GameClient.Phase.PLAYING || guest.client().stats().isEmpty()) && System.currentTimeMillis() < limit) {
                host.update(0.034f, () -> {});
                guest.update(0.034f, () -> {});
                Thread.sleep(2);
            }
            assertEquals(GameClient.Phase.PLAYING, guest.client().phase());
            assertEquals("Explosion", OwnAbilities.of(guest.level()).at(guest.client().stats().get("ability1").intValue()).title());
        }
    }

    /** Only a game with abilities asks for the newer format. */
    @Test
    void theyTravelInASharedGame() throws IOException {
        app.action("leave");
        app.action("games");
        app.action("game create");
        app.gameName("Forge");
        app.action("game name save");
        app.action("editor");
        view = app.editor();
        put("Mage", 3, 6);
        save();
        press("Exit");
        app.action("game share");
        Path file = folder.resolve("shared/Forge.mygame");
        assertTrue(manifest(file).contains("\"format\": 1"), manifest(file));
        app.action("editor");
        view = app.editor();
        abilities();
        put("Whirlpool", 0, 0);
        save();
        press("Back");
        press("Exit");
        app.action("game share");
        assertTrue(manifest(file).contains("\"format\": 7"), manifest(file));
        app.drop(List.of(file));
        assertTrue(shows("Installed Forge 2"));
        assertEquals("Whirlpool", DepthsAssets.level(DepthsAssets.open(folder.resolve("games/forge-2"))).all(GameAbility.class).getFirst().name);

        String level = Level.serializer().write(Level.blank(1));
        dev.deritu.blockgine.scene.Scene many = new dev.deritu.blockgine.scene.Scene();
        for (int i = 0; i <= OwnAbilities.MOST; i++) many.create("a").add(new GameAbility()).name = "A" + i;
        GameAbility endless = new GameAbility();
        for (int i = 0; i < 5000; i++) endless.does.add(new GameAbility.Effect());
        dev.deritu.blockgine.scene.Scene one = new dev.deritu.blockgine.scene.Scene();
        one.create("a").add(endless);
        for (String bad : List.of("{ no", Level.serializer().write(many), Level.serializer().write(one), "x".repeat(2_000_000))) {
            Path stranger = folder.resolve("bad.mygame");
            try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(stranger))) {
                for (String[] entry : new String[][] {{"game.json", "{\"format\":7,\"name\":\"Bad\"}"}, {"scenes/dungeon.scene.json", level}, {"abilities/abilities.json", bad}}) {
                    zip.putNextEntry(new ZipEntry(entry[0]));
                    zip.write(entry[1].getBytes(StandardCharsets.UTF_8));
                }
            }
            app.drop(List.of(stranger));
            assertTrue(shows("The abilities of the game cannot be read") || shows("The game is too large"), said());
            assertFalse(Files.exists(folder.resolve("games/bad")));
        }
    }

    private static String manifest(Path file) throws IOException {
        try (var zip = new java.util.zip.ZipFile(file.toFile())) {
            return new String(zip.getInputStream(zip.getEntry("game.json")).readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
