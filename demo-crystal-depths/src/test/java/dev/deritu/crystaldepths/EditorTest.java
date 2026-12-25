package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.core.ResourceId;
import dev.deritu.blockgine.editor.EditorView;
import dev.deritu.blockgine.editor.SceneEditor;
import dev.deritu.blockgine.logic.Cutscene;
import dev.deritu.blockgine.logic.Message;
import dev.deritu.blockgine.logic.Mover;
import dev.deritu.blockgine.logic.MovingPart;
import dev.deritu.blockgine.logic.PushedBox;
import dev.deritu.blockgine.logic.Script;
import dev.deritu.blockgine.logic.Talker;
import dev.deritu.blockgine.logic.Tasks;
import dev.deritu.blockgine.logic.Trigger;
import dev.deritu.blockgine.net.AssetCache;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.PlayerKey;
import dev.deritu.blockgine.net.TcpConnection;
import dev.deritu.blockgine.logic.Sky;
import dev.deritu.blockgine.scene.BlockGrid;
import dev.deritu.blockgine.scene.BoxCollider;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.ModelRenderer;
import dev.deritu.blockgine.ui.UiPainter;
import java.io.IOException;
import java.net.InetAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.joml.Vector3f;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EditorTest {
    private static final float W = 1280, H = 720;

    /** Remembers where each text is, to click on it. */
    private static final class Texts implements UiPainter {
        final Map<String, float[]> at = new HashMap<>();
        int drawn, outside;

        /** The place of a long text, by how it begins. */
        float[] starting(String text) {
            return at.entrySet().stream().filter(entry -> entry.getKey().startsWith(text)).map(Map.Entry::getValue).findFirst().orElse(null);
        }

        public void rect(float x, float y, float w, float h, float radius, int color) {}

        public void ellipse(float x, float y, float w, float h, int color) {}

        public void text(String text, float x, float y, float w, float h, float size, int color, boolean bold, int align, int valign) {
            at.putIfAbsent(text, new float[] {x + w / 2, y + h / 2});
        }

        public void lines(java.util.List<Line> lines, float x, float y, float w, float h) {
            drawn += lines.size();
            for (Line line : lines) {
                for (float[] end : new float[][] {{line.fromX(), line.fromY()}, {line.toX(), line.toY()}}) {
                    if (!(end[0] >= x - 0.01f && end[0] <= x + w + 0.01f && end[1] >= y - 0.01f && end[1] <= y + h + 0.01f)) outside++;
                }
            }
        }

        public void image(String image, float x, float y, float w, float h, int tint) {}

        /** So that no text is cut into lines, and a test finds it whole. */
        public float textWidth(String text, float size, boolean bold) {
            return 0;
        }
    }

    @TempDir
    Path folder;
    private DepthsApp app;
    private EditorView view;

    @BeforeEach
    void open() throws Exception {
        Path models = folder.resolve("project/models");
        Files.createDirectories(models);
        for (String name : new String[] {"potion.obj", "potion.mtl"}) Files.write(models.resolve(name), EditorTest.class.getResourceAsStream("/models/" + name).readAllBytes());
        Files.writeString(models.resolve("bad name.obj"), "");
        app = new DepthsApp(DepthsAssets.open(), (name, volume, pitch, pan) -> {}, folder, "Ana", "en_us", () -> {});
        app.action("editor");
        view = app.editor();
        // Where the tests know what is under each place of the screen.
        view.camera().target.set(10, 0, 8);
        frame();
        // The first steps are offered once, in front of the scene.
        click("No, thanks");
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

    private void click(String text) {
        Texts texts = frame();
        // The palette shows a picture and the name in the language of who plays.
        if (text.startsWith("+ ") && !texts.at.containsKey(text)) {
            Vector3f piece = view.find(text);
            click(piece.x, piece.y);
            return;
        }
        float[] at = texts.at.entrySet().stream().filter(entry -> entry.getKey().equals(text)).map(Map.Entry::getValue).findFirst().orElseGet(() -> texts.starting(text));
        assertNotNull(at, "not on screen: " + text);
        click(at[0], at[1]);
    }

    private void click(float x, float y) {
        view.pointer(x, y);
        view.press(0, false);
        view.release(0);
    }

    private void write(String text) {
        for (int i = 0; i < 40; i++) view.key("key.backspace", false, false);
        view.typed(text);
        view.key("key.enter", false, false);
    }

    private SceneEditor editor() {
        return view.editor();
    }

    @Test
    void theLinesStayOverTheScene() {
        click("Solids off");
        Texts painter = frame();
        assertTrue(painter.drawn > 12, "lines: " + painter.drawn);
        assertEquals(0, painter.outside);
    }

    /** The level shows its hour and its weather while they are chosen, and a drag of the slider is one step to undo. */
    @Test
    void theSkyIsSeenWhileItIsChosen() {
        assertNull(view.lights().heaven);
        Vector3f day = new Vector3f(view.lights().skyColor), way = new Vector3f(view.lights().sunDirection);
        Entity entity = editor().scene().create("the sky");
        Sky sky = entity.add(new Sky());
        view.select(entity);
        frame();
        assertNotNull(view.lights().heaven);
        float noon = view.lights().skyColor.length();
        Vector3f middle = view.find("Hour slider");
        view.pointer(middle.x, middle.y);
        view.press(0, false);
        assertEquals(12, sky.hour, 0.5f);
        for (int i = 1; i <= 20; i++) view.pointer(middle.x + i * 20, middle.y);
        frame();
        assertEquals(24, sky.hour);
        assertTrue(view.lights().skyColor.length() < noon * 0.8f, "it is already dark");
        view.release(0);
        view.pointer(middle.x - 400, middle.y);
        assertEquals(24, sky.hour, "nobody holds it");
        assertTrue(editor().undo());
        sky = editor().scene().all(Sky.class).getFirst();
        assertEquals(12, sky.hour);
        sky.weather = "snow";
        frame();
        assertEquals(1, view.lights().heaven.snow);
        // Without its sky a level looks as it always did.
        sky.entity().remove();
        frame();
        assertNull(view.lights().heaven);
        assertEquals(day, view.lights().skyColor);
        assertEquals(way, view.lights().sunDirection);
    }

    @Test
    void searchFindsObjectsAndPieces() {
        assertFalse(shows("decorated pillar"), "far down the list");
        click("Search");
        view.typed("pillar_dec");
        Texts texts = frame();
        assertTrue(texts.at.containsKey("decorated pillar"));
        assertFalse(texts.at.containsKey("potion.obj"));
    }

    @Test
    void placesDragsEditsAndUndoes() {
        int count = editor().scene().entities().size();
        assertTrue(frame().at.containsKey("potion.obj"));
        click("+ potion.obj");
        Vector3f middle = view.camera().project(new Vector3f(10, 0, 8), W, H);
        click(middle.x, middle.y);
        assertEquals(count + 1, editor().scene().entities().size());
        Entity placed = editor().selected();
        assertEquals("project:models/potion.obj", placed.get(ModelRenderer.class).model);
        assertEquals(new Vector3f(10, 0, 8), placed.transform.position);

        // The red handle moves along X only, in steps.
        Vector3f tip = view.camera().project(new Vector3f(10 + view.camera().distance * 0.08f, 0, 8), W, H);
        Vector3f to = view.camera().project(new Vector3f(13 + view.camera().distance * 0.08f, 0, 8), W, H);
        view.pointer(tip.x, tip.y);
        view.press(0, false);
        view.pointer((tip.x + to.x) / 2, (tip.y + to.y) / 2);
        view.pointer(to.x, to.y);
        view.release(0);
        assertEquals(new Vector3f(13, 0, 8), editor().selected().transform.position);

        view.pointer(W - 20, H / 2);
        for (int i = 0; i < 20 && !view.shows("+ Collider"); i++) {
            view.scroll(-1);
            frame();
        }
        click("+ Collider");
        BoxCollider box = editor().selected().get(BoxCollider.class);
        assertTrue(box.width > 0.1f && box.width < 1, "fits the model: " + box.width);

        assertTrue(editor().undo());
        assertNull(editor().selected().get(BoxCollider.class));
        assertTrue(editor().undo());
        assertEquals(10, editor().selected().transform.position.x);
        assertTrue(editor().undo());
        assertEquals(count, editor().scene().entities().size());
        assertFalse(editor().undo());
        assertFalse(editor().unsaved());
        assertTrue(editor().redo());
        assertEquals(count + 1, editor().scene().entities().size());
    }

    @Test
    void picksWhatIsUnderThePointerAndWritesValues() {
        Entity barrel = editor().scene().entities().stream().filter(e -> e.name.equals("barrel")).findFirst().orElseThrow();
        Vector3f at = view.camera().project(new Vector3f(barrel.transform.position).add(0, 1, 0), W, H);
        click(at.x, at.y);
        assertSame(barrel, editor().selected());
        click("2");
        write("4,5");
        assertEquals(4.5f, editor().selected().transform.position.x);
        click("4.5");
        write("nonsense");
        assertEquals(4.5f, editor().selected().transform.position.x);
        view.key("key.d", true, false);
        assertEquals(5.5f, editor().selected().transform.position.x);
        assertEquals(2, editor().selected().components().size());
        view.key("key.delete", false, false);
        assertNull(editor().selected());
    }

    @Test
    void playsTheEditedSceneAndComesBack() {
        Entity altar = editor().scene().entities().stream().filter(e -> e.name.equals("altar")).findFirst().orElseThrow();
        editor().select(altar);
        view.key("key.delete", false, false);
        click("Play");
        assertNull(app.session(), "a level without an altar cannot be won");
        assertTrue(frame().at.keySet().stream().anyMatch(t -> t.startsWith("Cannot play")));
        editor().undo();
        click("Play");
        assertNotNull(app.session());
        for (int i = 0; i < 30; i++) frame();
        assertNotNull(app.view());
        assertNull(app.editor());
        app.action("leave");
        assertSame(view, app.editor());
        assertTrue(Files.isRegularFile(folder.resolve("project/scenes/dungeon.scene.json")));
        editor().change(() -> editor().scene().create("extra"));
        click("Exit");
        assertNotNull(app.editor(), "it asks before losing changes");
        click("Exit");
        assertTrue(app.inMenu());
    }

    @Test
    void badValuesGiveAMessageAndNeverAnError() {
        Entity minion = editor().scene().entities().stream().filter(e -> e.name.equals("minion")).findFirst().orElseThrow();
        for (String bad : new String[] {"nobody", "", "door", "altar", "start"}) {
            editor().change(() -> {
                minion.get(Spawner.class).kind = bad;
                // Beside a door, where no other can be, and after the first one, where nobody can start.
                minion.transform.position.set(21, 0, 6);
            });
            editor().select(minion);
            click("Play");
            assertNull(app.session());
            assertTrue(frame().at.keySet().stream().anyMatch(t -> t.startsWith("Cannot play")), bad);
        }
        editor().change(() -> {
            minion.get(Spawner.class).kind = "minion";
            minion.add(new BoxCollider(-5, -5, -5));
            minion.add(new ModelRenderer("no such model"));
            minion.transform.scale.set(0, 0, 0);
        });
        frame();
        click(W / 2, H / 2);
        click("Play");
        assertNull(app.session(), "the model does not exist");
        frame();
    }

    @Test
    void theCheckListsWhatIsWrongAndSelectsIt() {
        click("Check");
        assertTrue(frame().at.containsKey("Nothing wrong found"));
        assertTrue(frame().at.containsKey("Problems (0)"));
        Entity minion = put("minion", 14, 6);
        editor().change(() -> minion.get(Spawner.class).on = "horn");
        Entity barrel = put("barrel", 12, 10);
        editor().change(() -> barrel.remove(barrel.get(BoxCollider.class)));
        editor().select(null);
        Texts texts = frame();
        assertTrue(texts.at.containsKey("Problems (2)"), "it follows the changes");
        assertTrue(texts.starting("The barrel barrel needs a collider")[1] < texts.starting("It waits for horn, and nobody sends")[1], "errors first");

        view.camera().target.set(90, 0, 0);
        click("The barrel barrel needs a collider");
        assertSame(barrel, editor().selected());
        assertEquals(SceneEditor.position(barrel), view.camera().target);
        click("Check");
        assertTrue(frame().at.containsKey("Problems (2)"), "back to the list");
        assertSame(barrel, editor().selected(), "and what is selected stays so");
        editor().undo();
        editor().select(null);
        assertTrue(frame().at.containsKey("Problems (1)"));
        click("It waits for horn, and nobody sends");
        assertEquals(minion.id(), editor().selected().id());

        // Levels and problems share the panel, and only one is there.
        click("Levels");
        assertTrue(frame().at.containsKey("New level"));
        assertFalse(frame().at.containsKey("Problems (1)"));
        click("Check");
        assertFalse(frame().at.containsKey("New level"));
        click("Check");
        assertFalse(shows("Problems"));
        assertNotNull(frame().starting("Minion  #" + minion.id()), "a second click goes back to the object");
    }

    @Test
    void aLongListScrollsAndAsksOnlyAfterAChange() {
        click("Check");
        editor().change(() -> {
            for (int i = 0; i < 60; i++) editor().scene().create("m" + i).add(new Mover()).on = "signal " + (100 + i);
        });
        Texts texts = frame();
        assertTrue(texts.at.containsKey("Problems (60)"));
        assertTrue(texts.at.values().stream().allMatch(at -> at[1] < H), "nothing below the window");
        assertTrue(texts.starting("It waits for signal 100, and nobody") != null && texts.starting("It waits for signal 159, and nobody") == null);
        view.pointer(W - 20, H / 2);
        for (int i = 0; i < 60; i++) view.scroll(-1);
        assertTrue(shows("It waits for signal 159, and nobody"));
        click("It waits for signal 159, and nobody");
        assertEquals("m59", editor().selected().name);

        int[] asked = {0};
        DepthsEditor host = new DepthsEditor(folder, null, new dev.deritu.blockgine.core.Language(), open -> {}, level -> {}, () -> {});
        EditorView other = new EditorView((dev.deritu.blockgine.editor.EditorHost) java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {dev.deritu.blockgine.editor.EditorHost.class}, (proxy, method, values) -> {
            if (method.getName().equals("problems")) asked[0]++;
            return method.invoke(host, values);
        }), host.original());
        other.update(0.05f, W, H);
        other.drawInterface(new Texts());
        assertEquals(0, asked[0], "nobody looks at the list");
        Vector3f check = other.find("Check");
        other.pointer(check.x, check.y);
        other.press(0, false);
        for (int i = 0; i < 20; i++) other.drawInterface(new Texts());
        assertEquals(1, asked[0]);
        other.editor().change(() -> other.editor().scene().create("extra"));
        for (int i = 0; i < 20; i++) other.drawInterface(new Texts());
        assertEquals(2, asked[0]);
    }

    @Test
    void aLevelThatDoesNotStartOpensTheList() {
        Entity golem = put("golem", 14, 6);
        editor().change(() -> golem.get(Spawner.class).kind = "nobody");
        click("Play");
        assertNull(app.session());
        assertTrue(frame().at.keySet().stream().anyMatch(t -> t.startsWith("Cannot play")));
        click("There is no enemy called nobody");
        assertSame(golem, editor().selected());

        // The model is only missed once the match has begun.
        editor().change(() -> {
            golem.get(Spawner.class).kind = "golem";
            golem.add(new ModelRenderer("crystal-depths:models/none.glb"));
        });
        click("Play");
        for (int i = 0; i < 40; i++) frame();
        assertNull(app.session());
        assertTrue(frame().at.containsKey("Problems (1)"));
    }

    @Test
    void theToolbarFitsInEveryLanguage() {
        for (float width : new float[] {1024, 1280}) {
            float height = width == 1024 ? 768 : 720;
            app.frame(0.05f, width, height);
            app.drawInterface(new Texts());
            assertTrue(view.find("Build").x < view.find("Play").x - 55 * height / 1080, "at " + width);
        }
    }

    @Test
    void aFailedSaveKeepsTheWarning() throws Exception {
        editor().change(() -> editor().scene().create("extra"));
        Path scenes = folder.resolve("project/scenes");
        Files.writeString(scenes, "a file where the folder should be");
        view.key("key.s", true, false);
        assertTrue(editor().unsaved());
        Files.delete(scenes);
        view.key("key.s", true, false);
        assertFalse(editor().unsaved());
    }

    @Test
    void aDamagedSceneOrModelStillOpensTheEditor() throws Exception {
        Path scene = folder.resolve("project/scenes/dungeon.scene.json");
        Files.createDirectories(scene.getParent());
        Files.writeString(scene, "{ damaged");
        Files.write(folder.resolve("project/models/bad.glb"), new byte[] {'g', 'l', 'T', 'F', 2, 0, 0, 0, 9, 9, 9, 9});
        app.action("editor");
        view = app.editor();
        editor().change(() -> editor().scene().create("bad").add(new ModelRenderer("project:models/bad.glb")));
        frame();
        assertTrue(editor().scene().entities().size() > 100);
    }

    @Test
    void animationFilesAndFlatParentsAreHarmless() throws IOException {
        // Only a bone and its clip, as some programs export them.
        String times = Base64.getEncoder().encodeToString(ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN).putFloat(0).putFloat(1).putFloat(0).putFloat(0).putFloat(0).putFloat(0).putFloat(1).putFloat(0).array());
        Files.writeString(folder.resolve("project/models/moves.gltf"), """
                {"asset":{"version":"2.0"},"scene":0,"scenes":[{"nodes":[0]}],"nodes":[{"name":"bone"}],
                "buffers":[{"byteLength":32,"uri":"data:application/octet-stream;base64,%s"}],
                "bufferViews":[{"buffer":0,"byteLength":8},{"buffer":0,"byteOffset":8,"byteLength":24}],
                "accessors":[{"bufferView":0,"componentType":5126,"count":2,"type":"SCALAR","min":[0],"max":[1]},{"bufferView":1,"componentType":5126,"count":2,"type":"VEC3"}],
                "animations":[{"name":"rise","channels":[{"sampler":0,"target":{"node":0,"path":"translation"}}],"samplers":[{"input":0,"output":1}]}]}
                """.formatted(times));
        assertEquals("rise", DepthsAssets.open(folder.resolve("project")).model(ResourceId.parse("project:models/moves.gltf")).clips.getFirst().name());
        editor().change(() -> {
            Entity parent = editor().scene().create("flat");
            parent.transform.scale.set(0, 0, 0);
            Entity child = editor().scene().create("child");
            child.parent(parent);
            child.add(new ModelRenderer("project:models/moves.gltf"));
            editor().select(child);
        });
        frame();
        SceneEditor.moveTo(editor().selected(), new Vector3f(3, 0, 3));
        assertTrue(editor().selected().transform.position.isFinite());
        editor().touch();
        frame();
    }

    /** Chooses something of the palette and puts it on the floor. */
    private Entity put(String piece, float x, float z) {
        frame();
        click(view.find("Search").x, view.find("Search").y);
        for (int i = 0; i < 40; i++) view.key("key.backspace", false, false);
        view.typed(piece);
        click("+ " + piece);
        Vector3f at = view.camera().project(new Vector3f(x, 0, z), W, H);
        click(at.x, at.y);
        Entity entity = editor().selected();
        assertEquals(piece, entity.name);
        editor().change(() -> entity.transform.position.set(x, 0, z));
        return entity;
    }

    private EntityState hero() {
        return app.session().client().entities().get(app.session().client().player());
    }

    /** Of the ones that the test added, after those of the game. */
    private EntityState part(int index) {
        int shipped = Level.build().all(Mover.class).size();
        return app.session().client().entities().get(MovingPart.FIRST_ID + shipped + index);
    }

    /** Walks along X for some seconds. Returns the largest jump of the hero between two ticks. */
    private float walk(float direction, float seconds) {
        app.input.release("key.d");
        app.input.release("key.a");
        if (direction != 0) app.input.press(direction > 0 ? "key.d" : "key.a");
        float jump = 0;
        for (int i = 0; i < seconds * 30; i++) {
            EntityState before = hero();
            app.frame(1 / 30f, W, H);
            if (before != null) jump = Math.max(jump, (float) Math.hypot(hero().x() - before.x(), hero().z() - before.z()));
        }
        return jump;
    }

    @Test
    void aButtonOpensAGateMadeInTheEditor() {
        Entity button = put("button", 6, 6);
        Entity gate = put("gate", 10, 6);
        assertEquals(button.get(Trigger.class).signal, gate.get(Mover.class).on);
        editor().change(() -> gate.get(BoxCollider.class).depth = 1);
        editor().select(null);
        assertTrue(frame().at.containsKey("button " + button.id()), "listed among the signals");
        click("Play");
        assertNotNull(app.session());
        walk(0, 0.5f);
        assertEquals("solid", part(1).animation());
        assertEquals(0, part(1).y(), 0.001f);
        app.view().camera.yaw = 0;
        walk(1, 1);
        assertTrue(part(1).y() < 0, "the gate goes down");
        walk(0, 2.5f);
        assertEquals(-4.2f, part(1).y(), 0.001f);
        float jump = walk(1, 1.5f);
        assertTrue(hero().x() > 11, "through the gate, at " + hero().x());
        assertTrue(jump < 0.35f, "smooth " + jump);
    }

    @Test
    void waterBoxesAndPadsMadeInTheEditorWork() {
        Entity box = put("box to push", 5, 6), pad = put("jump pad", 2.5f, 10), water = put("water", 2.5f, 1), ladder = put("ladder", 11, 3), wind = put("wind", 11, 11), lava = put("lava", 7, 11);
        for (Entity each : java.util.List.of(box, pad, water, wind, lava)) {
            editor().select(each);
            Texts texts = frame();
            assertTrue(texts.drawn > 12 && texts.outside == 0, each.name + ": its box is seen");
        }
        editor().select(null);
        java.util.List<Entity> pieces = java.util.List.of(box, pad, water, ladder, wind, lava);
        assertEquals(java.util.List.of(), LevelCheck.of(editor().scene(), Level.serializer(), java.util.List.of(), model -> true, model -> java.util.List.of(), sound -> true).stream().filter(p -> pieces.contains(p.entity())).map(p -> p.text() + p.entity().name).toList());
        click("Play");
        assertNotNull(app.session());
        walk(0, 0.5f);
        for (int i = 0; i < 60; i++) {
            // The camera of the match turns back by itself.
            app.view().camera.yaw = 0;
            walk(1, 1 / 30f);
        }
        EntityState pushed = app.session().client().entities().get(PushedBox.FIRST_ID);
        assertTrue(pushed.x() > 6.5f, "pushed to " + pushed.x());
        assertTrue(hero().x() < pushed.x() - 0.5f, "and not walked through");
        walk(0, 0.2f);
        app.action("leave");
        assertEquals(5, box.transform.position.x, "the level is as it was");
        // Now the pad under the start, and then the water.
        editor().change(() -> pad.transform.position.set(2.5f, 0, 6));
        click("Play");
        float highest = 0;
        for (int i = 0; i < 40; i++) {
            walk(0, 1 / 30f);
            if (hero() != null) highest = Math.max(highest, hero().y());
        }
        assertTrue(highest > 2.5f, "thrown to " + highest);
        app.action("leave");
        editor().change(() -> {
            pad.transform.position.set(20, 0, 14);
            water.transform.position.set(2.5f, 0, 6);
        });
        click("Play");
        walk(0, 2);
        assertEquals(1.1f, hero().y(), 0.2f, "it floats with the head out");
        app.input.press("key.b");
        walk(0, 1.5f);
        assertTrue(app.stats().getOrDefault("air", 1f) < 1, "with the head under water");
        app.input.release("key.b");
    }

    @Test
    void spikesMessagesAmbushesAndFallsReachThePlayer() {
        put("message zone", 2.5f, 6);
        editor().change(() -> editor().selected().get(Message.class).text = "Watch out");
        String signal = editor().selected().get(Trigger.class).signal;
        put("spikes", 2.5f, 6);
        put("minion", 9, 6);
        Entity ambush = editor().selected();
        editor().change(() -> ambush.get(Spawner.class).on = signal + ", other");
        click("Play");
        assertNotNull(app.session());
        long before = app.session().client().entities().values().stream().filter(e -> e.type().equals("minion")).count();
        walk(0, 0.05f);
        walk(0, 2);
        assertTrue(app.stats().get("health") < 100);
        assertEquals("Watch out", app.view().message());
        assertTrue(app.session().client().entities().values().stream().filter(e -> e.type().equals("minion")).count() > before);
        app.drawInterface(new Texts());
        app.action("leave");

        // Without a floor the hero falls, and comes back.
        editor().change(() -> {
            for (Entity e : java.util.List.copyOf(editor().scene().entities())) if (e.name.equals("Floor 0")) e.remove();
        });
        click("Play");
        walk(0, 2);
        assertEquals(0f, app.stats().get("health"));
        walk(0, 2.6f);
        assertTrue(app.stats().get("health") > 0);
    }

    @Test
    void aSelectionOnlyRebuildsItsNeighbours() {
        editor().select(editor().scene().entity(10));
        var before = view.still();
        editor().select(editor().scene().entity(11));
        var after = view.still();
        assertEquals(before.size() - 1, after.stream().filter(before::contains).count());
        assertSame(after, view.still());
    }

    @Test
    void aFileWithImpossibleNumbersIsRefused() {
        String scene = "{\"format\":1,\"entities\":[{\"id\":1,\"name\":\"x\",\"position\":[0,0,0],\"rotation\":[0,0,0,1],\"scale\":[1,1,1],\"components\":[{\"type\":\"mover\",\"data\":%s}]}]}";
        assertThrows(IllegalArgumentException.class, () -> Level.serializer().read(scene.formatted("{\"moveX\":3e38,\"moveY\":-3e38}")));
        assertEquals("", Level.serializer().read(scene.formatted("{\"on\":null}")).entity(1).get(dev.deritu.blockgine.logic.Mover.class).on);
    }

    @Test
    void aMessageOfTheStartIsNotLost() {
        editor().change(() -> editor().scene().create("hello").add(new Message()).text = "Welcome");
        click("Play");
        app.frame(0.25f, W, H);
        assertEquals("Welcome", app.view().message());
    }

    @Test
    void ridingAPlatformIsSmooth() {
        Entity platform = put("platform", 2.5f, 6);
        editor().change(() -> platform.get(Mover.class).moveX = 8);
        click("Play");
        assertNotNull(app.session());
        walk(0, 0.5f);
        float from = hero().x(), jump = walk(0, 2.5f);
        assertTrue(hero().x() > from + 3, "carried to " + hero().x());
        assertTrue(jump < 0.25f, "largest jump " + jump);
    }

    @Test
    void severalLevelsAreMadeNamedOpenedAndPlayed() throws Exception {
        editor().change(() -> editor().scene().create("only in the main one"));
        click("Levels");
        click("New level");
        assertTrue(editor().unsaved(), "it asks before losing changes");
        view.key("key.s", true, false);
        click("New level");
        assertEquals(0, editor().scene().all(Spawner.class).stream().filter(s -> s.kind.equals("minion")).count(), "a new level has no enemies");
        assertTrue(frame().at.containsKey("level 2"));

        click(view.find("Level name").x, view.find("Level name").y);
        write("Cueva ñ 1");
        assertTrue(Files.isRegularFile(folder.resolve("project/scenes/Cueva ñ 1.scene.json")));
        assertFalse(Files.exists(folder.resolve("project/scenes/level 2.scene.json")));
        for (String bad : new String[] {"../../x", "a/b", "nul", "", "x".repeat(33), "Dungeon", "end."}) {
            click(view.find("Level name").x, view.find("Level name").y);
            write(bad);
            assertTrue(Files.isRegularFile(folder.resolve("project/scenes/Cueva ñ 1.scene.json")), bad);
        }
        try (var files = Files.list(folder.resolve("project/scenes"))) {
            assertEquals(2, files.count());
        }

        click("Play");
        assertNotNull(app.session(), "a new level can be played as it is");
        for (int i = 0; i < 30; i++) frame();
        assertTrue(app.session().level().entities().stream().noneMatch(e -> e.name.equals("only in the main one")));
        assertTrue(hero().x() < 20, "it starts in the first room");
        app.autoplay();
        for (int i = 0; i < 1500 && app.session().client().stats().getOrDefault("won", 0f) == 0; i++) frame();
        assertEquals(1, app.session().client().stats().get("won"), "and can be won");
        app.action("leave");

        editor().change(() -> editor().scene().create("unsaved"));
        click("Copy level");
        assertTrue(editor().scene().entities().stream().anyMatch(e -> e.name.equals("unsaved")), "the copy takes the changes");
        click("dungeon");
        assertTrue(editor().scene().entities().stream().anyMatch(e -> e.name.equals("only in the main one")));
        click(view.find("Level name").x, view.find("Level name").y);
        write("other");
        assertTrue(frame().at.keySet().stream().anyMatch(t -> t.startsWith("The main level keeps its name")));

        Files.writeString(folder.resolve("project/scenes/broken.scene.json"), "{ no");
        for (int i = 0; i < 50; i++) frame();
        click("broken");
        assertTrue(frame().at.keySet().stream().anyMatch(t -> t.startsWith("Cannot open the level")));
        view.key("key.s", true, false);
        assertEquals("{ no", Files.readString(folder.resolve("project/scenes/broken.scene.json")), "saving still goes to the level on screen");

        click("Cueva ñ 1");
        app.action("editor");
        view = app.editor();
        assertEquals(0, editor().scene().all(Spawner.class).stream().filter(s -> s.kind.equals("minion")).count(), "it opens the last level");
        Files.delete(folder.resolve("project/scenes/Cueva ñ 1.scene.json"));
        app.action("editor");
        view = app.editor();
        assertTrue(editor().scene().entities().stream().anyMatch(e -> e.name.equals("only in the main one")), "without it, the main one");
    }

    @Test
    void anExampleIsTheBeginningOfALevel() {
        click("Levels");
        assertTrue(frame().at.containsKey("Last stand"));
        press("Example >");
        press("Example >");
        assertTrue(frame().at.containsKey("Up the cliff"));
        editor().change(() -> editor().scene().create("unsaved"));
        click("Start from this example");
        assertTrue(editor().scene().entities().stream().anyMatch(e -> e.name.equals("unsaved")), "it asks first");
        click("Start from this example");
        Goal goal = Goal.of(editor().scene());
        assertEquals("Side", goal.view);
        assertTrue(goal.is(Goal.RACE));
        click("Play");
        assertNotNull(app.session());
        for (int i = 0; i < 90; i++) frame();
        assertTrue(frame().at.containsKey("Get to the top of the cliff"), frame().at.keySet().toString());
        assertTrue(frame().at.containsKey("level 2") && frame().at.keySet().stream().noneMatch(text -> text.startsWith("Depth ")), "it is called as in the editor: " + frame().at.keySet());
        assertTrue(app.view().camera.pitch < 0.3f, "from the side");
        app.input().press("key.space");
        boolean jumped = false;
        for (int i = 0; i < 12; i++) {
            frame();
            jumped |= app.session().client().entities().get(app.session().client().player()).y() > 0.8f;
        }
        assertTrue(jumped, "with the key of the jump");
    }

    /** Whoever opens a level sees where it begins, and not a wall from outside. */
    @Test
    void theCameraGoesToTheStartOfTheLevelThatOpens() {
        view.key("key.s", true, false);
        click("Levels");
        away();
        press("New level");
        startIsSeen("a new one");
        for (int i = 0; i < Samples.values().length; i++) {
            away();
            press("Start from this example");
            // It asks before the rules of the game change.
            if (Samples.values()[i].rules() != null) press("Start from this example");
            startIsSeen(Samples.values()[i].title);
            press("Example >");
        }
        away();
        press("level 2");
        startIsSeen("one of the list");
        away();
        press("Original level");
        startIsSeen("the original one");
    }

    private void away() {
        view.camera().target.set(90, 0, -70);
    }

    private void startIsSeen(String which) {
        Vector3f start = Rooms.of(editor().scene()).entrance(0), at = view.camera().project(start, W, H);
        assertNotNull(at, which);
        assertEquals(W / 2f, at.x, 30, which);
        assertEquals(H / 2f, at.y, 30, which);
        Vector3f way = view.camera().position().sub(start, new Vector3f()), from = new Vector3f(start).add(0, 1, 0);
        for (BlockGrid grid : editor().scene().all(BlockGrid.class)) {
            assertNull(new dev.deritu.blockgine.blocks.GridRay().cast(grid.freeze(), new Vector3f(from).sub(grid.entity().worldMatrix().getTranslation(new Vector3f())), new Vector3f(way).sub(0, 1, 0).normalize(), way.length(), false), which + " is behind a wall");
        }
    }

    @Test
    void aLevelOfAnyShapeIsMadeAndWon() {
        click("Levels");
        click("New free level");
        assertEquals(2, Rooms.of(editor().scene()).count());
        editor().select(null);
        for (Area area : editor().scene().all(Area.class)) {
            editor().select(area.entity());
            view.key("key.f", false, false);
            assertTrue(frame().at.containsKey("Room " + area.order), frame().at.keySet().toString());
        }
        editor().select(null);
        Entity room = put("room", 8, -6);
        assertEquals(2, room.get(Area.class).order, "the next one");
        assertTrue(new DepthsEditor(folder, null, new dev.deritu.blockgine.core.Language(), open -> {}, level -> {}, () -> {}).signals(editor().scene()).contains("room 2 cleared"));
        editor().delete();
        click("Play");
        assertNotNull(app.session());
        for (int i = 0; i < 90; i++) frame();
        assertTrue(frame().at.containsKey("Find the next room"));
        assertTrue(frame().at.containsKey("Z X  Turn    C  Zoom    M  Map"));
        assertTrue(frame().drawn > 0, "the map");
        assertTrue(app.key("key.m", false));
        assertEquals(0, frame().drawn);
        assertTrue(app.key("key.m", false));
        float yaw = app.view().camera.yaw, distance = app.view().camera.distance;
        assertTrue(app.key("key.x", false) && app.key("key.c", false));
        assertFalse(app.key("key.w", false), "that is to walk");
        for (int i = 0; i < 40; i++) frame();
        assertEquals(yaw + Math.PI / 4, app.view().camera.yaw, 0.01);
        assertTrue(app.view().camera.distance > distance + 5);
        app.autoplay();
        for (int i = 0; i < 2500 && app.session().client().stats().getOrDefault("won", 0f) == 0; i++) frame();
        assertEquals(1, app.session().client().stats().get("won"));
        app.action("leave");
    }

    /** Rooms come from the doors, so any number of them can be made and won. */
    @Test
    void levelsOfAnySizeCanBeWon() {
        click("Levels");
        for (int rooms : new int[] {1, 2, 8}) {
            editor().select(null);
            frame();
            click(view.find("Rooms").x, view.find("Rooms").y);
            write("" + rooms);
            click("New level");
            assertEquals(rooms, Rooms.of(editor().scene()).count());
            assertEquals(rooms + 1, new DepthsEditor(folder, null, new dev.deritu.blockgine.core.Language(), open -> {}, level -> {}, () -> {}).signals(editor().scene()).size());
            if (rooms == 8) {
                Entity minion = put("minion", 10, 8);
                editor().change(() -> minion.transform.position.x = 50);
                put("start", 8, 10);
            }
            click("Play");
            assertNotNull(app.session(), rooms + " rooms");
            for (int i = 0; i < 30; i++) frame();
            if (rooms == 8) assertEquals(8, hero().x(), 1, "the start says where");
            app.autoplay();
            for (int i = 0; i < 2500 && app.session().client().stats().getOrDefault("won", 0f) == 0; i++) frame();
            assertEquals(1, app.session().client().stats().get("won"), rooms + " rooms");
            app.action("leave");
        }
        editor().select(null);
        frame();
        click(view.find("Rooms").x, view.find("Rooms").y);
        write("21");
        assertTrue(frame().at.keySet().stream().anyMatch(t -> t.startsWith("Not a valid value")));
    }

    @Test
    void roomsFollowTheDoorsWhereverTheyAre() {
        dev.deritu.blockgine.scene.Scene scene = new dev.deritu.blockgine.scene.Scene();
        for (float x : new float[] {30, -10, 5}) {
            Entity door = scene.create("door");
            door.transform.position.set(x, 0, x);
            door.add(new Spawner("door"));
        }
        Rooms rooms = Rooms.of(scene);
        assertEquals(4, rooms.count());
        assertEquals(new Vector3f(-12.5f, 0, -10), rooms.entrance(0), "before the first door");
        assertEquals(new Vector3f(7.5f, 0, 5), rooms.entrance(2));
        assertEquals(java.util.List.of(0, 1, 2, 3), java.util.stream.Stream.of(-11f, -10f, 29f, 30f).map(x -> rooms.at(x, 0, 0)).toList());
        scene.create("near").add(new Spawner("door")).entity().transform.position.set(31, 0, 0);
        assertThrows(IllegalArgumentException.class, () -> Rooms.of(scene));
    }

    @Test
    void levelsArePlayedOneAfterAnotherFromTheMenu() {
        app.action("leave");
        click("Levels");
        for (int i = 0; i < 2; i++) {
            editor().select(null);
            frame();
            click(view.find("Rooms").x, view.find("Rooms").y);
            write("1");
            click("New level");
        }
        click("Exit");
        assertTrue(app.inMenu());
        app.action("levels");
        assertTrue(app.choosing());
        assertTrue(frame().at.containsKey("level 2"), "the original dungeon has no file");
        assertFalse(frame().at.containsKey("Scene editor"));
        app.key("key.down", false);
        assertTrue(frame().at.containsKey("level 3"));
        app.key("key.up", false);
        app.action("level play");
        win();
        assertTrue(frame().at.containsKey("Next level"));
        int coins = (int) (float) app.session().client().stats().get("coins");
        app.action("leave");
        // The win counts although the player left.
        app.action("levels back");
        app.action("levels");
        assertTrue(frame().at.containsKey("level 3") && frame().at.containsKey("Continue"));
        // A new game in another level does not lose the one that waits here.
        app.key("key.up", false);
        app.action("level play");
        for (int i = 0; i < 30; i++) frame();
        app.action("leave");
        app.key("key.down", false);
        app.action("level continue");
        for (int i = 0; i < 30; i++) frame();
        assertEquals(coins, app.session().client().stats().get("coins"));
        win();
        assertFalse(frame().at.containsKey("Next level"), "it was the last one");
        app.action("leave");
        app.key("key.up", false);
        assertTrue(frame().at.keySet().stream().anyMatch(t -> t.startsWith("Level 1 of 2  -  Best time")));
        assertTrue(app.back() && !app.choosing() && !app.back());
    }

    private void win() {
        assertNotNull(app.session());
        for (int i = 0; i < 30; i++) frame();
        app.autoplay();
        for (int i = 0; i < 2500 && app.session().client().stats().getOrDefault("won", 0f) == 0; i++) frame();
        assertEquals(1, app.session().client().stats().get("won"));
        for (int i = 0; i < 5; i++) frame();
    }

    @Test
    void anObjectHangsFromAnotherWithoutMoving() {
        Entity potion = put("potion.obj", 6, 8), carousel = put("carousel", 12, 8);
        assertEquals(3, editor().scene().entities().stream().filter(e -> e.parent() == carousel).count());
        editor().change(() -> carousel.transform.yaw(1));
        editor().select(potion);
        Vector3f before = SceneEditor.position(potion);
        frame();
        click(view.find("Hangs from").x, view.find("Hangs from").y);
        write("#" + carousel.id());
        assertSame(carousel, potion.parent());
        assertEquals(0, SceneEditor.position(potion).distance(before), 1e-4f);
        editor().select(carousel);
        frame();
        click(view.find("Hangs from").x, view.find("Hangs from").y);
        write("#" + potion.id());
        assertNull(carousel.parent(), "never in a circle");
        editor().select(potion);
        frame();
        click(view.find("Hangs from").x, view.find("Hangs from").y);
        write("");
        assertNull(potion.parent());
        assertEquals(0, SceneEditor.position(potion).distance(before), 1e-4f);
    }

    /** The scenes that people saved before say the room of each thing. */
    @Test
    void scenesOfTheVersionBeforeStillLoad() {
        String old = Level.serializer().write(Level.build()).replace("\"kind\"", "\"room\": 3, \"kind\"").replaceAll(",?\\s*\"followTurn\": *false", "");
        assertFalse(old.contains("followTurn"));
        assertEquals(Level.serializer().write(Level.build()), Level.serializer().write(Level.serializer().read(old)));
    }

    @Test
    void aGuestReceivesTheSceneAndTheModelsOfTheHost() throws Exception {
        editor().change(() -> {
            Entity entity = editor().scene().create("mine");
            entity.transform.position.set(5, 0, 5);
            entity.add(new ModelRenderer("project:models/potion.obj"));
        });
        view.key("key.s", true, false);
        AssetDatabase project = DepthsAssets.open(folder.resolve("project"));
        try (DepthsSession host = DepthsSession.host(project, "Ana", new Progress(), p -> {}, InetAddress.getLoopbackAddress(), 0);
                DepthsSession guest = DepthsSession.join(DepthsAssets.open(), TcpConnection.connect(host.invitation(), PlayerKey.random(), 2000), "Leo", "",
                        new AssetCache(folder.resolve("guest")))) {
            long limit = System.currentTimeMillis() + 5000;
            while (guest.client().phase() != GameClient.Phase.PLAYING && System.currentTimeMillis() < limit) {
                host.update(0.034f, () -> {});
                guest.update(0.034f, () -> {});
                Thread.sleep(2);
            }
            assertEquals(GameClient.Phase.PLAYING, guest.client().phase());
            assertTrue(guest.level().entities().stream().anyMatch(e -> e.name.equals("mine")));
            assertTrue(new DepthsView(guest.assets(), guest.level(), (n, v, p, q) -> {}).still().getFirst().batches().size() > 0);
        }
    }

    private Entity pillar(String name, float x, float z) {
        Entity entity = editor().scene().create(name);
        entity.transform.position.set(x, 0, z);
        entity.add(new ModelRenderer()).model = editor().scene().all(ModelRenderer.class).getFirst().model;
        return entity;
    }

    @Test
    void severalObjectsMoveTurnCopyGroupAndGoTogether() {
        Entity[] made = new Entity[3];
        editor().change(() -> {
            made[0] = pillar("one", 4, 4);
            made[1] = pillar("two", 6, 4);
            made[2] = pillar("child", 6, 5);
        });
        int count = editor().scene().entities().size();
        SceneEditor.hang(made[2], made[1]);
        editor().selectAll(java.util.List.of(made[2], made[1], made[0]));
        assertEquals(2, editor().roots().size(), "the child goes with its parent");
        assertTrue(frame().at.containsKey("3 selected"));
        editor().turn((float) Math.PI / 2);
        assertEquals(4, SceneEditor.position(made[1]).x, 1e-3, "around the last one");
        assertEquals(2, SceneEditor.position(made[1]).z, 1e-3);
        assertEquals(5, SceneEditor.position(made[2]).x, 1e-3);
        view.key("key.d", true, false);
        assertEquals(count + 3, editor().scene().entities().size());
        assertEquals(2, editor().selection().size(), "the copies are selected");
        view.key("key.delete", false, false);
        assertEquals(count, editor().scene().entities().size());
        view.key("key.z", true, false);
        assertEquals(2, editor().selection().size(), "undo brings the selection back");
        Vector3f before = SceneEditor.position(editor().selection().getFirst());
        view.key("key.g", true, false);
        Entity group = editor().selected();
        assertEquals("group", group.name);
        assertEquals(2, editor().scene().entities().stream().filter(e -> e.parent() == group).count());
        assertEquals(0, before.distance(SceneEditor.position(editor().scene().entities().stream().filter(e -> e.parent() == group).findFirst().orElseThrow())), 1e-3);
    }

    @Test
    void shiftSelectsSeveralAndDraggingMovesThemAll() {
        Entity[] made = new Entity[2];
        editor().change(() -> {
            made[0] = editor().scene().create("a");
            made[0].transform.position.set(4, 0, 6);
            made[0].add(new Message());
            made[1] = editor().scene().create("b");
            made[1].transform.position.set(6, 0, 6);
            made[1].add(new Message());
        });
        frame();
        editor().select(made[0]);
        view.press(2, false);
        view.release(2);
        float[] on = new float[4];
        for (int i = 0; i < 2; i++) {
            Vector3f p = view.camera().project(SceneEditor.position(made[i]), W, H);
            on[i * 2] = p.x;
            on[i * 2 + 1] = p.y;
        }
        view.pointer(Math.min(on[0], on[2]) - 30, Math.min(on[1], on[3]) - 60);
        view.press(0, true);
        view.pointer(Math.max(on[0], on[2]) + 30, Math.max(on[1], on[3]) + 60);
        frame();
        view.release(0);
        assertTrue(editor().selection().contains(made[0]) && editor().selection().contains(made[1]), "rectangle: " + editor().selection().size());
        editor().selectAll(java.util.List.of(made[0], made[1]));
        frame();
        Vector3f tip = view.camera().project(new Vector3f(6 + view.camera().distance * 0.08f, 0, 6), W, H);
        Vector3f to = view.camera().project(new Vector3f(8 + view.camera().distance * 0.08f, 0, 6), W, H);
        view.pointer(tip.x, tip.y);
        view.press(0, false);
        view.pointer(to.x, to.y);
        frame();
        view.key("key.z", true, false);
        frame();
        assertSame(made[1], editor().selected(), "no undo in the middle of a drag");
        view.release(0);
        float moved = SceneEditor.position(made[1]).x - 6;
        assertTrue(moved > 0.5f, "moved " + moved);
        assertEquals(moved, SceneEditor.position(made[0]).x - 4, 1e-3);
        view.key("key.z", true, false);
        assertEquals(2, editor().selection().size());
        assertEquals(6, SceneEditor.position(editor().selected()).x, 1e-3);
    }

    @Test
    void tooManyEffectsGiveAMessage() {
        editor().change(() -> {
            for (int i = 0; i < 501; i++) editor().scene().create("e" + i).add(new dev.deritu.blockgine.logic.ParticleEmitter());
        });
        assertTrue(frame().at.keySet().stream().anyMatch(text -> text.contains("500 effects")));
        click("Play");
        for (int i = 0; i < 40; i++) frame();
        assertNull(app.session(), "a level that cannot start");
        view.key("key.z", true, false);
        frame();
    }

    @Test
    void theNewPiecesAreEffects() {
        for (String piece : new String[] {"embers", "magic dust", "fountain", "fire sound", "sound on signal"}) {
            var box = view.find("Search");
            click(box.x, box.y);
            for (int i = 0; i < 20; i++) view.key("key.backspace", false, false);
            view.typed(piece);
            click("+ " + piece);
            Vector3f p = view.camera().project(new Vector3f(6, 0, 6), W, H);
            click(p.x, p.y);
            assertNotNull(editor().selected(), piece);
            assertTrue(editor().selected().get(dev.deritu.blockgine.logic.ParticleEmitter.class) != null || editor().selected().get(dev.deritu.blockgine.logic.SoundEmitter.class) != null, piece);
        }
        for (int i = 0; i < 20; i++) frame();
    }

    private Entity place(String item, float x, float z) {
        var box = view.find("Search");
        click(box.x, box.y);
        for (int i = 0; i < 40; i++) view.key("key.backspace", false, false);
        view.typed(item);
        click("+ " + item);
        Vector3f p = view.camera().project(new Vector3f(x, 0, z), W, H);
        click(p.x, p.y);
        return editor().selected();
    }

    @Test
    void copiesTravelToAnotherLevelAndKeepTheirSignalsApart() {
        Entity button = place("button", 5, 6);
        String signal = button.get(Trigger.class).signal;
        Entity gate = place("gate", 7, 6);
        assertEquals(signal, gate.get(Mover.class).on);
        editor().selectAll(java.util.List.of(button, gate));
        view.key("key.c", true, false);
        view.key("key.v", true, false);
        frame();
        Vector3f p = view.camera().project(new Vector3f(6, 0, 9), W, H);
        click(p.x, p.y);
        Entity group = editor().selected();
        var children = editor().scene().entities().stream().filter(e -> e.parent() == group).toList();
        assertEquals(2, children.size());
        String copy = children.get(0).get(Trigger.class).signal;
        assertNotEquals(signal, copy);
        assertEquals(copy, children.get(0).get(Mover.class).on);
        assertEquals(copy, children.get(1).get(Mover.class).on);
        assertEquals(2, SceneEditor.position(children.get(1)).x - SceneEditor.position(children.get(0)).x, 1e-3);
        assertEquals(signal, button.get(Trigger.class).signal, "the first pair stays as it was");
        view.key("key.z", true, false);
        // The copy of only one of them still talks with what is outside.
        editor().select(editor().scene().entity(gate.id()));
        view.key("key.c", true, false);
        view.key("key.v", true, false);
        click(p.x, p.y);
        assertEquals(signal, editor().selected().get(Mover.class).on);
        view.key("key.s", true, false);
        editor().select(null);
        click("Levels");
        click("New level");
        view.key("key.v", true, false);
        frame();
        click(p.x, p.y);
        assertEquals("gate", editor().selected().name);
        assertTrue(Files.isRegularFile(folder.resolve("project/scenes/level 2.scene.json")));
    }

    @Test
    void piecesAreKeptForEveryLevel() throws Exception {
        Entity pad = place("teleporter", 5, 6);
        Entity other = pad.get(dev.deritu.blockgine.logic.Teleporter.class).target();
        assertEquals(9, SceneEditor.position(other).x, 1e-3);
        assertSame(pad, other.get(dev.deritu.blockgine.logic.Teleporter.class).target());
        pad.name = "../bad:name?";
        editor().selectAll(java.util.List.of(pad, other));
        frame();
        click("Save as piece");
        editor().select(pad);
        Path pieces = folder.resolve("project/pieces");
        assertTrue(Files.isRegularFile(pieces.resolve("piece.piece.json")));
        Files.writeString(pieces.resolve("broken.piece.json"), "{\"format\":1,\"entities\":[]}");
        Files.writeString(pieces.resolve("worse.piece.json"), "no");
        for (int i = 0; i < 80; i++) frame();
        for (String damaged : new String[] {"broken", "worse"}) {
            var box = view.find("Search");
            click(box.x, box.y);
            for (int i = 0; i < 40; i++) view.key("key.backspace", false, false);
            view.typed(damaged);
            assertFalse(frame().at.containsKey("+ " + damaged));
        }
        Entity placed = place("piece", 6, 9);
        assertEquals("piece", placed.name);
        assertEquals(2, editor().scene().entities().stream().filter(e -> e.parent() == placed).count());
        view.key("key.z", true, false);
        assertNull(editor().scene().entity(placed.id()));
    }

    @Test
    void namesOfPiecesNeverLeaveTheirFolder() throws Exception {
        var host = new DepthsEditor(folder.resolve("other"), null, new dev.deritu.blockgine.core.Language(), open -> {}, level -> {}, () -> {});
        assertEquals("bad name", host.keep("../bad:name?", "{}").replaceAll(" +", " "));
        assertEquals("piece", host.keep("...", "{}"));
        assertEquals("piece 2", host.keep("con", "{}"));
        assertEquals("piece 3", host.keep("piece", "{}"));
        try (var files = Files.list(folder.resolve("other/pieces"))) {
            assertEquals(4, files.count());
        }
    }

    private boolean shows(String text) {
        return frame().at.keySet().stream().anyMatch(t -> t.startsWith(text));
    }

    /** Each game has its own levels, models and saves, and can go to another computer as a file. */
    @Test
    void severalGamesLiveApartAndCanBeShared() throws Exception {
        click("Exit");
        app.action("games");
        assertTrue(app.choosing() && !app.naming() && shows("Game 1 of 1  -  0 levels") && !app.menu().offers("game delete"));
        app.action("game share");
        assertTrue(shows("Save a level"));
        app.action("game create");
        assertTrue(app.naming() && shows("Save name") && !shows("Share"));
        app.gameName("Bad/name");
        app.action("game name save");
        assertTrue(app.naming() && shows("Names have"));
        app.gameName(" Castle ");
        app.action("game name save");
        assertTrue(!app.naming() && shows("Castle") && shows("Game 2 of 2  -  1 level"));

        app.action("editor");
        view = app.editor();
        assertFalse(shows("potion.obj"), "the models are of the other game");
        editor().change(() -> editor().scene().create("only here").add(new BlockGrid()).set(3, -40, 8, "minecraft:oak_log[axis=x]"));
        view.key("key.s", true, false);
        click("Exit");
        assertTrue(app.choosing() && shows("Castle"), "it comes back to the games");
        app.action("levels");
        app.action("level play");
        win();
        app.action("leave");
        assertTrue(shows("Level 1 of 1  -  Best time"));
        assertTrue(app.back() && shows("Castle"));

        app.action("game share");
        Path file = folder.resolve("shared/Castle.mygame");
        assertTrue(Files.isRegularFile(file) && shows("Saved in the folder"));
        app.drop(List.of(file));
        assertTrue(shows("Installed Castle 2") && shows("Game 3 of 3"));
        app.action("levels");
        assertFalse(shows("Level 1 of 1  -  Best time"), "saves do not travel");
        app.action("levels back");
        app.action("editor");
        view = app.editor();
        assertEquals("minecraft:oak_log[axis=x]", editor().scene().all(BlockGrid.class).getFirst().get(3, -40, 8));
        app.drop(List.of(file));
        assertTrue(shows("Close the editor"));
        view.key("key.s", true, false);
        click("Exit");

        app.action("game delete");
        assertTrue(shows("Press Delete again"));
        app.key("key.up", false);
        app.key("key.down", false);
        app.action("game delete");
        assertTrue(shows("Press Delete again"), "another button forgets the first press");
        app.action("game delete");
        assertTrue(shows("Castle 2 is now") && shows("My game") && shows("Game 1 of 2"));
        assertTrue(Files.isDirectory(folder.resolve("deleted/castle-2")));
        Files.writeString(folder.resolve("x.mygame"), "no");
        app.drop(List.of(folder.resolve("x.mygame")));
        assertTrue(shows("The file is damaged"));
        app.drop(List.of(folder.resolve("a.zip")));
        assertTrue(shows("Only .mygame files"));
        app.drop(List.of(folder.getRoot(), folder.resolve("x.mygame"), file));
        assertTrue(shows("Only .mygame files can be installed  -  Installed Castle 2"), "what failed does not hide what worked");
        app.action("game delete");
        app.action("game delete");
        for (int i = 0; i < 6; i++) app.action("language");
        app.action("language");
        assertTrue(shows("Game 1 of 2"));
        app.action("language");
        assertFalse(shows("Game 1 of 2") || shows("My game"), "the language changes at once");
        for (int i = 0; i < 6; i++) app.action("language");
        app.key("key.down", false);
        try (DepthsApp again = new DepthsApp(DepthsAssets.open(), (name, volume, pitch, pan) -> {}, folder, "Ana", "en_us", () -> {})) {
            app = again;
            app.action("games");
            assertTrue(shows("Castle"), "it remembers the game");
            assertTrue(app.back() && !app.choosing());
        }
    }

    /** One room without an altar, lost after two seconds and won in a zone to the right. */
    private void levelWithAGoal() {
        app.action("leave");
        click("Levels");
        editor().select(null);
        frame();
        click(view.find("Rooms").x, view.find("Rooms").y);
        write("1");
        click("New level");
        Entity zone = put("message zone", 9, 6);
        String arrived = zone.get(Trigger.class).signal;
        Entity timer = put("timer", 5, 9);
        editor().change(() -> timer.get(dev.deritu.blockgine.logic.Timer.class).every = 2);
        Entity goal = put("goal", 5, 3);
        editor().change(() -> {
            for (Entity e : List.copyOf(editor().scene().entities())) if (e.name.equals("altar")) e.remove();
            Goal values = goal.get(Goal.class);
            values.win = arrived;
            values.lose = timer.get(dev.deritu.blockgine.logic.Timer.class).signal;
            values.text = "Reach the light";
            values.lives = 3;
            values.coins = 12;
        });
        editor().select(null);
    }

    @Test
    void aGoalIsLostTriedAgainAndWonFromTheEditor() {
        levelWithAGoal();
        click("Play");
        assertNotNull(app.session(), "it needs no altar");
        walk(0, 0.5f);
        Texts texts = frame();
        assertTrue(texts.at.containsKey("Reach the light") && texts.at.containsKey("Lives left: 3"));
        assertEquals(12, app.stats().get("coins"));
        walk(0, 2.5f);
        texts = frame();
        assertTrue(texts.at.containsKey("Defeat") && texts.at.containsKey("Try again") && texts.at.containsKey("Leave"));
        assertFalse(texts.at.containsKey("Reach the light"));
        float[] again = texts.at.get("Try again");
        assertTrue(app.click(again[0], again[1]));
        walk(0, 0.3f);
        assertEquals(0, app.stats().get("lost"));
        assertFalse(frame().at.containsKey("Defeat"));
        app.view().camera.yaw = 0;
        walk(1, 1.5f);
        assertEquals(1, app.stats().get("won"));
        assertTrue(frame().at.containsKey("Level complete"));
        float x = hero().x();
        walk(1, 1);
        assertEquals(x, hero().x(), 0.01f, "the hero rests after the end");
        app.action("retry");
        assertEquals(1, app.stats().get("won"), "only a defeat can be tried again");
        assertTrue(app.back());
        assertSame(view, app.editor());
        click("Play");
        walk(0, 3);
        assertEquals(1, app.stats().get("lost"));
        assertTrue(app.back());
        assertSame(view, app.editor(), "escape leaves after a defeat");
    }

    @Test
    void aLevelOfTheMenuIsTriedAgainFromItsBeginning() {
        levelWithAGoal();
        view.key("key.s", true, false);
        click("Exit");
        app.action("levels");
        assertTrue(frame().at.containsKey("level 2"));
        app.action("level play");
        walk(0, 3);
        assertEquals(1, app.stats().get("lost"));
        app.action("leave");
        app.action("levels back");
        app.action("levels");
        app.action("level continue");
        walk(0, 0.5f);
        assertEquals(0, app.stats().get("lost"), "the save is not stuck in the defeat");
        assertEquals(12, app.stats().get("coins"));
        walk(0, 2.5f);
        app.action("retry");
        walk(0, 0.3f);
        assertEquals(0, app.stats().get("lost"));
        assertEquals(12, app.stats().get("coins"));
        app.view().camera.yaw = 0;
        walk(1, 1.5f);
        assertEquals(1, app.stats().get("won"));
        app.action("leave");
        app.action("levels back");
        app.action("levels");
        assertTrue(frame().at.keySet().stream().anyMatch(t -> t.contains("Best time")));
    }

    /** A goal with a kind: its counter, the try again, the end and its record in the list of levels. */
    @Test
    void aTimedGoalIsCountedAndKeepsTheFewestFalls() {
        levelWithAGoal();
        Goal goal = editor().scene().all(Goal.class).getFirst();
        editor().change(() -> {
            goal.win = goal.lose = "";
            goal.text = "";
            goal.kind = "Race";
            goal.seconds = 2;
        });
        Entity point = put("checkpoint", 9, 8);
        assertEquals(1, point.get(Checkpoint.class).order);
        editor().change(() -> point.get(Checkpoint.class).depth = 12);
        view.key("key.s", true, false);
        click("Exit");
        app.action("levels");
        app.action("level play");
        walk(0, 0.3f);
        Texts texts = frame();
        assertTrue(texts.at.containsKey("Go through all the checkpoints") && texts.at.containsKey("0:02  -  Checkpoint 0 of 1"), texts.at.keySet().toString());
        walk(0, 2.5f);
        texts = frame();
        assertTrue(texts.at.containsKey("Defeat") && texts.at.containsKey("The time ran out"), texts.at.keySet().toString());
        app.action("retry");
        walk(0, 0.2f);
        assertEquals(0, app.stats().get("lost"));
        app.view().camera.yaw = 0;
        walk(1, 1.5f);
        assertEquals(1, app.stats().get("won"));
        assertTrue(frame().at.containsKey("Level complete"));
        app.action("leave");
        app.action("levels back");
        app.action("editor");
        view = app.editor();
        editor().change(() -> {
            Goal same = editor().scene().all(Goal.class).getFirst();
            same.kind = "Survive";
            same.seconds = 1;
        });
        view.key("key.s", true, false);
        click("Exit");
        app.action("levels");
        app.action("level play");
        walk(0, 1.5f);
        assertEquals(1, app.stats().get("won"));
        assertTrue(frame().at.keySet().stream().anyMatch(t -> t.contains("Fewest falls 0")), frame().at.keySet().toString());
        app.action("leave");
        app.action("levels back");
        app.action("levels");
        assertTrue(frame().at.keySet().stream().anyMatch(t -> t.contains("Fewest falls 0")), frame().at.keySet().toString());
    }

    @Test
    void theGuestSeesHowTheMatchEnds() throws Exception {
        levelWithAGoal();
        view.key("key.s", true, false);
        AssetDatabase project = DepthsAssets.open(folder.resolve("project"), () -> "level 2", new dev.deritu.blockgine.plugin.Extensions());
        for (String end : new String[] {"lost", "won"}) {
            try (DepthsSession host = DepthsSession.host(project, "Ana", Goal.start(DepthsAssets.level(project)), p -> {}, InetAddress.getLoopbackAddress(), 0);
                    DepthsSession guest = DepthsSession.join(DepthsAssets.open(), TcpConnection.connect(host.invitation(), PlayerKey.random(), 2000), "Leo", "",
                            new AssetCache(folder.resolve("guest")))) {
                long limit = System.currentTimeMillis() + 10_000;
                while (guest.client().stats().getOrDefault(end, 0f) == 0 && System.currentTimeMillis() < limit) {
                    host.update(0.034f, () -> host.client().input(end.equals("won") ? 1 : 0, 0, 0, 0));
                    guest.update(0.034f, () -> {});
                    Thread.sleep(2);
                }
                assertEquals(1, guest.client().stats().get(end), end);
                assertEquals("Reach the light", guest.goal().text);
                if (end.equals("lost")) host.close("The host started the level again. Reconnect to play");
                while (end.equals("lost") && guest.client().phase() != GameClient.Phase.CLOSED && System.currentTimeMillis() < limit) {
                    guest.update(0.034f, () -> {});
                    Thread.sleep(2);
                }
                if (end.equals("lost")) assertEquals("The host started the level again. Reconnect to play", guest.client().closeReason());
            }
        }
    }

    /** Looks for a button of the inspector, which may be further down. */
    private void inspect(String button) {
        reach(button);
        click(button);
    }

    /** An arrow on the line of a field, because others may have them too. */
    private void step(String field, String arrow) {
        reach(field);
        Texts texts = frame();
        click(texts.at.get(arrow)[0], texts.at.get(field)[1]);
    }

    private void reach(String button) {
        view.pointer(W - 20, H / 2);
        for (int i = 0; i < 60; i++) view.scroll(1);
        for (int i = 0; i < 200 && !frame().at.containsKey(button); i++) {
            view.pointer(W - 20, H / 2);
            view.scroll(-1);
        }
    }

    @Test
    void theEnemiesAndItemsOfThePaletteAreReady() {
        for (String piece : List.of("little golem", "mimic", "living crystal", "key", "healing flask", "pile of coins")) {
            Entity made = put(piece, 14, 6);
            Foe foe = made.get(Foe.class);
            assertTrue(foe != null || made.get(Pickup.class) != null, piece);
            assertNotNull(made.get(ModelRenderer.class), piece);
            var host = new DepthsEditor(folder.resolve("project"), null, new dev.deritu.blockgine.core.Language(), open -> {}, level -> {}, () -> {});
            List<String> wrong = host.problems(editor().scene()).stream().map(problem -> problem.text()).toList();
            assertEquals(piece.equals("key") ? List.of("It sends {0}, and nobody waits for it") : List.of(), wrong, piece);
            editor().delete();
            editor().select(null);
            if (foe == null) continue;
            // The numbers agree with what is seen.
            Foe fresh = new Foe();
            host.added(made, fresh);
            assertEquals(fresh.height, foe.height, 0.35f, piece);
            assertEquals(new java.util.ArrayList<>(List.of(foe.idle, foe.run, foe.death)), List.of(fresh.idle, fresh.run, fresh.death), piece);
        }
        // The key that was just put is most likely the one of the gate.
        put("mimic", 10, 6);
        Entity key = put("key", 12, 6), gate = put("gate", 14, 6);
        assertEquals("key " + key.id(), key.get(Pickup.class).signal);
        assertEquals(key.get(Pickup.class).signal, gate.get(Mover.class).on);
    }

    @Test
    void anyModelBecomesAnEnemyOrAnItem() {
        Entity potion = put("potion.obj", 14, 6);
        editor().change(() -> potion.transform.scale.set(4));
        inspect("+ Enemy");
        Foe foe = editor().selected().get(Foe.class);
        assertEquals(2.2f, foe.height, 0.01f, "the size that it has in the level");
        assertEquals(1.7f, foe.width, 0.05f);
        assertEquals("", foe.idle, "it has no clips");
        assertFalse(frame().at.containsKey(">"), "nothing to choose");
        editor().undo();
        assertNull(editor().scene().entity(potion.id()).get(Foe.class));
        editor().select(editor().scene().entity(potion.id()));
        inspect("+ Item");
        assertEquals(1.6f, editor().selected().get(Pickup.class).radius, 0.05f);

        Entity knight = put("hero.mob", 14, 8);
        inspect("+ Enemy");
        Foe armed = editor().selected().get(Foe.class);
        assertEquals("idle", armed.idle);
        assertEquals("run", armed.run);
        assertEquals("attack", armed.attack);
        assertEquals("death", armed.death);
        assertTrue(armed.width < 1.5f, "without its open arms: " + armed.width);
        step("Idle", ">");
        assertNotEquals("idle", knight.get(Foe.class).idle);
        step("Idle", "<");
        assertEquals("idle", knight.get(Foe.class).idle);
        step("Idle", "<");
        assertEquals("", knight.get(Foe.class).idle, "or none");
        editor().undo();
        assertEquals("idle", editor().scene().entity(knight.id()).get(Foe.class).idle);
    }

    @Test
    void theAnimationOfAPieceIsChosenFromItsModel() {
        Entity altar = put("altar.blocks", 14, 6);
        var clips = DepthsAssets.open().model(DepthsAssets.id("models/altar.blocks")).clips;
        inspect(">");
        assertEquals(clips.getFirst().name(), altar.get(ModelRenderer.class).animation);
        inspect("<");
        inspect("<");
        assertEquals(clips.getLast().name(), altar.get(ModelRenderer.class).animation);
    }

    @Test
    void theKeyOfThePaletteOpensItsGateAndTheEnemiesAreThere() {
        List<Entity> foes = List.of(put("little golem", 14, 3), put("mimic", 14, 6), put("living crystal", 14, 9));
        Entity key = put("key", 5, 6);
        put("gate", 9, 6);
        click("Play");
        assertNotNull(app.session());
        walk(0, 0.5f);
        var entities = app.session().client().entities().values();
        for (Entity foe : foes) assertTrue(entities.stream().anyMatch(e -> e.type().equals(Foe.TYPE + foe.id())), foe.name);
        assertTrue(entities.stream().anyMatch(e -> e.type().equals(Pickup.TYPE + key.id())));
        assertEquals("solid", part(0).animation());
        app.view().camera.yaw = 0;
        walk(1, 1);
        walk(0, 2.5f);
        assertTrue(app.session().client().entities().values().stream().noneMatch(e -> e.type().equals(Pickup.TYPE + key.id())), "taken");
        assertEquals(-4.2f, part(0).y(), 0.001f);
        // Long enough for them to walk, attack and shoot.
        for (int i = 0; i < 200; i++) frame();
    }

    // ---- Scripts ----

    private void keys(String... keys) {
        for (String key : keys) view.key("key." + key, false, false);
    }

    private void control(String key) {
        view.key("key." + key, true, false);
    }

    @Test
    void aScriptIsWrittenInItsOwnPlace() {
        String[] board = {""};
        app.clipboard(() -> board[0], text -> board[0] = text);
        app.action("editor");
        view = app.editor();
        view.camera().target.set(10, 0, 8);
        Entity rules = put("script", 14, 6);
        Script script = rules.get(Script.class);
        assertEquals(Script.EXAMPLE, script.text);
        click("Edit script");
        assertTrue(shows("Script of " + rules.name));
        assertTrue(shows("Line 1, letter 1"));
        control("a");
        view.typed("on start");
        keys("enter");
        view.typed("show(1 +)");
        assertNotNull(frame().starting("Line 2: A value is missing before )"));
        assertNull(frame().at.get("Delete"), "nobody sees what it would delete");
        assertEquals(Script.EXAMPLE, script.text, "it is one step, at the end");
        keys("left", "backspace", "backspace", "end", "enter", "backspace");
        view.typed("end");
        assertNotNull(frame().starting("Line 3, letter 4"));
        // The keys of the editor are letters here, and it can be undone alone.
        view.typed("g");
        control("z");
        control("z");
        view.key("key.z", true, true);
        view.key("key.up", false, true);
        control("c");
        assertEquals("how(1)\nend", board[0]);
        keys("escape");
        assertEquals("on start\n  show(1)\nend", script.text);
        assertTrue(shows("Edit script"));
        editor().undo();
        assertEquals(Script.EXAMPLE, editor().scene().entity(rules.id()).get(Script.class).text);

        // What is not finished is saved and played too, and choosing another object does not lose it.
        click("Edit script");
        control("a");
        board[0] = "on start\r\n\tsend \"x\"\r\nend";
        control("v");
        assertNotNull(frame().at.get("Save *"));
        control("s");
        assertFalse(editor().unsaved());
        assertEquals("on start\n  send \"x\"\nend", editor().scene().entity(rules.id()).get(Script.class).text);
        view.typed("\n# more");
        click("Play");
        assertNotNull(app.session());
    }

    @Test
    void aMistakeInTheMatchIsThereAfterwards() {
        Entity rules = put("script", 14, 6);
        editor().change(() -> rules.get(Script.class).text = "on start\n  show(nobody())\nend\nfunction nobody()\n  return players()[9]\nend");
        click("Play");
        for (int i = 0; i < 40; i++) frame();
        String said = "The script of " + rules.name + " stopped at line 5: There is no number 9 in it, only 1";
        assertEquals(said, app.view().message());
        app.action("leave");
        assertTrue(shows(said), "and in the editor");
        editor().select(editor().scene().entity(rules.id()));
        click("Edit script");
        assertTrue(shows(said), "while it is read");
        for (int i = 0; i < 200; i++) frame();
        assertTrue(shows("Line 1, letter 1"), "it is well written");
    }

    @Test
    void signalsOfAScriptGoWithItsCopies() {
        Entity button = put("button", 14, 6), rules = put("script", 16, 6);
        String signal = button.get(Trigger.class).signal;
        editor().change(() -> rules.get(Script.class).text = "on signal \"" + signal + "\"\n  show(\"" + signal + "\")\n  send \"done\"\nend");
        editor().select(button);
        editor().toggle(rules);
        String piece = editor().pack();
        editor().change(() -> SceneEditor.unpack(Level.serializer(), Level.serializer().read(piece), editor().scene().create("copy")));
        Script copy = editor().scene().all(Script.class).stream().filter(one -> one.entity().id() != rules.id()).findFirst().orElseThrow();
        Trigger other = editor().scene().all(Trigger.class).stream().filter(one -> one.entity().id() != button.id() && one.signal.startsWith("button")).findFirst().orElseThrow();
        assertNotEquals(signal, other.signal);
        assertEquals(List.of(other.signal.toLowerCase()), copy.hears());
        assertTrue(copy.text.contains("show(\"" + signal + "\")"), "a text for the players is no signal");
    }

    // ---- Scenes ----

    private Cutscene scene(Entity entity) {
        return editor().scene().entity(entity.id()).get(Cutscene.class);
    }

    private void drag(String step, float pixels) {
        frame();
        Vector3f at = view.find(step);
        view.pointer(at.x, at.y);
        view.press(0, false);
        view.pointer(at.x + pixels / 2, at.y);
        view.pointer(at.x + pixels, at.y);
        view.release(0);
    }

    private void set(String field, String value) {
        frame();
        Vector3f at = view.find(field);
        click(at.x, at.y);
        write(value);
    }

    /** Where the camera would be with the numbers of a step. */
    private static Vector3f eye(Cutscene scene, int step) {
        Cutscene.Step at = scene.steps.get(step);
        return scene.entity().worldMatrix().transformPosition(new Vector3f(at.x, at.y, at.z));
    }

    @Test
    void aSceneIsMadeWithTheCameraOfTheEditor() {
        Entity entity = put("scene", 14, 6);
        assertEquals(2, scene(entity).steps.size(), "something to begin with");
        assertTrue(frame().drawn > 15, "its way is seen before it is opened");
        editor().change(() -> entity.transform.rotation.rotationY(1));
        click("Edit scene");
        assertTrue(shows("Scene of " + entity.name));
        assertNull(frame().at.get("Duplicate"), "nobody sees what it would copy");
        Vector3f eye = view.camera().position();
        click("+ Camera");
        // There was one at that moment already, so it goes after the last one.
        assertEquals(3, scene(entity).steps.size());
        assertEquals(5, scene(entity).steps.get(2).time);
        assertEquals(0, eye(scene(entity), 2).distance(eye), 0.03f, "also with an object that is turned");
        assertEquals(eye, view.camera().position());
        view.pointer(W / 2, H / 3);
        view.scroll(3);
        click("Take this view");
        assertEquals(0, eye(scene(entity), 2).distance(view.camera().position()), 0.03f);
        editor().undo();
        assertEquals(0, eye(scene(entity), 2).distance(eye), 0.03f);
        editor().undo();
        assertEquals(2, scene(entity).steps.size());
        assertTrue(shows("Scene of " + entity.name), "and it is still open");
        editor().undo();
        editor().undo();
        assertFalse(shows("Scene of "), "its object went away");
        assertTrue(shows("Objects ("));
    }

    @Test
    void stepsAreWrittenMovedAndTakenAway() {
        Entity entity = put("scene", 14, 6);
        click("Edit scene");
        click("+ Text");
        set("Text", "Who goes there?");
        set("Said by", "iron_golem");
        assertTrue(shows("Iron golem") || shows("Iron Golem") || shows("iron golem") || shows("0:00.0  Who goes there?"));
        set("Seconds", "2.5");
        set("Picture", "diamond_sword");
        Cutscene.Step text = scene(entity).steps.stream().filter(step -> step.kind == Cutscene.Kind.TEXT).findFirst().orElseThrow();
        assertEquals("Who goes there?", text.text);
        assertEquals("iron_golem", text.who);
        assertEquals(2.5f, text.seconds);
        assertEquals("minecraft:diamond_sword", text.picture);
        // It goes with the pointer, in one step to undo, and the list stays in order.
        int number = scene(entity).steps.indexOf(text) + 1;
        drag("Step " + number, 400);
        text = scene(entity).steps.stream().filter(step -> step.kind == Cutscene.Kind.TEXT).findFirst().orElseThrow();
        assertTrue(text.time > 1.5f && text.time < 6, "" + text.time);
        assertEquals(Math.round(text.time * 10) / 10f, text.time, 1e-4);
        assertEquals(scene(entity).ordered(), scene(entity).steps);
        float moved = text.time;
        editor().undo();
        assertEquals(0, scene(entity).steps.stream().filter(step -> step.kind == Cutscene.Kind.TEXT).findFirst().orElseThrow().time);
        editor().redo();
        number = scene(entity).steps.stream().map(step -> step.kind).toList().indexOf(Cutscene.Kind.TEXT) + 1;
        drag("Step " + number + " end", 100);
        text = scene(entity).steps.get(number - 1);
        assertTrue(text.seconds > 2.6f && text.time == moved, text.time + " " + text.seconds);
        // Its neighbour and it change their places.
        click("Earlier");
        assertEquals(Cutscene.Kind.TEXT, scene(entity).steps.get(number - 2).kind);
        assertEquals(scene(entity).ordered(), scene(entity).steps);
        control("c");
        control("v");
        assertEquals(4, scene(entity).steps.size());
        assertEquals(2, scene(entity).steps.stream().filter(step -> step.text.equals("Who goes there?")).count());
        keys("delete");
        assertEquals(3, scene(entity).steps.size());
        set("Time", "9000");
        assertEquals(Cutscene.MAX_TIME, scene(entity).steps.getLast().time);
        keys("escape");
        assertFalse(shows("Scene of "));
        assertTrue(shows("Edit scene"));
    }

    @Test
    void aSceneIsSeenInTheEditorAndLeavesTheCameraWhereItWas() {
        Entity entity = put("scene", 14, 6);
        click("Edit scene");
        Vector3f before = view.camera().position();
        int steps = scene(entity).steps.size();
        frame();
        Vector3f line = view.find("Time line");
        click(line.x, line.y);
        frame();
        assertTrue(view.camera().position().distance(before) > 5);
        // The view is taken from here, and the mouse goes on from it.
        view.pointer(W / 2, H / 3);
        view.press(1, false);
        view.pointer(W / 2 + 40, H / 3);
        view.release(1);
        click("Look through");
        click("Look around");
        frame();
        keys("space");
        frame();
        assertFalse(shows("Scene of "), "only the scene is there");
        assertTrue(shows("Any key: stop"));
        Vector3f first = view.camera().position();
        for (int i = 0; i < 20; i++) frame();
        assertTrue(view.camera().position().distance(first) > 0.5f, "it moves");
        for (int i = 0; i < 100; i++) frame();
        assertTrue(shows("Scene of "), "and it ends");
        keys("space");
        frame();
        keys("delete");
        assertEquals(steps, scene(entity).steps.size(), "any key only stops it");
        assertTrue(shows("Scene of "));
        view.pointer(W / 2, H / 3);
        view.scroll(1);
        Vector3f last = view.camera().position();
        click("Look through");
        click("Done");
        frame();
        assertEquals(0, view.camera().position().distance(last), 1e-3f);
        assertEquals(0.6f, view.camera().fov);
        click("Edit scene");
        click("Play");
        assertNotNull(app.session());
    }

    @Test
    void signalsOfASceneGoWithItsCopies() {
        Entity button = put("button", 14, 6), entity = put("scene", 16, 6);
        String signal = button.get(Trigger.class).signal;
        editor().change(() -> {
            Cutscene scene = entity.get(Cutscene.class);
            scene.on = signal;
            Cutscene.Step step = new Cutscene.Step(Cutscene.Kind.SIGNAL, 1), text = new Cutscene.Step(Cutscene.Kind.TEXT, 1);
            step.text = "the gate";
            text.text = signal;
            scene.steps.addAll(List.of(step, text));
        });
        Entity gate = put("gate", 18, 6);
        editor().change(() -> gate.get(Mover.class).on = "the gate");
        editor().selectAll(List.of(button, entity, gate));
        String piece = editor().pack();
        for (int i = 0; i < 2; i++) editor().change(() -> SceneEditor.unpack(Level.serializer(), Level.serializer().read(piece), editor().scene().create("copy")));
        List<Cutscene> all = editor().scene().all(Cutscene.class).stream().filter(one -> one.entity().name.equals(entity.name)).toList();
        assertEquals(3, all.size());
        assertEquals(3, all.stream().map(one -> one.on).distinct().count());
        assertEquals(3, all.stream().map(one -> one.steps.get(2).text).distinct().count());
        for (Cutscene one : all) {
            assertEquals(1, editor().scene().all(Trigger.class).stream().filter(other -> one.hears().contains(other.signal.toLowerCase())).count());
            assertEquals(1, editor().scene().all(Mover.class).stream().filter(other -> other.on.equalsIgnoreCase(one.steps.get(2).text)).count(), one.steps.get(2).text);
            assertEquals(signal, one.steps.get(3).text, "what is said is no signal");
        }
    }

    // ---- Conversations and tasks ----

    private Talker talker() {
        return editor().scene().all(Talker.class).getFirst();
    }

    private void press(String label) {
        toSee(label);
        Vector3f at = view.find(label);
        click(at.x, at.y);
        frame();
    }

    private void answers(int line, int... to) {
        assertEquals(java.util.Arrays.stream(to).boxed().toList(), talker().line(line).answers.stream().map(answer -> answer.to).toList());
    }

    @Test
    void aConversationIsWrittenAndUndone() {
        Entity entity = put("somebody to talk to", 14, 6);
        assertEquals(2, talker().lines.size(), "something to begin with");
        assertTrue(new LevelProblems().of(entity).isEmpty());
        click("Edit conversation");
        assertTrue(shows("Conversation of Villager"));
        assertNull(frame().at.get("Duplicate"), "nobody sees what it would copy");
        value("Name", "Old Tom");
        assertTrue(shows("Conversation of Old Tom"));
        press("Line 1");
        value("Text", "Do you have some bread for me?");
        assertEquals("Do you have some bread for me?", talker().line(1).text);
        press("+ Answer");
        answers(1, 2, 0, 0);
        editor().undo();
        answers(1, 2, 0);
        press("+ New line");
        value("Text", "Thank you!");
        press("+ Deed");
        value("Does", "Take an item");
        value("What item", "bread");
        press("+ Deed");
        assertEquals(List.of(Talker.Deed.Kind.TAKE, Talker.Deed.Kind.SIGNAL), talker().line(3).does.stream().map(deed -> deed.kind).toList());
        assertEquals("minecraft:bread", talker().line(3).does.getFirst().text);
        press("x deed 2");
        press("+ Condition");
        value("Condition", "Has an item");
        value("What item", "bread");
        assertEquals(Talker.When.Kind.ITEM, talker().line(3).when.getFirst().kind);
        assertEquals("minecraft:bread", talker().line(3).when.getFirst().text);
        assertEquals(1, talker().line(3).does.size());
        assertTrue(shows("Nobody gets here"));
        press("No");
        assertTrue(talker().line(3).begins);
        assertFalse(shows("Nobody gets here"));
        // From an answer to a line that is there, and to a new one, which is open at once.
        press("+ Answer");
        value("Goes to", "7");
        answers(3, 0);
        value("Goes to", "1");
        answers(3, 1);
        value("Goes to", "0");
        press("New line");
        answers(3, 4);
        assertTrue(shows("Line 4"));
        value("Text", "Come back soon");
        // The answers to a line that goes away end.
        keys("delete");
        answers(3, 0);
        editor().undo();
        answers(3, 4);
        assertEquals("Come back soon", talker().line(4).text);
        press("Line 4");
        control("d");
        assertEquals(List.of(1, 2, 3, 4, 5), talker().lines.stream().map(line -> line.id).toList());
        assertEquals("Come back soon", talker().line(5).text);
        assertTrue(shows("Nobody gets here"));
        press("Earlier");
        assertEquals(List.of(1, 2, 3, 5, 4), talker().lines.stream().map(line -> line.id).toList());
        editor().undo();
        editor().undo();
        assertFalse(shows("Nobody gets here"));
        // The wheel and the mouse move the drawing and nothing of the level.
        Vector3f was = view.find("Box 1"), eye = view.camera().position();
        view.pointer(W / 2, H - 120);
        view.press(1, false);
        view.pointer(W / 2 - 30, H - 120);
        view.release(1);
        frame();
        assertEquals(eye, view.camera().position());
        assertTrue(view.find("Box 1").x <= was.x);
        keys("d", "a", "tab");
        assertEquals(4, talker().lines.size());
        keys("escape");
        assertFalse(shows("Conversation of "));
        assertTrue(shows("Edit conversation"));
        click("Edit conversation");
        while (editor().undo()) frame();
        assertFalse(shows("Conversation of "), "who speaks went away");
        assertTrue(shows("Objects ("));
    }

    /** The same, wherever the panel was moved. */
    private void value(String field, String value) {
        toSee(field);
        set(field, value);
        frame();
    }

    private void toSee(String button) {
        for (int i = 0; i < 80; i++) {
            frame();
            try {
                view.find(button);
                return;
            } catch (IllegalArgumentException e) {
                view.pointer(W - 20, H / 2);
                for (int k = 0; k < 20 && i == 0; k++) view.scroll(3);
                if (i > 0) view.scroll(-0.5f);
            }
        }
    }

    @Test
    void theTasksOfTheGameAreWrittenInTheirOwnFile() {
        Path file = folder.resolve("project/tasks.json");
        editor().change(() -> editor().scene().create("the well"));
        click("Levels");
        press("Tasks of the game");
        assertTrue(shows("What the players have to do"));
        press("+ Task");
        value("Name", "bread");
        value("Title", "Bread for Tom");
        value("Coins", "15");
        press("Step 1");
        value("Kind", "Bring items");
        value("What item", "bread");
        value("How many", "3");
        value("To", "Old Tom");
        assertTrue(shows("The level that was open has nobody"), "it may be of another level");
        press("+ Step");
        value("Kind", "Reach a place");
        value("Object", "the well");
        assertFalse(shows("The level that was open has nobody"));
        press("+ Step");
        press("Delete step");
        assertFalse(Files.exists(file));
        control("s");
        written(file, true);
        Tasks saved = DepthsAssets.tasks(DepthsAssets.tasksText(folder.resolve("project")));
        assertEquals(1, saved.tasks.size());
        Tasks.Task bread = saved.find("Bread");
        assertEquals("Bread for Tom", bread.title);
        assertEquals(15, bread.coins);
        assertEquals(List.of(Tasks.Kind.BRING, Tasks.Kind.REACH), bread.steps.stream().map(step -> step.kind).toList());
        assertEquals("minecraft:bread", bread.steps.getFirst().what);
        assertEquals("Old Tom", bread.steps.getFirst().who);
        assertEquals(3, bread.steps.getFirst().count);
        // Out of the step, and then out of the tasks: the level is as it was, with what it can undo.
        keys("escape");
        keys("escape");
        assertFalse(shows("+ Task"));
        assertTrue(editor().scene().entities().stream().anyMatch(entity -> entity.name.equals("the well")));
        assertTrue(editor().undo());
        // A second one with the same name is not possible, and without any there is no file.
        press("Tasks of the game");
        press("+ Task");
        value("Name", "BREAD");
        assertEquals(List.of("bread", "task 2"), editor().scene().all(Tasks.class).getFirst().tasks.stream().map(task -> task.name).toList());
        editor().undo();
        press("Task bread");
        keys("delete");
        control("s");
        written(file, false);
        assertFalse(Files.exists(file), "a game without tasks is as those from before");
        press("Back");
        assertFalse(shows("+ Task"));
    }

    /** The same steps as the self test in Minecraft, which nobody can try here. */
    @Test
    void aLevelWithSomebodyIsMadeAndPlayed() throws InterruptedException {
        click("Levels");
        click("New level");
        long until = System.nanoTime() + 20_000_000_000L;
        while (app.writing() && System.nanoTime() < until) frame();
        editor().change(() -> {
            Entity begin = editor().scene().create("start"), mira = editor().scene().create("Mira");
            begin.transform.position.set(5, 0, 6);
            begin.add(new Spawner("start"));
            mira.transform.position.set(6.6f, 0, 6);
            mira.add(new ModelRenderer()).model = dev.deritu.blockgine.minecraft.MobFiles.model("villager_librarian");
            Talker who = mira.add(new Talker());
            Talker.Line hello = new Talker.Line(1, "Would you look for it?"), thanks = new Talker.Line(2, "Thank you!");
            hello.begins = true;
            hello.answers.add(new Talker.Answer("I will", 2));
            thanks.does.add(new Talker.Deed(Talker.Deed.Kind.START, "task 1", 1));
            who.lines.addAll(List.of(hello, thanks));
            editor().select(mira);
        });
        press("Edit conversation");
        press("Line 1");
        keys("escape", "escape");
        press("Tasks of the game");
        press("+ Task");
        set("Title", "The missing book");
        press("Save *");
        while ((app.writing() || !shows("Saved")) && System.nanoTime() < until) frame();
        press("Back");
        press("Play");
        while ((app.view() == null || app.session() == null || app.session().client().stats().getOrDefault("speaker", 0f) == 0) && System.nanoTime() < until) frame();
        assertNotNull(app.session());
        int step = 0;
        for (String key : List.of("key.e", "key.1", "key.e")) {
            app.input().press(key);
            app.key(key, false);
            frame();
            app.input().release(key);
            int line = ++step % 3;
            long wait = System.nanoTime() + 10_000_000_000L;
            // The server of the match has a time of its own.
            while (app.session().client().stats().getOrDefault("talkLine", 0f) != line && System.nanoTime() < wait) {
                frame();
                Thread.sleep(5);
            }
        }
        assertEquals(1, app.session().client().stats().getOrDefault("task0", 0f), () -> app.session().client().stats().toString());
        assertEquals(0, app.session().client().stats().getOrDefault("talk", 0f));
    }

    private void written(Path file, boolean there) {
        long until = System.nanoTime() + 20_000_000_000L;
        while ((Files.exists(file) != there || !shows("Saved")) && System.nanoTime() < until) frame();
        assertTrue(shows("Saved"));
    }

    /** What the check says of one object. */
    private final class LevelProblems {
        List<String> of(Entity entity) {
            return new DepthsEditor(folder, null, new dev.deritu.blockgine.core.Language(), open -> {}, level -> {}, () -> {}).problems(editor().scene()).stream().filter(problem -> problem.entity() == entity).map(problem -> problem.text()).toList();
        }
    }

    private Path rulesFile() {
        return folder.resolve("project/rules.json");
    }

    /** From the tab of the levels to the page, changed by hand, undone, saved, and back with the level as it was. */
    @Test
    void theRulesAreChangedUndoneAndSaved() throws Exception {
        Entity mine = editor().scene().create("not saved yet");
        click("Levels");
        press("Rules of the game");
        assertTrue(shows("How the heroes move") || shows("In a level with several heroes"), "a part is open");
        SceneEditor page = editor();
        GameRules rules = page.scene().all(GameRules.class).getFirst();
        assertTrue(rules.usual() && !Files.exists(rulesFile()));
        press("Puzzles without fighting");
        assertFalse(rules().fighting);
        assertEquals(9, rules().slots);
        view.key("key.z", true, false);
        assertTrue(rules().usual(), "one step back is all of it");
        view.key("key.y", true, false);
        assertFalse(rules().fighting);
        // With the keys to the next part, and one value of it.
        view.key("key.down", false, false);
        view.key("key.down", false, false);
        assertTrue(shows("How the heroes move"));
        press("Part Bag");
        assertTrue(shows("The first nine slots"));
        rules().carries = "what is this";
        assertTrue(shows("There are no items like this: what is this"));
        rules().carries = "";
        click("Save");
        assertEquals(9, DepthsAssets.rules(Files.readString(rulesFile())).slots);
        click("Back");
        assertSame(mine, editor().scene().entity(mine.id()), "the level waited with what it had");
        // Those of always are no file at all, so that the game is again one that any version opens.
        press("Rules of the game");
        assertEquals(9, rules().slots, "read again");
        press("Adventure");
        click("Save");
        assertFalse(Files.exists(rulesFile()));
        click("Back");
    }

    private GameRules rules() {
        return editor().scene().all(GameRules.class).getFirst();
    }

    /** Somebody else writes the file, or takes it away, while it is open here: it is said once, and whoever saves again keeps a copy. */
    @Test
    void whatAnotherProgramWroteIsNotLost() throws Exception {
        Map<String, Path> files = Map.of("Rules of the game", rulesFile(), "Tasks of the game", folder.resolve("project/tasks.json"), "Items of the game", folder.resolve("project/items/items.json"), "Enemies of the game", folder.resolve("project/enemies/enemies.json"),
                "Abilities of the game", folder.resolve("project/abilities/abilities.json"));
        for (var one : files.entrySet()) {
            String page = one.getKey();
            Path file = one.getValue(), copy = file.resolveSibling(file.getFileName() + ".bak"), second = file.resolveSibling(file.getFileName() + ".2.bak");
            frame();
            if (!view.shows(page)) click("Levels");
            press(page);
            Runnable first = () -> made(page, "one"), then = () -> made(page, "two"), last = () -> made(page, "three");
            editor().change(first);
            click("Save");
            String own = Files.readString(file);
            // What was written here is no surprise.
            editor().change(then);
            click("Save");
            assertTrue(!Files.readString(file).equals(own) && !editor().unsaved(), page);
            String other = own + "\n";
            Files.writeString(file, other);
            editor().change(last);
            click("Save");
            assertEquals(other, Files.readString(file), page + ": the first time it only says it");
            assertTrue(shows("Another program has changed " + page + " since you opened it") && editor().unsaved(), page);
            assertFalse(Files.exists(copy));
            // It changed once more meanwhile, so what was said is old.
            Files.writeString(file, other + "\n");
            click("Save");
            assertEquals(other + "\n", Files.readString(file), page);
            click("Save");
            assertFalse(editor().unsaved(), () -> page + frame().at.keySet());
            assertEquals(other + "\n", Files.readString(copy), page);
            String mine = Files.readString(file);
            assertNotEquals(other + "\n", mine);
            // Damaged by somebody else is changed too.
            byte[] bad = {'{', (byte) 0xFF, 1};
            Files.write(file, bad);
            editor().change(first);
            click("Save");
            assertArrayEquals(bad, Files.readAllBytes(file), page);
            click("Save");
            assertArrayEquals(bad, Files.readAllBytes(second), page);
            // Without a file there is nothing to keep, but it is said.
            Files.delete(file);
            editor().change(then);
            click("Save");
            assertFalse(Files.exists(file), page);
            click("Save");
            assertTrue(Files.exists(file), page);
            click("Back");
            // Opened again, what is there is what is known.
            Files.writeString(file, mine);
            frame();
            if (!view.shows(page)) click("Levels");
            press(page);
            editor().change(then);
            click("Save");
            assertFalse(editor().unsaved(), () -> page + frame().at.keySet());
            click("Back");
        }
    }

    private void made(String page, String name) {
        Entity entity = editor().scene().entities().stream().findFirst().orElse(null);
        switch (page) {
            case "Rules of the game" -> rules().coinName = name;
            case "Tasks of the game" -> {
                Tasks.Task task = new Tasks.Task();
                task.name = name;
                task.title = name;
                entity.get(Tasks.class).tasks.add(task);
            }
            default -> {
                Entity made = editor().scene().create(name);
                if (page.startsWith("Items")) made.add(new GameItem());
                else if (page.startsWith("Enemies")) made.add(new GameFoe());
                else made.add(new GameAbility());
            }
        }
    }

    /** In the page they have the names that the player knows, and in the box to write and in the file those of always. */
    @Test
    void theRulesAreReadWithTheNamesOfMinecraft() throws Exception {
        app.itemNames(id -> Map.of("minecraft:stone_sword", "Steinschwert", "minecraft:bread", "Brot", "biome.minecraft.lush_caves", "\u00DCppige H\u00F6hlen").getOrDefault(id, ""));
        click("Levels");
        assertTrue(shows("\u00DCppige H\u00F6hlen"));
        press("Rules of the game");
        assertTrue(shows("Steinschwert, Brot 3"), frame().at.keySet().toString());
        rules().carries = "stone_sword 2, my thing";
        assertTrue(shows("Steinschwert, my thing"), frame().at.keySet().toString());
        press("Part Bag");
        assertTrue(shows("stone_sword 2, my thing"));
        assertEquals("stone_sword 2, my thing", rules().carries);
        click("Back");
        // Their names come from another thread, and may be there between a picture and a press.
        frame();
        if (!view.shows("Generate level")) click("Levels");
        frame();
        var at = view.find("Generate level");
        app.itemNames(id -> "");
        click(at.x, at.y);
        assertFalse(editor().scene().all(Scenery.class).isEmpty());
    }

    @Test
    void damagedRulesSayItAndAreNotLost() throws Exception {
        Files.writeString(rulesFile(), "no");
        click("Levels");
        press("Rules of the game");
        assertTrue(shows("Cannot open the rules"));
        assertTrue(editor().scene().all(GameRules.class).isEmpty(), "the level is still there");
        assertEquals("no", Files.readString(rulesFile()));
    }

    /** The example that is another kind of game, from the panel to the match: its rules are written only after they are told. */
    @Test
    void anExampleWithRulesOfItsOwnIsPlayed() throws Exception {
        click("Levels");
        press("Example <");
        assertTrue(shows("Stars above the clouds"));
        press("Start from this example");
        assertTrue(shows("This example is another kind of game") && !Files.exists(rulesFile()));
        assertNull(Goal.of(editor().scene()));
        press("Start from this example");
        assertEquals("Stars", DepthsAssets.rules(Files.readString(rulesFile())).coinName);
        assertEquals("coins", Goal.of(editor().scene()).item);
        click("Check");
        assertTrue(shows("Nothing wrong found"), frame().at.keySet().toString());
        click("Play");
        for (int i = 0; i < 90; i++) frame();
        Texts hud = frame();
        assertTrue(hud.at.containsKey("Gather all the stars"), hud.at.keySet().toString());
        for (String gone : List.of("Dodge", "Spin", "Bag", "Potion", "Use item")) assertTrue(hud.at.keySet().stream().noneMatch(text -> text.contains(gone)), gone);
        // The keys of what there is not do nothing.
        app.key("key.i", false);
        app.key("key.tab", false);
        for (int i = 0; i < 5; i++) frame();
        assertFalse(app.items.isOpen());
        for (String key : List.of("key.q", "mouse.right", "key.f", "key.1", "mouse.left", "key.shift")) app.input().press(key);
        float x = hero().x();
        for (int i = 0; i < 12; i++) frame();
        assertEquals(x, hero().x(), 0.01f, "no dodge");
    }

    /** They go with the game that is shared and with nothing else, and only a version that knows them opens it. */
    @Test
    void theRulesTravelWithTheGame() throws Exception {
        view.key("key.s", true, false);
        click("Exit");
        app.action("games");
        app.action("game share");
        Path file = folder.resolve("shared/My game.mygame");
        assertTrue(format(file) < 7, "as always");
        Files.writeString(rulesFile(), DepthsAssets.write(GameRules.start(3)));
        app.action("game share");
        assertEquals(7, format(file));
        app.drop(List.of(file));
        assertTrue(shows("Installed My game 2"), frame().at.keySet().toString());
        try (var games = Files.walk(folder)) {
            Path sent = games.filter(path -> path.endsWith("rules.json") && !path.equals(rulesFile())).findFirst().orElseThrow();
            assertTrue(DepthsAssets.rules(Files.readString(sent)).oneHit);
        }
        // Damaged ones are not sent, and those that arrive so are not installed.
        try (java.nio.file.FileSystem zip = java.nio.file.FileSystems.newFileSystem(file)) {
            Files.writeString(zip.getPath("rules.json"), "{\"format\":1,\"entities\":[]}");
        }
        app.drop(List.of(file));
        assertTrue(shows("The rules of the game are damaged"), frame().at.keySet().toString());
    }

    private static int format(Path file) throws IOException {
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(file.toFile())) {
            return new com.google.gson.Gson().fromJson(new String(zip.getInputStream(zip.getEntry("game.json")).readAllBytes(), java.nio.charset.StandardCharsets.UTF_8), com.google.gson.JsonObject.class).get("format").getAsInt();
        }
    }
}
