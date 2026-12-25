package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.logic.Mover;
import dev.deritu.blockgine.logic.MovingPart;
import dev.deritu.blockgine.logic.ParticleEmitter;
import dev.deritu.blockgine.logic.SoundEmitter;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.net.GameServer;
import dev.deritu.blockgine.net.InputCommand;
import dev.deritu.blockgine.net.LocalConnection;
import dev.deritu.blockgine.net.NetGame;
import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.render.VertexBatch;
import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.ModelRenderer;
import dev.deritu.blockgine.scene.PointLight;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.ui.UiPainter;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** What is seen of the enemies and items of the player, with states written by hand. */
class FoeViewTest {
    private final AssetDatabase assets = DepthsAssets.open();
    private final Scene scene = new Scene();
    private final List<EntityState> states = new ArrayList<>();
    private final List<String> sounds = new ArrayList<>();
    private int tick;
    private DepthsView view;
    private GameServer server;
    private GameClient client;

    private Map<String, Float> stats = Map.of();

    /** A server that says what the test wants. */
    private final class Script implements NetGame {
        public String version() {
            return "test";
        }

        public int maxPlayers() {
            return 1;
        }

        public void join(int player, String name) {}

        public void leave(int player) {}

        public void input(int player, InputCommand command, float seconds) {}

        public void tick(float seconds) {
            tick++;
        }

        public List<EntityState> entities() {
            return List.copyOf(states);
        }

        public Map<String, Float> stats(int player) {
            return stats;
        }

        public List<GameEvent> drainEvents() {
            return List.of();
        }
    }

    private static Foe foe() {
        Foe foe = new Foe();
        foe.idle = "idle";
        foe.run = "run";
        foe.attack = "attack";
        foe.death = "death";
        return foe;
    }

    private static ModelRenderer look(String file) {
        return new ModelRenderer("crystal-depths:models/" + file);
    }

    private Entity put(float x, float z, Component... components) {
        Entity entity = scene.create("thing");
        entity.transform.position.set(x, 0, z);
        for (Component component : components) entity.add(component);
        return entity;
    }

    private void open() {
        view = new DepthsView(assets, scene, (name, volume, pitch, pan) -> sounds.add(name));
        server = new GameServer(new Script(), 30, assets, List.of());
        LocalConnection[] pair = LocalConnection.pair();
        server.accept(pair[0]);
        client = new GameClient(pair[1], "test", "Ana", "", new GameClient.Predictor() {
            public void reset(EntityState state) {}

            public void apply(InputCommand command, float seconds) {}

            public EntityState state(EntityState base) {
                return base;
            }
        }, new GameClient.AssetStore() {
            public boolean has(dev.deritu.blockgine.net.AssetManifest.Entry entry) {
                return true;
            }

            public void put(dev.deritu.blockgine.net.AssetManifest.Entry entry, byte[] bytes) {}
        });
        run(0.5f);
    }

    private void run(float seconds) {
        for (int i = 0; i < seconds * 30; i++) {
            server.tick();
            client.poll();
            client.advance(1 / 30f);
            view.update(client, 1 / 30f);
            view.draw();
        }
    }

    private void state(int id, String type, float x, float z, float yaw, String animation, float health) {
        states.removeIf(state -> state.id() == id);
        states.add(new EntityState(id, type, x, 0, z, yaw, 0, animation, tick, health));
    }

    /** The box around all that moves, or null when nothing is drawn. */
    private Box drawn() {
        float[] min = {1e9f, 1e9f, 1e9f}, max = {-1e9f, -1e9f, -1e9f};
        int count = 0;
        for (VertexBatch batch : view.draw().batches().values()) {
            ByteBuffer vertices = batch.vertices();
            for (int i = 0; i < batch.vertexCount(); i++, count++) {
                for (int axis = 0; axis < 3; axis++) {
                    float value = vertices.getFloat(i * VertexBatch.VERTEX_SIZE + axis * 4);
                    min[axis] = Math.min(min[axis], value);
                    max[axis] = Math.max(max[axis], value);
                }
            }
        }
        return count == 0 ? null : new Box(min[0], min[1], min[2], max[0], max[1], max[2]);
    }

    private static float height(Box box) {
        return box.maxY() - box.minY();
    }

    private int still() {
        return view.still().stream().flatMap(queue -> queue.batches().values().stream()).mapToInt(VertexBatch::vertexCount).sum();
    }

    /** All the numbers of the vertices, to see whether something moves. */
    private float[] shape() {
        var numbers = new java.io.ByteArrayOutputStream();
        for (VertexBatch batch : view.draw().batches().values()) {
            byte[] bytes = new byte[batch.vertices().remaining()];
            batch.vertices().get(bytes);
            numbers.writeBytes(bytes);
        }
        ByteBuffer all = ByteBuffer.wrap(numbers.toByteArray()).order(java.nio.ByteOrder.nativeOrder());
        float[] out = new float[all.remaining() / VertexBatch.VERTEX_SIZE];
        for (int i = 0; i < out.length; i++) out[i] = all.getFloat(i * VertexBatch.VERTEX_SIZE + 4);
        return out;
    }

    private int points() {
        return view.draw().batches().values().stream().mapToInt(batch -> batch.vertexCount()).sum();
    }

    /** A ring of white and black under an enemy, and nothing under a friend or without the option. */
    @Test
    void theHighContrastMarksTheEnemies() {
        state(1, "hero", 0, 0, 0, "idle", 1);
        state(9, "minion", 2, 0, 0, "idle", 1);
        open();
        Comfort comfort = new Comfort();
        Sight sight = new Sight();
        int before = points();
        view.sight(sight);
        assertEquals(before, points());
        comfort.contrast = true;
        sight.set(comfort);
        // Two rings of 40 parts, with two triangles in each one.
        assertEquals(before + 2 * 40 * 2 * 3, points());
        comfort.shake = Comfort.OFF;
        sight.set(comfort);
        view.sight(sight);
        assertEquals(0, view.camera.shakes);
    }

    /** From the first moment, and until the blow. */
    @Test
    void eachAttackOfAnOwnEnemyIsSeenComing() {
        GameFoe made = scene.create("kind").add(new GameFoe());
        made.name = "Tester";
        for (String kind : GameFoe.KINDS.subList(4, 16)) {
            made.moves.add(new GameFoe.Attack());
            made.moves.getLast().kind = kind;
            made.moves.getLast().windup = 1;
        }
        made.entity().add(new Foe()).kind = "Tester";
        Entity entity = put(2, 0, new Foe(), look("golem.mob"));
        entity.get(Foe.class).kind = "Tester";
        String type = Foe.TYPE + entity.id();
        state(1, "hero", 0, 0, 0, "idle", 1);
        state(9, type, 2, 0, 0, "idle", 1);
        open();
        run(0.2f);
        int before = points();
        for (int i = 0; i < 12; i++) {
            GameFoe.Attack attack = made.checked().moves.get(i);
            state(9, type, 2, 0, 0, attack.animation(i), 1);
            run(0.2f);
            assertTrue(points() > before, attack.kind + " is not seen");
            run(1.5f);
            assertEquals(before, points(), attack.kind + " stays");
            state(9, type, 2, 0, 0, "idle", 1);
            run(0.1f);
        }
        state(10, Warnings.MARK + "20:10", 5, 0, 0, "warning", 1);
        run(0.2f);
        assertTrue(points() > before);
        // A server may write anything after it.
        for (String odd : List.of("mark:", "mark:x:y", "mark:-5:3", "mark:999999999:999999999", "mark:1")) {
            state(10, odd, 5, 0, 0, "warning", 1);
            run(0.1f);
        }
    }

    /** How far the warnings on the floor are filled: the longest of their strips from the enemy at x 2, z 0. */
    private float filled() {
        float most = 0;
        for (VertexBatch batch : view.draw().batches().values()) {
            ByteBuffer vertices = batch.vertices();
            for (int i = 0; i < batch.vertexCount(); i++) {
                // The filling is a centimetre under its edges.
                if (Math.abs(vertices.getFloat(i * VertexBatch.VERTEX_SIZE + 4) - 0.04f) < 0.001f) most = Math.max(most, vertices.getFloat(i * VertexBatch.VERTEX_SIZE + 8));
            }
        }
        return most;
    }

    /** Whoever joins, or comes back after a cut, sees the part of a warning that is left, and not another one from its beginning. */
    @Test
    void aWarningThatHadBegunIsSeenWhereItIs() {
        GameFoe made = scene.create("kind").add(new GameFoe());
        made.name = "Tester";
        made.moves.add(new GameFoe.Attack());
        made.moves.getLast().kind = "Beam";
        made.moves.getLast().windup = 2;
        made.moves.getLast().range = 10;
        made.entity().add(new Foe()).kind = "Tester";
        Entity entity = put(2, 0, new Foe(), look("golem.mob"));
        entity.get(Foe.class).kind = "Tester";
        String warning = made.checked().moves.getFirst().animation(0);
        state(1, "hero", 0, 0, 0, "idle", 1);
        states.add(new EntityState(9, Foe.TYPE + entity.id(), 2, 0, 0, 0, 0, warning, -30, 1));
        // Half a second later it has lasted a second and a half of its two.
        open();
        assertEquals(7.5f, filled(), 0.8f);
        run(0.4f);
        assertEquals(9.5f, filled(), 0.8f);
        run(0.3f);
        assertEquals(0, filled(), "the blow was given");
        // An easier match warns for 2.6 seconds and a harder one for 1.6. They are drawn to the end, also for who arrives in the middle.
        for (float[] each : new float[][] {{-1, 2.6f}, {1, 1.6f}}) {
            stats = Map.of("difficulty", each[0]);
            run(0.1f);
            state(9, Foe.TYPE + entity.id(), 2, 0, 0, warning, 1);
            run(1);
            assertEquals(10 / each[1], filled(), 0.8f);
            run(each[1] - 1.2f);
            assertEquals(10 * (1 - 0.2f / each[1]), filled(), 0.8f);
            run(0.3f);
            assertEquals(0, filled());
            // Whoever arrives half way.
            states.removeIf(state -> state.id() == 9);
            run(0.1f);
            states.add(new EntityState(9, Foe.TYPE + entity.id(), 2, 0, 0, 0, 0, warning, tick - Math.round(each[1] * 15), 1));
            run(0.1f);
            assertEquals(5.5f, filled(), 0.8f);
        }
        stats = Map.of();
        // A server may write any moment.
        for (int start : new int[] {Integer.MIN_VALUE, Integer.MAX_VALUE, -5, tick + 90}) {
            states.removeIf(state -> state.id() == 9);
            states.add(new EntityState(9, Foe.TYPE + entity.id(), 2, 0, 0, 0, 0, warning, start, 1));
            run(0.2f);
            assertTrue(Float.isFinite(filled()));
        }
    }

    /** Eight of them that warn at once leave little more for the garbage collector than eight that stand there. */
    @Test
    void theWarningsLeaveLittleGarbage() {
        GameFoe made = scene.create("kind").add(new GameFoe());
        made.name = "Tester";
        made.moves.add(new GameFoe.Attack());
        made.moves.getLast().kind = "Slam";
        made.moves.getLast().windup = 10;
        made.entity().add(new Foe()).kind = "Tester";
        Entity entity = put(2, 0, new Foe(), look("golem.mob"));
        entity.get(Foe.class).kind = "Tester";
        state(1, "hero", 0, 0, 0, "idle", 1);
        open();
        var threads = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        long[] left = new long[2];
        for (int round = 0; round < 4; round++) {
            for (int i = 0; i < 8; i++) state(9 + i, Foe.TYPE + entity.id(), 2 + i, 0, 0, round % 2 == 0 ? "idle" : made.checked().moves.getFirst().animation(0), 1);
            run(1);
            long before = threads.getCurrentThreadAllocatedBytes();
            run(4);
            left[round % 2] = (threads.getCurrentThreadAllocatedBytes() - before) / 120;
        }
        assertTrue(left[1] - left[0] < 60_000, left[0] + " and " + left[1] + " bytes in each frame");
    }

    @Test
    void anEnemyIsOnlyWhereTheServerSays() {
        Entity golem = put(5, 5, foe(), look("minion.mob"));
        golem.transform.yaw(1.2f);
        golem.transform.scale.set(2);
        open();
        assertEquals(0, still(), "it is not a piece of the level");
        assertNull(drawn(), "it does not exist yet");
        state(300, "enemy:" + golem.id(), 9, 3, 0, "idle", 1);
        run(0.3f);
        Box box = drawn();
        assertEquals(9, box.centerX(), 0.5f);
        assertEquals(3, box.centerZ(), 0.5f);
        assertTrue(height(box) > 3, "with the scale of the level: " + box);
        states.clear();
        run(0.3f);
        assertNull(drawn(), "and it goes when the server takes it away");
    }

    @Test
    void villagersTablesAndEffectsAreSeen() {
        Merchant merchant = new Merchant();
        merchant.profession = "cleric";
        Entity villager = put(5, 5, merchant), table = put(8, 5, new Enchanter());
        open();
        state(620, Merchant.TYPE + villager.id(), 5, 5, 0, "idle", 1);
        run(0.2f);
        assertTrue(height(drawn()) > 1.5f, "" + drawn());
        states.clear();
        state(684, Enchanter.TYPE + table.id(), 8, 5, 0, "idle", 1);
        run(0.3f);
        assertEquals(8, drawn().centerX(), 0.3f);
        assertTrue(height(drawn()) > 1 && height(drawn()) < 1.8f, "" + drawn());
        // Of a level that this player does not have as it is.
        for (String type : List.of(Merchant.TYPE + 999_999, Merchant.TYPE + "x", Enchanter.TYPE, Look.DROP + Ware.of("splash_potion", Brew.POISON).code(), Look.DROP + "x.y", Look.THROWN + "1.99999999999")) {
            states.clear();
            state(700, type, 3, 3, 0, "idle", 1);
            run(0.1f);
        }
        states.clear();
        run(2);
        assertNull(drawn());
        for (String name : List.of("status", "splash", "trade", "enchant", "thorns")) {
            // The numbers come from the other side.
            sounds.clear();
            for (float amount : new float[] {0, 3, 11, 1e9f, -5}) view.event(new GameEvent(name, 684, 5, 0, 5, amount));
            run(0.1f);
            assertNotNull(drawn(), name);
            String heard = name.equals("splash") ? "shatter" : name;
            assertEquals(!name.equals("status"), sounds.contains(heard), name + ": " + sounds);
            run(4);
            assertNull(drawn(), name);
        }
    }

    @Test
    void aMobMovesWithItsClips() {
        var clips = assets.model(DepthsAssets.id("models/minion.mob")).clips;
        assertEquals("run", Clips.find(clips, " Run ").name());
        // As levels from before call them.
        String[][] old = {{"Idle_A", "idle"}, {"Walking_A", "run"}, {"Skeletons_Walking", "run"}, {"Melee_1H_Slash", "attack"}, {"Melee_2H_Slam", "slam"}, {"Ranged_Magic_Shoot", "shoot"},
                {"Hit_A", "hit"}, {"Skeletons_Death", "death"}, {"Skeletons_Awaken_Floor", "spawn"}};
        for (String[] name : old) assertEquals(name[1], Clips.find(clips, name[0]).name());
        for (String none : new String[] {"", null, "running", "Idle_B"}) assertNull(Clips.find(clips, none));

        Entity minion = put(5, 5, foe(), look("minion.mob"));
        open();
        for (String animation : List.of("sleep", "spawn", "idle", "run", "attack", "hit", "death")) {
            state(300, "enemy:" + minion.id(), 5, 5, 0, animation, 1);
            run(0.35f);
            float[] before = shape();
            run(0.1f);
            assertFalse(Arrays.equals(before, shape()), animation);
        }
        run(0.6f);
        assertTrue(height(drawn()) < 1.3f, "on the floor: " + drawn());
        run(1.6f);
        assertNull(drawn(), "it went up in smoke");
    }

    @Test
    void aModelWithoutClipsMovesAsAWhole() {
        Foe foe = new Foe();
        foe.attack = "no such clip";
        Entity barrel = put(5, 5, foe, look("barrel_large.blocks"));
        open();
        String type = "enemy:" + barrel.id();
        state(300, type, 5, 5, 0, "idle", 1);
        run(0.4f);
        float[] rest = shape();
        run(0.2f);
        assertArrayEquals(rest, shape(), "still while it waits");
        assertEquals(1.5f, height(drawn()), 0.01f);

        state(300, type, 5, 5, 0, "run", 1);
        float top = 0;
        for (int i = 0; i < 20; i++) {
            run(1 / 30f);
            top = Math.max(top, drawn().minY());
        }
        assertTrue(top > 0.03f, "it hops: " + top);

        state(300, type, 5, 5, 0, "attack", 1);
        float ahead = 0, behind = 100;
        for (int i = 0; i < 30; i++) {
            run(1 / 30f);
            ahead = Math.max(ahead, drawn().maxZ());
            behind = Math.min(behind, drawn().minZ());
        }
        assertTrue(ahead > 6.3f && behind < 3.9f, "leans back and lunges to where it looks: " + behind + " " + ahead);

        state(300, type, 5, 5, 0, "death", 0);
        run(1.2f);
        Box fallen = drawn();
        assertEquals(1.5f, height(fallen), 0.05f, "a barrel lies down");
        assertEquals(0, fallen.minY(), 0.05f);
        assertTrue(fallen.minZ() < 3, "on its back: " + fallen);
    }

    @Test
    void itemsHoverAndTurnOnlyWhenTheySaySo() {
        Pickup calm = new Pickup();
        calm.spin = false;
        Entity key = put(5, 5, new Pickup(), look("key_gold.blocks")), coins = put(8, 5, calm, look("coin_stack_medium.blocks"));
        open();
        state(300, "item:" + coins.id(), 8, 5, 0, "idle", 1);
        run(0.4f);
        float[] before = shape();
        assertEquals(0, drawn().minY(), 0.01f, "it lies where it was put");
        run(0.3f);
        assertArrayEquals(before, shape());
        states.clear();
        state(301, "item:" + key.id(), 5, 5, 0, "idle", 1);
        run(0.4f);
        before = shape();
        run(0.3f);
        assertFalse(Arrays.equals(before, shape()));
    }

    @Test
    void whatHangsFromAnEnemyGoesWithIt() {
        Entity enemy = put(5, 5, foe(), look("minion.mob"));
        Entity hat = put(0, 0, look("crystal.blocks"), new PointLight(1, 0, 0, 5, 0, 0));
        hat.parent(enemy);
        hat.transform.position.set(0, 2, 0);
        ParticleEmitter sparks = hat.add(new ParticleEmitter());
        sparks.rate = 200;
        SoundEmitter hum = hat.add(new SoundEmitter());
        hum.sound = "hum";
        hum.every = 0.1f;
        // This one has a mover, so the server moves it on its own.
        Entity apart = put(0, 0, look("potion.blocks"), new Mover());
        apart.parent(enemy);
        open();
        assertEquals(0, still());
        assertNull(drawn(), "without the enemy there is no hat, and nothing comes out of it");
        assertEquals(List.of(), sounds);
        assertTrue(view.lights.points.isEmpty());

        state(300, "enemy:" + enemy.id(), 12, 5, (float) Math.PI / 2, "idle", 1);
        run(0.4f);
        assertTrue(drawn().maxY() > 3.2f, "with its hat: " + drawn());
        assertTrue(drawn().minX() > 9);
        assertEquals(12, view.lights.points.getFirst().x(), 0.01f);
        assertTrue(sounds.contains("hum"));

        states.clear();
        state(MovingPart.FIRST_ID, MovingPart.TYPE, 5, 5, 0, "", 1);
        run(1.5f);
        assertEquals(5, drawn().centerX(), 0.3f, "only the one that moves by itself");
    }

    @Test
    void withoutAModelThereIsACrystal() {
        Foe tall = new Foe();
        tall.height = 3;
        Entity enemy = put(5, 5, tall), item = put(8, 5, new Pickup());
        open();
        state(300, "enemy:" + enemy.id(), 5, 5, 0, "idle", 1);
        run(0.3f);
        assertEquals(3, height(drawn()), 0.05f, "as tall as the enemy");
        for (String animation : List.of("run", "attack", "hit", "death")) {
            state(300, "enemy:" + enemy.id(), 5, 5, 0, animation, 1);
            run(0.3f);
        }
        states.clear();
        state(301, "item:" + item.id(), 8, 5, 0, "idle", 1);
        run(0.3f);
        assertNotNull(drawn());
    }

    @Test
    void aServerMaySayAnything() {
        Entity enemy = put(5, 5, foe(), look("minion.mob")), wall = put(8, 5, look("wall.blocks")), item = put(9, 5, new Pickup(), look("key_gold.blocks"));
        open();
        String[] types = {"enemy:999", "enemy:", "enemy:-1", "enemy:x", "enemy:99999999999999999999", "enemy:" + wall.id(), "enemy:" + item.id(), "item:" + enemy.id(), "item:", "item:" + enemy.id() + " "};
        for (int i = 0; i < types.length; i++) state(300 + i, types[i], 5, 5, 0, "idle", 0.5f);
        run(0.3f);
        assertNotNull(drawn(), "something is there");
        for (int i = 0; i < types.length; i++) state(300 + i, types[i], 5, 5, 0, "dance", 0.5f);
        state(320, "enemy:" + enemy.id(), 5, 5, 0, "dance", 0.5f);
        state(321, "item:" + item.id(), 5, 5, 0, "death", 0.5f);
        state(322, "hero:1.2.x.-4.99999999999", 5, 5, 0, "dance", 0.5f);
        state(323, "goods:0", 5, 5, 0, "dance", 0.5f);
        state(324, "goods:1", 5, 5, 0, "dance", 0.5f);
        state(325, "thrown:-7", 5, 5, 0, "dance", 0.5f);
        state(326, "thrown:2", 5, 5, 0, "dance", 0.5f);
        run(0.3f);
        bars();
        for (String name : List.of("hit", "death", "taken", "summon")) view.event(new GameEvent(name, 320, 5, 0, 5, 7));
        run(0.1f);
    }

    /** Where the health bars are, from the top of the screen. */
    private List<Float> bars() {
        List<Float> tops = new ArrayList<>();
        view.drawBars(new UiPainter() {
            public void rect(float x, float y, float w, float h, float radius, int color) {
                tops.add(y);
            }

            public void ellipse(float x, float y, float w, float h, int color) {}

            public void text(String text, float x, float y, float w, float h, float size, int color, boolean bold, int align, int valign) {}

            public void lines(List<Line> lines, float x, float y, float w, float h) {}

            public void image(String image, float x, float y, float w, float h, int tint) {}
        }, client, 1280, 720, 3);
        return tops;
    }

    @Test
    void theBarGoesOverTheHeadAndABossHasNone() {
        Foe foe = foe();
        Entity enemy = put(5, 5, foe, look("minion.mob")), item = put(5, 5, new Pickup(), look("key_gold.blocks"));
        open();
        state(301, "item:" + item.id(), 5, 5, 0, "idle", 0.5f);
        state(300, "enemy:" + enemy.id(), 5, 5, 0, "idle", 1);
        run(0.4f);
        assertEquals(0, bars().size(), "nobody is wounded");
        state(300, "enemy:" + enemy.id(), 5, 5, 0, "idle", 0.5f);
        run(0.4f);
        assertEquals(2, bars().size(), "the bar and what is behind it");
        float small = bars().getFirst();
        foe.height = 4;
        open();
        assertTrue(bars().getFirst() < small - 20, "higher on the screen");
        foe.boss = true;
        open();
        assertEquals(0, bars().size(), "it is at the top of the screen");
    }

    @Test
    void aBlowMakesItShineRed() {
        assets.mount("test", path -> FoeViewTest.class.getResourceAsStream("/" + path).readAllBytes());
        Entity enemy = put(5, 5, new Foe(), new ModelRenderer("test:models/altar.bbmodel"));
        open();
        state(300, "enemy:" + enemy.id(), 5, 5, 0, "idle", 1);
        run(0.4f);
        assertEquals(0, glow());
        view.event(new GameEvent("hit", 300, 5, 0, 5, 0));
        assertTrue(glow() > 60);
        for (var batch : view.draw().batches().entrySet()) {
            if (batch.getKey().isEmpty() || batch.getValue().vertexCount() == 0) continue;
            var vertices = batch.getValue().vertices();
            assertTrue((vertices.get(20) & 255) > 2 * (vertices.get(21) & 255));
            return;
        }
    }

    /** The glow of the first vertex with a texture. */
    private int glow() {
        for (var batch : view.draw().batches().entrySet()) {
            if (!batch.getKey().isEmpty() && batch.getValue().vertexCount() > 0) return batch.getValue().vertices().get(VertexBatch.GLOW);
        }
        return fail("nothing with a texture");
    }
}
