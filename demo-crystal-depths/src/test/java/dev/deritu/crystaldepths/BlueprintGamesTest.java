package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.editor.EditorView;
import dev.deritu.blockgine.editor.SceneEditor;
import dev.deritu.blockgine.logic.Mover;
import dev.deritu.blockgine.logic.Trigger;
import dev.deritu.blockgine.net.AssetCache;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.PlayerKey;
import dev.deritu.blockgine.net.TcpConnection;
import dev.deritu.blockgine.scene.Blueprint;
import dev.deritu.blockgine.scene.BoxCollider;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Part;
import dev.deritu.blockgine.scene.Placed;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.ui.UiPainter;
import java.io.IOException;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.joml.Vector3f;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Blueprints from the editor to the match, to another computer and back. */
class BlueprintGamesTest {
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
        Vector3f at = view.camera().project(new Vector3f(x, 0, z), W, H);
        click(at.x, at.y, false);
        Entity entity = editor().selected();
        assertEquals(piece, entity.name);
        editor().change(() -> entity.transform.position.set(x, 0, z));
        press("Search");
        write("");
        return entity;
    }

    /** A button and its gate in the first room, as one blueprint, and another one behind it. */
    private List<Entity> doors() {
        Entity button = put("button", 5, 6), gate = put("gate", 8, 6);
        editor().change(() -> gate.get(BoxCollider.class).depth = 1);
        editor().selectAll(List.of(button, gate));
        press("Blueprint");
        write("my door");
        press("Make blueprint");
        assertTrue(shows("The blueprint my door is in My blueprints"));
        assertTrue(Files.isRegularFile(folder.resolve("project/blueprints/my door.blueprint.json")));
        Entity one = editor().selected();
        assertEquals("my door", one.get(Placed.class).blueprint);
        for (int i = 0; i < 50; i++) frame();
        Entity two = put("my door", 6.5f, 9);
        assertEquals("my door", two.get(Placed.class).blueprint);
        return List.of(one, two);
    }

    private static Mover gate(Scene scene, int root) {
        return scene.all(Mover.class).stream().filter(mover -> mover.entity().name.equals("gate") && mover.entity().parent() != null && mover.entity().parent().id() == root).findFirst().orElseThrow();
    }

    private AssetDatabase game() {
        return DepthsAssets.open(folder.resolve("project"));
    }

    @Test
    void twoDoorsDoNotOpenEachOther() {
        List<Entity> doors = doors();
        editor().select(null);
        view.key("key.escape", false, false);
        press("Play");
        assertNotNull(app.session());
        Scene level = app.session().level();
        assertTrue(level.all(Placed.class).isEmpty() && level.all(Part.class).isEmpty(), "the match knows nothing of them");
        List<Mover> movers = level.all(Mover.class);
        int first = movers.indexOf(gate(level, doors.get(0).id())), second = movers.indexOf(gate(level, doors.get(1).id()));
        for (int i = 0; i < 15; i++) app.frame(1 / 30f, W, H);
        app.view().camera.yaw = 0;
        app.input.press("key.d");
        for (int i = 0; i < 30; i++) app.frame(1 / 30f, W, H);
        app.input.release("key.d");
        for (int i = 0; i < 90; i++) app.frame(1 / 30f, W, H);
        var entities = app.session().client().entities();
        assertEquals(-4.2f, entities.get(dev.deritu.blockgine.logic.MovingPart.FIRST_ID + first).y(), 0.01f, "the hero stands on its button");
        assertEquals(0, entities.get(dev.deritu.blockgine.logic.MovingPart.FIRST_ID + second).y(), 0.01f, "the other one stays closed");
    }

    @Test
    void whatChangesInTheBlueprintChangesInEveryLevel() throws IOException {
        List<Entity> doors = doors();
        editor().change(() -> gate(editor().scene(), doors.get(1).id()).seconds = 7);
        save();
        press("Levels");
        press("Copy level");
        assertTrue(shows("Now editing level 2"));
        byte[] other = Files.readAllBytes(folder.resolve("project/scenes/dungeon.scene.json"));

        editor().select(editor().scene().entity(doors.get(0).id()));
        press("Edit blueprint");
        assertEquals("my door", view.blueprint());
        assertTrue(shows("What changes here changes in every level that has my door"));
        assertThrows(IllegalArgumentException.class, () -> view.find("Play"), "that is for levels");
        assertThrows(IllegalArgumentException.class, () -> view.find("+ my door"), "it cannot go inside of itself");
        editor().change(() -> editor().scene().all(Mover.class).stream().filter(mover -> mover.entity().name.equals("gate")).findFirst().orElseThrow().moveY = -2);
        Entity lamp = put("button", 1, 1);
        assertNull(lamp.parent());
        press("Back");
        assertTrue(shows("There are unsaved changes"));
        press("Save *");
        assertNotNull(lamp.id());
        assertSame(editor().scene().all(Blueprint.class).getFirst().entity(), editor().scene().entity(lamp.id()).parent(), "whatever is here is part of it");
        press("Back");
        assertNull(view.blueprint());
        assertEquals(List.of(-2f, -2f), doors.stream().map(door -> gate(editor().scene(), door.id()).moveY).toList());
        assertEquals(List.of(2f, 7f), doors.stream().map(door -> gate(editor().scene(), door.id()).seconds).toList(), "and what was only of one stays");
        assertFalse(editor().unsaved(), "the level itself did not change");

        // The other level has it too, although nobody opened it.
        assertArrayEquals(other, Files.readAllBytes(folder.resolve("project/scenes/dungeon.scene.json")));
        Scene played = DepthsAssets.level(game());
        assertEquals(List.of(-2f, -2f), doors.stream().map(door -> gate(played, door.id()).moveY).toList());
        assertEquals(7, gate(played, doors.get(1).id()).seconds);
        assertEquals(4, played.all(Trigger.class).stream().filter(trigger -> trigger.signal.contains(" @")).count());
    }

    @Test
    void theFirstClickTakesAllOfItAndTheNextOneThePart() {
        List<Entity> doors = doors();
        editor().select(null);
        Entity gate = gate(editor().scene(), doors.get(0).id()).entity();
        Vector3f at = view.camera().project(new Vector3f(8, 2, 6), W, H);
        for (int i = 0; i < 100 && !view.ready(); i++) frame();
        click(at.x, at.y, false);
        assertSame(doors.get(0), editor().selected());
        assertTrue(shows("Blueprint: my door"));
        click(at.x, at.y, false);
        assertSame(gate, editor().selected());
        view.key("key.delete", false, false);
        assertTrue(shows("A part of a blueprint is taken out"));
        assertNotNull(editor().scene().entity(gate.id()));
        assertThrows(IllegalArgumentException.class, () -> view.find("As in the blueprint"));
        editor().change(() -> gate.transform.position.y = 1);
        press("As in the blueprint");
        assertEquals(0, editor().scene().entity(gate.id()).transform.position.y);
        editor().select(editor().scene().entity(doors.get(0).id()));
        press("Cut loose");
        view.key("key.z", true, false);
        assertEquals(2, editor().scene().all(Placed.class).size());
        view.key("key.y", true, false);
        assertEquals(1, editor().scene().all(Placed.class).size());
    }

    @Test
    void aSharedSignalIsChosenInTheBlueprint() {
        List<Entity> doors = doors();
        String own = gate(editor().scene(), doors.get(0).id()).on;
        assertTrue(own.endsWith(" @" + doors.get(0).id()));
        String plain = own.substring(0, own.indexOf(" @"));
        save();
        editor().select(editor().scene().entity(doors.get(0).id()));
        press("Edit blueprint");
        editor().select(editor().scene().all(Blueprint.class).getFirst().entity());
        press("Share " + plain);
        save();
        press("Back");
        assertEquals(List.of(plain, plain), doors.stream().map(door -> gate(editor().scene(), door.id()).on).toList());
    }

    @Test
    void theCheckSaysWhatIsMissing() throws IOException {
        List<Entity> doors = doors();
        save();
        press("Exit");
        Files.move(folder.resolve("project/blueprints/my door.blueprint.json"), folder.resolve("away.json"));
        app.action("editor");
        view = app.editor();
        press("Check");
        for (int i = 0; i < 20; i++) frame();
        assertTrue(shows("There is no blueprint with the name my door"));
        press("Play");
        assertNull(app.session());
        for (int i = 0; i < 20; i++) frame();
        assertTrue(shows("There is no blueprint with the name my door"));
        // Saving in the meantime loses nothing.
        save();
        Files.move(folder.resolve("away.json"), folder.resolve("project/blueprints/my door.blueprint.json"));
        press("Exit");
        app.action("editor");
        view = app.editor();
        assertEquals(2, editor().scene().all(Placed.class).size());
        assertEquals(gate(editor().scene(), doors.get(1).id()).on, gate(DepthsAssets.level(game()), doors.get(1).id()).on);
        press("Check");
        for (int i = 0; i < 20; i++) frame();
        assertTrue(shows("Problems (0)"), frame().at.keySet().toString());
    }

    @Test
    void aGuestGetsTheSameLevel() throws Exception {
        List<Entity> doors = doors();
        save();
        AssetDatabase project = game();
        try (DepthsSession host = DepthsSession.host(project, "Ana", new Progress(), p -> {}, InetAddress.getLoopbackAddress(), 0);
                DepthsSession guest = DepthsSession.join(DepthsAssets.open(), TcpConnection.connect(host.invitation(), PlayerKey.random(), 2000), "Leo", "", new AssetCache(folder.resolve("guest")))) {
            long limit = System.currentTimeMillis() + 5000;
            while (guest.client().phase() != GameClient.Phase.PLAYING && System.currentTimeMillis() < limit) {
                host.update(0.034f, () -> {});
                guest.update(0.034f, () -> {});
                Thread.sleep(2);
            }
            assertEquals(GameClient.Phase.PLAYING, guest.client().phase());
            assertEquals(Level.serializer().write(host.level()), Level.serializer().write(guest.level()));
            assertEquals("button " + doors.get(0).id(), gate(guest.level(), doors.get(1).id()).on.replaceAll("\\d+ @\\d+", "" + doors.get(0).id()));
        }
    }

    /** A save in the middle belongs to a level: the same one as long as neither the level nor its blueprints change. */
    @Test
    void theLevelOfASaveIsTheSameUntilTheBlueprintChanges() throws IOException {
        doors();
        save();
        AssetDatabase kept = game();
        byte[] before = kept.read(DepthsAssets.id("scenes/dungeon.scene.json"));
        assertSame(before, kept.read(DepthsAssets.id("scenes/dungeon.scene.json")), "it is not made again for nothing");
        assertArrayEquals(before, game().read(DepthsAssets.id("scenes/dungeon.scene.json")), "and always with the same numbers");
        Path file = folder.resolve("project/blueprints/my door.blueprint.json");
        Files.writeString(file, Files.readString(file).replace("-4.2", "-3.1"));
        assertTrue(new String(kept.read(DepthsAssets.id("scenes/dungeon.scene.json")), StandardCharsets.UTF_8).contains("-3.1"));
    }

    @Test
    void theyTravelInASharedGame() throws IOException {
        app.action("leave");
        press2("game create");
        app.gameName("Castle");
        app.action("game name save");
        app.action("editor");
        view = app.editor();
        Entity one = put("button", 5, 6), two = put("gate", 8, 6);
        editor().selectAll(List.of(one, two));
        press("Make blueprint");
        save();
        press("Exit");
        app.action("game share");
        Path file = folder.resolve("shared/Castle.mygame");
        assertTrue(shows("Saved in the folder"));
        app.drop(List.of(file));
        assertTrue(shows("Installed Castle 2"));
        assertTrue(Files.isRegularFile(folder.resolve("games/castle-2/blueprints/blueprint.blueprint.json")));
        app.action("editor");
        view = app.editor();
        assertEquals(1, editor().scene().all(Placed.class).size());
        press("Exit");

        Path made;
        try (var games = Files.list(folder.resolve("games"))) {
            made = games.filter(game -> !game.getFileName().toString().equals("castle-2")).findFirst().orElseThrow();
        }
        // The level of a stranger that asks for what did not come, or for a file of this computer.
        String level = Files.readString(DepthsAssets.scene(made, DepthsEditor.saved(made).getFirst())), blueprint = Files.readString(made.resolve("blueprints/blueprint.blueprint.json"));
        List<String[]> bad = new ArrayList<>();
        bad.add(new String[] {level, null});
        bad.add(new String[] {level.replace("\"blueprint\": \"blueprint\"", "\"blueprint\": \"../../" + made.getFileName() + "/blueprints/blueprint\""), blueprint});
        bad.add(new String[] {level, "{\"format\":1,\"entities\":[]}"});
        bad.add(new String[] {level, "{ no"});
        for (String[] each : bad) {
            Path stranger = folder.resolve("bad.mygame");
            try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(stranger))) {
                zip.putNextEntry(new ZipEntry("game.json"));
                zip.write("{\"format\":3,\"name\":\"Bad\"}".getBytes(StandardCharsets.UTF_8));
                // The level first, as a file from elsewhere may have it.
                zip.putNextEntry(new ZipEntry("scenes/dungeon.scene.json"));
                zip.write(each[0].getBytes(StandardCharsets.UTF_8));
                if (each[1] == null) continue;
                zip.putNextEntry(new ZipEntry("blueprints/blueprint.blueprint.json"));
                zip.write(each[1].getBytes(StandardCharsets.UTF_8));
            }
            app.drop(List.of(stranger));
            assertTrue(shows("A level cannot be read") || shows("A blueprint cannot be read"), each[1]);
            assertFalse(Files.exists(folder.resolve("games/bad")));
        }
        Files.delete(made.resolve("blueprints/blueprint.blueprint.json"));
        app.key("key.up", false);
        assertTrue(shows("Game 2 of 3"));
        app.action("game share");
        assertTrue(shows("There is no blueprint with the name blueprint"));
    }

    private void press2(String action) {
        app.action("games");
        app.action(action);
    }

    /** Each of these takes about a tenth of a second. Whoever makes one of them grow with the square of the level finds out here. */
    @Test
    void hundredsOfThemOpenSoon() {
        doors();
        editor().change(() -> {
            for (int i = 0; i < 600; i++) {
                Entity door = editor().scene().create("my door");
                door.transform.position.set(i % 25 * 6, 0, 60 + i / 25 * 5);
                editor().blueprints().place(door, "my door");
            }
        });
        save();
        assertTimeout(java.time.Duration.ofSeconds(3), () -> assertEquals(602, DepthsAssets.level(game()).all(Mover.class).stream().filter(mover -> mover.entity().name.equals("gate")).count()));
        assertTimeout(java.time.Duration.ofSeconds(3), () -> {
            app.action("editor");
            view = app.editor();
        });
        assertEquals(602, editor().scene().all(Placed.class).size());
    }

    /** The files from before this was there. */
    @Test
    void levelsWithoutThemAreSavedAsTheyWere() throws IOException {
        for (String level : List.of(DepthsAssets.text(DepthsAssets.open(), "scenes/dungeon.scene.json"), Level.serializer().write(Level.free()), Level.serializer().write(Level.blank(4)))) {
            Path file = folder.resolve("project/scenes/dungeon.scene.json");
            Files.createDirectories(file.getParent());
            Files.writeString(file, level);
            app.action("editor");
            view = app.editor();
            save();
            assertEquals(level, Files.readString(file));
            assertEquals(level, new String(game().read(DepthsAssets.id("scenes/dungeon.scene.json")), StandardCharsets.UTF_8));
        }
    }
}
