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

/** The enemies of a game from the editor to the match, to another computer and back. */
class OwnFoesGamesTest {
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
        press(field);
        write(value);
        frame();
    }

    private void foes() {
        editor().select(null);
        press("Enemies of the game");
        frame();
    }

    /** What is read comes from another thread. */
    private void settle() {
        for (int i = 0; i < 50; i++) frame();
    }

    private Path file() {
        return folder.resolve("project/enemies/enemies.json");
    }

    private List<GameFoe> saved() throws IOException {
        return DepthsAssets.readFoes(Level.serializer(), Files.readString(file()));
    }

    private AssetDatabase game() {
        return DepthsAssets.open(folder.resolve("project"));
    }

    private String said() {
        return frame().at.keySet().toString().replaceAll("\\s+", " ");
    }

    /** A boss, made as anybody would do it. */
    private void boss() {
        foes();
        Entity made = put("own boss", 0, 0);
        assertEquals(4, made.get(GameFoe.class).moves.size());
        set("Name", "Iron Widow");
        set("Look", "minecraft:mob/spider.mob");
        set("Health", "750");
        save();
        assertTrue(shows("Saved"));
        press("Back");
        settle();
    }

    private GameFoe chosen() {
        return editor().selected().get(GameFoe.class);
    }

    @Test
    void aBossIsMadeWithItsAttacksAndPhasesAndUndone() throws IOException {
        foes();
        put("own boss", 0, 0);
        assertThrows(IllegalArgumentException.class, () -> view.find("Windup"), "its attacks are closed");
        press("Move 1");
        set("Damage", "33");
        set("Kind", "Sho");
        assertEquals("Shot", chosen().moves.getFirst().kind, "what was written finds it");
        frame();
        assertNotNull(view.find("Ammo"));
        assertThrows(IllegalArgumentException.class, () -> view.find("Radius"));
        press("Move 1");
        press("+ Move");
        assertEquals(5, chosen().moves.size());
        set("Kind", "Summon");
        set("Calls", "warr");
        press("Delete Move 2");
        assertEquals(4, chosen().moves.size());
        press("Phase 1");
        set("Text", "Now you will see");
        press("Phase 1");
        press("+ Weakness");
        set("Takes", "3");
        assertEquals("fire", chosen().weaknesses.getFirst().against);
        save();
        GameFoe kept = saved().getFirst();
        assertEquals(List.of("Shot", 33f, "warrior", "Now you will see", 3f), List.of(kept.moves.getFirst().kind, kept.moves.getFirst().damage, kept.moves.getLast().calls, kept.phases.getFirst().text, kept.weaknesses.getFirst().takes));
        for (int i = 0; i < 30 && !editor().scene().all(GameFoe.class).isEmpty(); i++) view.key("key.z", true, false);
        assertEquals(0, editor().scene().all(GameFoe.class).size(), "all of it, one step at a time");
        for (int i = 0; i < 30; i++) view.key("key.y", true, false);
        assertEquals(Level.serializer().write(kept.entity().scene()), Level.serializer().write(editor().scene()));
    }

    @Test
    void oneIsMadePlacedAndMetInEveryLevel() throws IOException {
        save();
        byte[] before = game().read(DepthsAssets.id("scenes/dungeon.scene.json"));
        boss();
        assertEquals("Iron Widow", saved().getFirst().name);
        assertFalse(editor().unsaved(), "the level did not change");
        Entity placed = put("Iron Widow", 3, 6);
        assertEquals("Iron Widow", placed.get(Foe.class).kind);
        for (int i = 0; i < 100 && !view.ready(); i++) frame();
        for (String gone : List.of("Damage", "Moves", "Boss")) assertThrows(IllegalArgumentException.class, () -> view.find(gone), gone);
        assertNotNull(view.find("Signal"));
        assertThrows(IllegalArgumentException.class, () -> view.find("+ game enemy"));
        save();
        press("Play");
        assertNotNull(app.session());
        settle();
        Foe met = app.session().level().entity(placed.id()).get(Foe.class);
        assertEquals(750, met.health);
        assertEquals("Iron Widow", app.view().foes.seen(Foe.TYPE + placed.id()).name);
        app.action("leave");
        foes();
        editor().select(editor().scene().entities().iterator().next());
        view.key("key.delete", false, false);
        save();
        assertFalse(Files.exists(file()), "a game without any is as one that never had them");
        press("Back");
        editor().select(editor().scene().entity(placed.id()));
        view.key("key.delete", false, false);
        save();
        assertArrayEquals(before, game().read(DepthsAssets.id("scenes/dungeon.scene.json")));
    }

    @Test
    void theCheckFindsWhatIsWrongInThem() {
        foes();
        put("own boss", 0, 0);
        set("Name", "Widow");
        editor().change(() -> {
            GameFoe foe = chosen();
            foe.health = 99_999;
            foe.look = "project:models/gone.obj";
            foe.holds = "excalibur";
            foe.drops = "bread, sord 3";
            foe.phases.get(1).below = 0.9f;
            foe.moves.getFirst().windup = 0.01f;
            foe.moves.get(3).howMany = 900;
            foe.moves.get(1).sincePhase = 7;
            foe.moves.get(2).untilPhase = 1;
            foe.moves.add(new GameFoe.Attack());
            foe.moves.getLast().kind = "summon";
            foe.moves.getLast().calls = "Widow";
            foe.weaknesses.add(new GameFoe.Weakness());
            foe.weaknesses.getFirst().against = "love";
        });
        put("summoner", 3, 0);
        set("Name", " widow!");
        editor().change(() -> chosen().moves.getLast().calls = "nobody");
        put("fighter", -3, 0);
        set("Name", "mage");
        editor().change(() -> {
            chosen().phases.add(new GameFoe.Phase());
            for (GameFoe.Attack attack : chosen().moves) attack.untilPhase = 1;
        });
        save();
        press("Check");
        settle();
        // Not all of them fit on the screen.
        String said = LevelCheck.ofFoes(editor().scene(), Level.serializer(), Items.USUAL, model -> !model.contains("gone")).stream().map(p -> new dev.deritu.blockgine.core.Language().tr(p.text(), p.values().stream().map(OwnFoesGamesTest::word).toArray())).toList().toString();
        for (String wrong : List.of("Health goes from 1 to 10000", "Its model cannot be loaded: project:models/gone.obj", "There is no item called excalibur", "There are no items like this: sord 3", "Phase 1 never lasts: phase 2", "Move 1: Windup goes from 0.3 to 10",
                "Move 2: There is no phase 7", "Move 4: How many goes from 1 to 24", "Move 3: It ends before it begins", "Move 5: Widow is a boss", "Against cannot be love", "Another enemy is called", "Move 2: There is no enemy called nobody", "There is already an enemy called mage", "It has no moves from phase 1 on")) {
            assertTrue(said.contains(wrong), wrong + " in " + said);
        }
        assertTrue(said().contains("Health goes from 1 to 10000"), said());
        press("Back");
        editor().change(() -> editor().scene().create("lost").add(new Foe()).kind = "Dragonfly");
        press("Check");
        settle();
        assertTrue(said().contains("There is no enemy called Dragonfly"), said());
    }

    private static Object word(Object value) {
        return value instanceof dev.deritu.blockgine.editor.EditorHost.Problem p ? new dev.deritu.blockgine.core.Language().tr(p.text(), p.values().stream().map(OwnFoesGamesTest::word).toArray()) : value;
    }

    /** What the editor offers ready made has nothing wrong, and neither has a level with it. */
    @Test
    void theOnesOfThePaletteAreFine() {
        foes();
        List<String> kinds = List.of("fighter", "archer", "brute", "summoner", "healer", "own boss");
        for (int i = 0; i < kinds.size(); i++) put(kinds.get(i), i % 3 * 5 - 5, i / 3 * 6 - 4);
        press("Check");
        settle();
        assertTrue(shows("Nothing"), said());
    }

    @Test
    void aDamagedFileIsSaidAndNothingIsLost() throws IOException {
        Files.createDirectories(file().getParent());
        Files.writeString(file(), "{ no");
        settle();
        foes();
        assertTrue(shows("Cannot open it"));
        press("Check");
        settle();
        assertTrue(said().contains("The enemies of the game cannot"), said());
        press("Play");
        settle();
        assertNull(app.session());
        assertEquals("{ no", Files.readString(file()));
    }

    /** Whoever joins has nothing of the game, and gets its enemies with the level and their models. */
    @Test
    void aGuestGetsThemWithTheirModels() throws Exception {
        Files.createDirectories(folder.resolve("project/models"));
        Files.writeString(folder.resolve("project/models/spike.obj"), "v 0 0 0\nv 1 0 0\nv 0 2 0\nv 0 0 1\nf 1 2 3\nf 1 3 4\nf 1 4 2\nf 2 4 3\n");
        foes();
        put("fighter", 0, 0);
        set("Name", "Spike");
        editor().change(() -> chosen().look = "project:models/spike.obj");
        put("fighter", 3, 0);
        set("Name", "Broken");
        editor().change(() -> chosen().look = "project:models/gone.obj");
        save();
        press("Back");
        settle();
        Entity placed = put("Spike", 3, 6);
        put("Broken", 6, 6);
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
            assertEquals(List.of("Spike", "Broken"), OwnFoes.of(guest.level()).all().stream().map(foe -> foe.name).toList());
            assertEquals(4, new dev.deritu.blockgine.asset.BakedMesh(guest.assets().model(dev.deritu.blockgine.core.ResourceId.parse("project:models/spike.obj"))).vertexCount, "its model is here");
            assertEquals(2, guest.level().entity(placed.id()).get(Foe.class).height, 0.01f, "as tall as its model");
            // The view of the guest draws both.
            DepthsView seen = new DepthsView(guest.assets(), guest.level(), (name, volume, pitch, pan) -> {});
            assertNotNull(seen.foes.find("spike"));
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
        foes();
        put("brute", 0, 0);
        save();
        press("Back");
        press("Exit");
        app.action("game share");
        Path file = folder.resolve("shared/Forge.mygame");
        // A new one jumps, which the versions before do not know.
        assertTrue(manifest(file).contains("\"format\": 8"), manifest(file));
        app.drop(List.of(file));
        assertTrue(shows("Installed Forge 2"));
        assertEquals("brute", DepthsAssets.level(DepthsAssets.open(folder.resolve("games/forge-2"))).all(GameFoe.class).getFirst().name);

        String level = Level.serializer().write(Level.blank(1));
        for (String bad : List.of("{ no", "{\"format\":1,\"entities\":[{\"id\":1,\"name\":\"x\",\"position\":[0,0,0],\"rotation\":[0,0,0,1],\"scale\":[1,1,1],\"components\":[{\"type\":\"game enemy\",\"data\":{\"moves\":[{\"damage\":1e30}]}}]}]}")) {
            Path stranger = folder.resolve("bad.mygame");
            try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(stranger))) {
                for (String[] entry : new String[][] {{"game.json", "{\"format\":5,\"name\":\"Bad\"}"}, {"scenes/dungeon.scene.json", level}, {"enemies/enemies.json", bad}}) {
                    zip.putNextEntry(new ZipEntry(entry[0]));
                    zip.write(entry[1].getBytes(StandardCharsets.UTF_8));
                }
            }
            app.drop(List.of(stranger));
            assertTrue(shows("The enemies of the game cannot be read"), bad);
            assertFalse(Files.exists(folder.resolve("games/bad")));
        }
    }

    private static String manifest(Path file) throws IOException {
        try (var zip = new java.util.zip.ZipFile(file.toFile())) {
            return new String(zip.getInputStream(zip.getEntry("game.json")).readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
