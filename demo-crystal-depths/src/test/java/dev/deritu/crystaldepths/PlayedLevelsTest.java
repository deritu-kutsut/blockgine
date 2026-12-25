package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.logic.Liquid;
import dev.deritu.blockgine.logic.LevelVolumes;
import dev.deritu.blockgine.logic.Mover;
import dev.deritu.blockgine.logic.Push;
import dev.deritu.blockgine.logic.Pushable;
import dev.deritu.blockgine.logic.PushedBox;
import dev.deritu.blockgine.logic.Trigger;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.net.GameServer;
import dev.deritu.blockgine.net.InputCommand;
import dev.deritu.blockgine.net.LocalConnection;
import dev.deritu.blockgine.scene.BlockGrid;
import dev.deritu.blockgine.scene.BoxCollider;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Levels with water, lava, pads, boxes and ladders, by hand and won by the bots. */
class PlayedLevelsTest {
    private static final float STEP = 1 / 30f, NONE = Float.NaN;
    private Progress saved;
    private CrystalDepthsGame game;
    private final Set<String> events = new HashSet<>();

    /** The start, from 0 to 12, and the room with the altar, from 20 to 32, with a pit between both, four metres deep. */
    static Scene pit() {
        Scene scene = new Scene();
        FreeLevels.wall(scene, 0, -6, 0, 12, 0, 12);
        FreeLevels.wall(scene, 12, -6, 0, 20, -4, 12);
        FreeLevels.wall(scene, 20, -6, 0, 32, 0, 12);
        sides(scene, 32);
        rooms(scene, 6, 20, 26, 12);
        return scene;
    }

    private static void sides(Scene scene, float to) {
        FreeLevels.wall(scene, -1, -6, -1, to + 1, 9, 0);
        FreeLevels.wall(scene, -1, -6, 12, to + 1, 9, 13);
        FreeLevels.wall(scene, -1, -6, 0, 0, 9, 12);
        FreeLevels.wall(scene, to, -6, 0, to + 1, 9, 12);
    }

    private static void rooms(Scene scene, float first, float wide, float last, float lastWide) {
        Level.area(scene, 0, first, 0, 6, wide - 8, 12).height = 9;
        Level.area(scene, 1, last, 0, 6, lastWide, 12).height = 9;
        FreeLevels.put(scene, "start", 3, 0, 6, (float) Math.PI / 2);
        FreeLevels.put(scene, "altar", last + 3, 0, 6, 0).add(new BoxCollider(2, 1.2f, 2));
    }

    static Liquid liquid(Scene scene, float x0, float y0, float x1, float y1, boolean lava) {
        Entity entity = scene.create(lava ? "lava" : "water");
        entity.transform.position.set((x0 + x1) / 2, y0, 6);
        Liquid liquid = entity.add(new Liquid());
        liquid.width = x1 - x0;
        liquid.height = y1 - y0;
        liquid.depth = 12;
        liquid.lava = lava;
        return liquid;
    }

    static Scene swim() {
        Scene scene = pit();
        liquid(scene, 12, -4, 20, -0.125f, false);
        FreeLevels.put(scene, "minion", 24, 0, 3, 0);
        return scene;
    }

    /** A gate that is only open while something is on the button. */
    static Scene button() {
        Scene scene = new Scene();
        FreeLevels.wall(scene, 0, -6, 0, 32, 0, 12);
        sides(scene, 32);
        rooms(scene, 6, 20, 26, 12);
        FreeLevels.wall(scene, 14, 0, 0, 15, 5, 5);
        FreeLevels.wall(scene, 14, 0, 7, 15, 5, 12);
        Entity gate = FreeLevels.wall(scene, 14, 0, 5, 15, 4, 7);
        Mover down = gate.add(new Mover());
        down.on = "down";
        down.off = "up";
        down.moveY = -4.2f;
        down.seconds = 0.6f;
        Trigger button = scene.create("button").add(new Trigger());
        button.entity().transform.position.set(10, 0, 9);
        button.width = button.depth = 1;
        button.height = 0.4f;
        button.signal = "down";
        button.leave = "up";
        button.repeat = true;
        Entity box = scene.create("box");
        box.transform.position.set(6, 0, 5);
        box.add(new Pushable()).reset = "again";
        return scene;
    }

    static Scene pad() {
        Scene scene = pit();
        liquid(scene, 12, -4, 20, -1.5f, true);
        Entity entity = scene.create("pad");
        entity.transform.position.set(11, 0, 6);
        Push pad = entity.add(new Push());
        pad.pad = true;
        pad.width = pad.depth = 1.6f;
        pad.height = 0.2f;
        pad.pushX = 12;
        pad.pushY = 12;
        return scene;
    }

    /** The second room is five metres higher, and the way is a ladder. */
    static Scene ladder() {
        Scene scene = new Scene();
        FreeLevels.wall(scene, 0, -6, 0, 12, 0, 12);
        FreeLevels.wall(scene, 12, -6, 0, 32, 5, 12);
        sides(scene, 32);
        rooms(scene, 6, 20, 26, 28);
        scene.all(Spawner.class).stream().filter(s -> s.kind.equals("altar")).findFirst().orElseThrow().entity().transform.position.y = 5;
        Area upper = scene.all(Area.class).get(1);
        upper.entity().transform.position.y = 5;
        upper.height = 4;
        scene.all(Area.class).getFirst().height = 4.9f;
        BlockGrid grid = scene.create("blocks").add(new BlockGrid());
        grid.swimAndClimb = true;
        for (int y = 0; y < 5; y++) for (int z = 5; z < 7; z++) grid.set(11, y, z, "minecraft:ladder[facing=west]");
        return scene;
    }

    // ---- By hand ----

    private void start(Scene scene, Progress progress) {
        game = new CrystalDepthsGame(Level.serializer().read(Level.serializer().write(scene)), "the file", progress, p -> saved = p);
        game.join(1, "Ana");
        run(0, 0, 0, 0.1f);
    }

    private EntityState me() {
        return being(1);
    }

    private EntityState being(int id) {
        return game.entities().stream().filter(e -> e.id() == id).findFirst().orElseThrow();
    }

    private void run(float x, float z, int buttons, float seconds) {
        for (int i = 0; i < Math.round(seconds / STEP); i++) {
            game.input(1, new InputCommand(1, x, z, 0, buttons), STEP);
            game.tick(STEP);
            for (GameEvent event : game.drainEvents()) events.add(event.name());
        }
    }

    @Test
    void divingTakesTheAirAndFloatingGivesItBack() {
        start(swim(), new Progress());
        run(1, 0, 0, 2.2f);
        assertTrue(me().y() < -0.5f && me().y() > -1.3f, me().toString());
        assertNull(game.stats(1).get("air"), "the head is out");
        run(0, 0, CrystalDepthsGame.DIVE, 6);
        assertEquals(-4, me().y(), 0.05f);
        assertEquals(1 - 5 / 15f, game.stats(1).get("air"), 0.1f);
        float health = game.stats(1).get("health");
        run(0, 0, CrystalDepthsGame.DIVE, 12);
        assertTrue(events.contains("drown") && game.stats(1).get("health") < health);
        run(0, 0, 0, 5);
        assertNull(game.stats(1).get("air"));
    }

    @Test
    void theAirIsInTheSave() {
        start(swim(), new Progress());
        run(1, 0, 0, 2.2f);
        run(0, 0, CrystalDepthsGame.DIVE, 8);
        float air = game.stats(1).get("air");
        game.leave(1);
        Progress half = new com.google.gson.Gson().fromJson(new com.google.gson.Gson().toJson(saved), Progress.class);
        assertNotNull(half.moment);
        start(swim(), half);
        assertEquals(air, game.stats(1).get("air"), 0.25f);
        assertEquals(-4, me().y(), 0.8f);
    }

    @Test
    void lavaBurnsUnlessSomebodyStandsFire() {
        Scene scene = pit();
        liquid(scene, 12, -4, 20, -0.2f, true);
        start(scene, new Progress());
        run(1, 0, 0, 3);
        assertTrue(events.contains("hurt"));
        run(0, 0, 0, 6);
        assertTrue(events.contains("fallen"), "nobody swims in it for long");
    }

    @Test
    void waterPutsOutTheFire() {
        Scene scene = swim();
        liquid(scene, 8, 0, 10, 0.3f, true);
        start(scene, new Progress());
        run(1, 0, 0, 1.2f);
        assertTrue(game.stats(1).containsKey(Status.FIRE.stat));
        run(1, 0, 0, 1.5f);
        assertFalse(game.stats(1).containsKey(Status.FIRE.stat), game.stats(1).toString());
        assertTrue(events.contains("extinguish"));
    }

    @Test
    void enemiesDoNotGoIntoLava() {
        Scene scene = pit();
        Level.area(scene, 1, 16, 0, 6, 8, 12).height = 9;
        liquid(scene, 12, -4, 20, -0.2f, true);
        for (int i = 0; i < 4; i++) FreeLevels.put(scene, i % 2 == 0 ? "minion" : "warrior", 22 + i, 0, 2 + 2.5f * i, 0);
        // A bridge that only the player uses, to be seen from the other side.
        FreeLevels.wall(scene, 12, -1, 10.5f, 17, 0, 12);
        start(scene, new Progress());
        run(0, 1, 0, 1);
        for (int i = 0; i < 200 && me().x() < 15.5f; i++) run(1, me().z() < 11.1f ? 0.3f : 0, 0, STEP);
        run(0, 0, 0, 20);
        assertTrue(game.stats(1).get("room") == 1f, game.stats(1).toString());
        List<EntityState> foes = game.entities().stream().filter(DepthsBot::enemy).toList();
        assertEquals(4, foes.size());
        for (EntityState foe : foes) assertTrue(foe.y() > -0.05f && foe.health() == 1, foe.toString());
        assertTrue(foes.stream().anyMatch(foe -> foe.x() < 21.7f), "they come as close as they can: " + foes);
    }

    @Test
    void aBoxStaysWhereItWasInTheSaveAndHoldsTheGate() {
        start(button(), new Progress());
        // Behind it, and to the east as far as the button.
        run(0, -1, 0, 0.22f);
        run(1, 0, 0, 1.75f);
        EntityState box = being(PushedBox.FIRST_ID);
        assertTrue(box.x() > 7, box.toString());
        game.leave(1);
        Progress half = new com.google.gson.Gson().fromJson(new com.google.gson.Gson().toJson(saved), Progress.class);
        start(button(), half);
        assertEquals(box.x(), being(PushedBox.FIRST_ID).x(), 0.001f);
        assertEquals(box.z(), being(PushedBox.FIRST_ID).z(), 0.001f);
    }

    /** Pushed off the edge, and then its place is taken: it waits down there, and does not fall faster and faster. */
    @Test
    void aBoxWaitsUntilItsPlaceIsFree() {
        Scene scene = new Scene();
        FreeLevels.wall(scene, 0, -6, 0, 10, 0, 12);
        FreeLevels.wall(scene, 26, -6, 0, 32, 0, 12);
        rooms(scene, 5, 18, 29, 6);
        Entity box = scene.create("box");
        box.transform.position.set(8, 0, 6);
        box.add(new Pushable());
        start(scene, new Progress());
        for (int i = 0; i < 90 && being(PushedBox.FIRST_ID).y() > -0.5f; i++) run(1, 0, 0, STEP);
        assertTrue(being(PushedBox.FIRST_ID).y() < -0.5f, being(PushedBox.FIRST_ID).toString());
        for (int i = 0; i < 60 && me().x() > 8; i++) run(-1, 0, 0, STEP);
        float lowest = 0, fastest = 0;
        for (int i = 0; i < 600; i++) {
            run(0, 0, 0, STEP);
            lowest = Math.min(lowest, being(PushedBox.FIRST_ID).y());
            fastest = Math.min(fastest, being(PushedBox.FIRST_ID).verticalSpeed());
        }
        assertTrue(lowest < -50 && lowest > -65, "it is at " + lowest);
        assertTrue(fastest > -60, "it falls at " + fastest);
        run(-1, 0, 0, 0.5f);
        assertEquals(0, being(PushedBox.FIRST_ID).y(), 0.01f);
        assertEquals(8, being(PushedBox.FIRST_ID).x(), 0.01f);
    }

    /** Off the edge, where nobody lands, and so strong that it would take them there again. */
    @Test
    void whoComesBackDoesNotFlyOn() {
        Scene scene = new Scene();
        FreeLevels.wall(scene, 0, -6, 0, 32, 0, 12);
        rooms(scene, 6, 20, 26, 12);
        Entity entity = scene.create("pad");
        entity.transform.position.set(6, 0, 6);
        Push pad = entity.add(new Push());
        pad.pad = true;
        pad.width = pad.depth = 1.6f;
        pad.height = 0.2f;
        pad.pushX = -40;
        pad.pushY = 4;
        start(scene, new Progress());
        run(1, 0, 0, 0.6f);
        run(0, 0, 0, 3);
        assertTrue(events.contains("fallen"), me().toString());
        for (int i = 0; i < 150 && !events.contains("respawn"); i++) run(0, 0, 0, STEP);
        assertTrue(events.contains("respawn"));
        events.remove("fallen");
        run(0, 0, 0, 3);
        assertEquals(3, me().x(), 0.05f);
        assertFalse(events.contains("fallen"));
    }

    /** The commands of a slow network are late, and the lava of the last one is far away. */
    @Test
    void theLavaStaysWhereSomebodyFell() {
        Scene scene = pit();
        liquid(scene, 12, -4, 20, -0.2f, true);
        start(scene, new Progress());
        run(1, 0, 0, 3);
        for (int i = 0; i < 300 && !events.contains("fallen"); i++) run(0, 0, 0, STEP);
        assertTrue(events.contains("fallen"));
        for (int i = 0; i < 120; i++) game.tick(STEP);
        assertEquals(3, me().x(), 0.5f);
        assertFalse(game.stats(1).containsKey(Status.FIRE.stat), "it burns at the entrance");
        assertEquals(1, me().health(), 0);
    }

    // ---- What the client predicts ----

    /** One player with half a tenth of a second of latency. The client has to be right about where they will be, all the time. */
    private void agrees(Scene scene, float seconds, float[]... ways) {
        String file = Level.serializer().write(scene);
        long[] now = {0};
        GameServer server = new GameServer(new CrystalDepthsGame(Level.serializer().read(file), new Progress(), p -> {}), 30, DepthsAssets.open(), List.of());
        LocalConnection[] pair = LocalConnection.pair(() -> now[0], 50, 0);
        server.accept(pair[0]);
        GameClient client = new GameClient(pair[1], CrystalDepthsGame.VERSION, "Ana", "", new HeroPredictor(() -> Level.serializer().read(file)), null);
        List<float[]> guessed = new ArrayList<>();
        float worst = 0;
        String where = "";
        for (int tick = 0; tick < seconds * 30; tick++) {
            now[0] += 33;
            server.tick();
            client.poll();
            client.advance(STEP);
            EntityState me = client.entities().get(client.player());
            if (me == null) continue;
            float[] way = ways[Math.min(ways.length - 1, (int) (guessed.size() * STEP / seconds * ways.length))];
            client.input(way[0], way[1], 0, (int) way[2]);
            me = client.entities().get(client.player());
            guessed.add(new float[] {me.x(), me.y(), me.z()});
            // What the server says now was guessed when its last command was given.
            int then = guessed.size() - 1 - client.pendingInputs();
            EntityState real = client.latest().stream().filter(e -> e.id() == client.player()).findFirst().orElseThrow();
            if (then < 0) continue;
            float[] guess = guessed.get(then);
            float off = (float) Math.sqrt(Math.pow(guess[0] - real.x(), 2) + Math.pow(guess[1] - real.y(), 2) + Math.pow(guess[2] - real.z(), 2));
            if (off <= worst) continue;
            worst = off;
            where = real + " and not " + guess[0] + " " + guess[1] + " " + guess[2] + " at " + tick;
        }
        assertTrue(guessed.size() > seconds * 20);
        assertTrue(worst < 0.02f, worst + " " + where);
    }

    @Test
    void theClientSwimsAsTheServerSays() {
        Scene scene = swim();
        scene.all(Liquid.class).getFirst().currentZ = 1;
        agrees(scene, 8, new float[] {1, 0, 0}, new float[] {1, 0, 0}, new float[] {0.5f, 0.5f, CrystalDepthsGame.DIVE}, new float[] {0, 0, CrystalDepthsGame.DIVE}, new float[] {-0.3f, -0.6f, 0}, new float[] {1, 0, 0}, new float[] {1, 0, 0});
    }

    @Test
    void theClientFliesAsTheServerSays() {
        agrees(pad(), 5, new float[] {1, 0, 0}, new float[] {1, 0, 0}, new float[] {0, 0.4f, 0}, new float[] {0, 0, 0});
    }

    @Test
    void theClientPushesAsTheServerSays() {
        Scene scene = button();
        // In the way of the start.
        scene.all(Pushable.class).getFirst().entity().transform.position.set(6, 0, 6);
        agrees(scene, 8, new float[] {1, 0, 0}, new float[] {1, 0, 0}, new float[] {1, 0.2f, 0}, new float[] {-1, 0, 0}, new float[] {0, 1, 0});
    }

    @Test
    void theClientClimbsAsTheServerSays() {
        agrees(ladder(), 7, new float[] {1, 0, 0}, new float[] {1, 0, 0}, new float[] {1, 0, 0}, new float[] {-1, 0, 0}, new float[] {0, 0, 0});
    }

    /** The others are shown a little late, but not a box that this player pushes, or they would walk into it. */
    @Test
    void aBoxGoesWithWhoPushesIt() {
        Scene scene = button();
        scene.all(Pushable.class).getFirst().entity().transform.position.set(6, 0, 6);
        String file = Level.serializer().write(scene);
        long[] now = {0};
        GameServer server = new GameServer(new CrystalDepthsGame(Level.serializer().read(file), new Progress(), p -> {}), 30, DepthsAssets.open(), List.of());
        LocalConnection[] pair = LocalConnection.pair(() -> now[0], 60, 0), late = LocalConnection.pair(() -> now[0], 60, 0);
        server.accept(pair[0]);
        GameClient client = new GameClient(pair[1], CrystalDepthsGame.VERSION, "Ana", "", new HeroPredictor(() -> Level.serializer().read(file)), null), other = null;
        float worst = 0, before = 0, jump = 0;
        for (int tick = 0; tick < 330; tick++) {
            now[0] += 33;
            server.tick();
            for (GameClient each : other == null ? List.of(client) : List.of(client, other)) {
                each.poll();
                each.advance(STEP);
            }
            EntityState me = client.entities().get(client.player()), box = client.entities().get(PushedBox.FIRST_ID);
            if (me == null || box == null) continue;
            client.input(tick < 200 ? 1 : -1, 0, 0, 0);
            if (tick < 200) worst = Math.max(worst, me.x() + PlayerMotion.body().width / 2 - (box.x() - 0.5f));
            if (before > 0) jump = Math.max(jump, Math.abs(box.x() - before));
            before = box.x();
            if (tick != 220) continue;
            server.accept(late[0]);
            other = new GameClient(late[1], CrystalDepthsGame.VERSION, "Late", "", new HeroPredictor(() -> Level.serializer().read(file)), null);
        }
        assertTrue(before > 7, "it was not pushed: " + before);
        assertTrue(worst < 0.06f, "the hero is " + worst + " m inside the box that is shown");
        assertTrue(jump < 0.2f, "it jumps " + jump);
        EntityState real = client.latest().stream().filter(e -> e.id() == PushedBox.FIRST_ID).findFirst().orElseThrow();
        assertEquals(real.x(), before, 0.02f, "in the end it is where the server says");
        assertEquals(real.x(), other.entities().get(PushedBox.FIRST_ID).x(), 0.02f, "for who came later too");
    }

    // ---- The bots ----

    private float play(Scene scene, int players, int latency, int seconds) {
        String file = Level.serializer().write(scene);
        long[] now = {0};
        GameServer server = new GameServer(new CrystalDepthsGame(Level.serializer().read(file), new Progress(), p -> saved = p), 30, DepthsAssets.open(), List.of());
        List<GameClient> clients = new ArrayList<>();
        List<DepthsBot> bots = new ArrayList<>();
        for (int i = 0; i < players; i++) {
            LocalConnection[] pair = LocalConnection.pair(() -> now[0], latency, latency / 4);
            server.accept(pair[0]);
            GameClient client = new GameClient(pair[1], CrystalDepthsGame.VERSION, "Bot " + i, "", new HeroPredictor(() -> Level.serializer().read(file)), null);
            client.onEvent(e -> events.add(e.name()));
            clients.add(client);
            bots.add(new DepthsBot(client, () -> Level.serializer().read(file)));
        }
        GameClient first = clients.getFirst();
        for (int tick = 0; tick < seconds * 30; tick++) {
            if (first.stats().getOrDefault("won", 0f) > 0) return tick / 30f;
            now[0] += 33;
            server.tick();
            for (int i = 0; i < clients.size(); i++) {
                clients.get(i).poll();
                clients.get(i).advance(STEP);
                bots.get(i).tick();
            }
        }
        return -1;
    }

    private void won(String name, Scene scene) {
        for (int players : new int[] {1, 2, 3}) {
            float seconds = play(scene, players, players == 1 ? 0 : 60, 120);
            System.out.println(name + ", " + players + " bots: " + seconds + " s");
            assertTrue(seconds > 0, name + " with " + players);
        }
        assertFalse(events.contains("fallen"), name);
    }

    /** The walk of the editor finds the same ways as the bots. What it does not get to, {@link WayCheckTest} asks. */
    @Test
    void theCheckKnowsTheWay() {
        for (Scene scene : List.of(swim(), pad(), ladder())) assertEquals(List.of(), WayCheck.of(scene, Rooms.of(scene), List.of()).stream().map(Object::toString).toList());
    }

    @Test
    void aLevelThatNeedsASwimIsWonByBots() {
        assertTrue(play(pit(), 1, 0, 40) < 0, "without the water nobody crosses");
        events.clear();
        won("The swim", swim());
    }

    @Test
    void aLevelThatNeedsABoxOnAButtonIsWonByBots() {
        Scene without = button();
        without.remove(without.all(Pushable.class).getFirst().entity());
        assertTrue(play(without, 1, 0, 60) < 0, "without the box the gate shuts");
        won("The box", button());
    }

    @Test
    void aLevelThatNeedsAPadIsWonByBots() {
        won("The pad", pad());
    }

    @Test
    void aLevelThatNeedsALadderIsWonByBots() {
        won("The ladder", ladder());
    }
}
