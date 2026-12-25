package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.net.GameServer;
import dev.deritu.blockgine.net.InputCommand;
import dev.deritu.blockgine.net.LocalConnection;
import dev.deritu.blockgine.net.Message;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/** Levels that are not a row of rooms. */
class FreeLevelTest {
    private static final float STEP = 1 / 30f;
    private Progress saved;
    private CrystalDepthsGame game;
    private final List<GameEvent> events = new ArrayList<>();
    private final Map<Integer, InputCommand> last = new java.util.HashMap<>();

    private void start(Scene scene, Progress progress) {
        // From the file, as always.
        game = new CrystalDepthsGame(copy(scene), "the file", progress, p -> saved = p);
        game.join(1, "Ana");
        // To stand on the floor.
        for (int i = 0; i < 3; i++) tick();
    }

    private static Scene copy(Scene scene) {
        return Level.serializer().read(Level.serializer().write(scene));
    }

    private EntityState being(int id) {
        return game.entities().stream().filter(e -> e.id() == id).findFirst().orElseThrow();
    }

    private void tick() {
        game.tick(STEP);
        events.addAll(game.drainEvents());
    }

    /** Walks through some points, and fights whatever comes. */
    private void walk(int player, float... points) {
        for (int i = 0; i < points.length; i += 2) {
            for (int ticks = 0; ; ticks++) {
                EntityState me = being(player);
                float dx = points[i] - me.x(), dz = points[i + 1] - me.z(), far = (float) Math.hypot(dx, dz);
                if (far < 0.15f) break;
                assertTrue(ticks < 900, "could not reach " + points[i] + " " + points[i + 1] + " from " + me);
                float speed = Math.min(1, far / (PlayerMotion.SPEED * STEP));
                game.input(player, new InputCommand(1, dx / far * speed, dz / far * speed, 0, 0), STEP);
                tick();
            }
        }
    }

    private void fight(int player, String kind) {
        for (int ticks = 0; ticks < 1800; ticks++) {
            EntityState me = being(player), foe = game.entities().stream().filter(e -> e.type().equals(kind) && e.health() > 0 && !e.animation().equals("sleep"))
                    .min(java.util.Comparator.comparingDouble(e -> Math.hypot(e.x() - me.x(), e.z() - me.z()) + 10 * Math.abs(e.y() - me.y()))).orElse(null);
            if (foe == null) return;
            game.input(player, new InputCommand(1, 0, 0, (float) Math.atan2(foe.x() - me.x(), foe.z() - me.z()), CrystalDepthsGame.ATTACK | (ticks % 2 == 0 ? CrystalDepthsGame.POTION : 0)), STEP);
            tick();
        }
        fail("still fighting " + kind);
    }

    private boolean open(int door) {
        return being(CrystalDepthsGame.FIRST_DOOR + door).animation().equals("open");
    }

    private float stat(int player, String name) {
        return game.stats(player).get(name);
    }

    @Test
    void theAreasSayWhichPlaceIsWhichRoom() {
        Rooms rooms = Rooms.of(FreeLevels.tower());
        assertTrue(rooms.free());
        assertEquals(5, rooms.count());
        assertEquals(0, rooms.at(3, 0, 6));
        assertEquals(1, rooms.at(14, 0, 4), "one arm of the L");
        assertEquals(1, rooms.at(24, 0, 18), "and the other");
        assertEquals(4, rooms.at(14, FreeLevels.UP, 4), "over the first arm");
        assertEquals(0, rooms.at(-50, 0, 6), "outside is of the closest one");
        assertEquals(4, rooms.at(18, 40, 6));
        Rooms.Door up = rooms.doors().get(3);
        assertTrue(up.joins(3) && up.joins(4));
        Vector3f in = rooms.entrance(4);
        assertEquals(4, rooms.at(in));
        assertTrue(in.distance(22, FreeLevels.UP, 17.5f) < 0.01f, in.toString());
        assertEquals(1, Math.abs(Math.sin(rooms.facing(1))), 0.001);
        for (int room = 0; room < 5; room++) assertEquals(room, rooms.at(rooms.entrance(room)));
        assertTrue(rooms.fell(new Vector3f(18, -12.1f, -5)) && !rooms.fell(new Vector3f(18, -11.9f, -5)));
    }

    @Test
    void aTurnedAreaTurnsItsBox() {
        Scene scene = new Scene();
        Area area = Level.area(scene, 0, 0, 0, 0, 20, 2);
        Level.area(scene, 1, 0, 0, 8, 2, 2);
        assertEquals(1, Rooms.of(scene).at(0, 0, 6));
        area.entity().transform.yaw((float) Math.PI / 2);
        assertEquals(0, Rooms.of(scene).at(0, 0, 6));
        area.entity().transform.yaw((float) Math.PI / 4);
        assertEquals(0, Rooms.of(scene).at(-5, 0, 5));
        assertEquals(0, Rooms.of(scene).at(5, 0, -5));
    }

    @Test
    void aRoomOpensAllItsDoorsAndOneOfThemIsOptional() {
        start(FreeLevels.tower(), new Progress());
        tick();
        assertTrue(open(0), "nobody is in the first room");
        assertFalse(open(1) || open(2) || open(3));
        walk(1, 14, 6);
        assertEquals(1, stat(1, "room"));
        assertEquals(1, stat(1, "enemies"));
        assertEquals(1, saved.room);
        fight(1, "minion");
        assertTrue(open(1) && open(2), "both of the L");
        assertFalse(open(3));
        // The last room does not need the optional one.
        walk(1, 24, 4, 26, 10, 26, 24, 25, 31, 22, 31, 22, 22);
        assertEquals(3, stat(1, "room"));
        assertTrue(being(1).y() > 4.5f, being(1).toString());
        assertTrue(open(3));
        walk(1, 22, 17);
        assertEquals(4, stat(1, "room"));
        assertEquals(1, stat(1, "enemies"), "the one downstairs is of another room");
        fight(1, "warrior");
        tick();
        assertTrue(game.entities().stream().anyMatch(e -> e.type().equals("crystal")));
        assertFalse(Progress.has(saved.visited, 2));
        assertFalse(game.won());
        EntityState crystal = game.entities().stream().filter(e -> e.type().equals("crystal")).findFirst().orElseThrow();
        assertEquals(FreeLevels.UP, crystal.y(), 0.2f);
        for (int i = 0; i < 20; i++) tick();
        walk(1, crystal.x() + 0.6f, crystal.z());
        assertTrue(game.won());
        assertTrue(saved.won);
    }

    @Test
    void anEnemyWalksRoundACorner() {
        start(FreeLevels.tower(), new Progress());
        tick();
        walk(1, 14, 6);
        EntityState before = game.entities().stream().filter(e -> e.type().equals("minion") && e.z() > 0).findFirst().orElseThrow();
        assertEquals(16, before.z(), 0.1f, "from here it cannot be seen");
        for (int i = 0; i < 30 * 12; i++) tick();
        EntityState after = being(before.id());
        assertTrue(after.x() < 16.5f && after.z() < 8, after.toString());
    }

    @Test
    void nobodyFightsThroughAFloor() {
        Scene scene = FreeLevels.tower();
        FreeLevels.put(scene, "warrior", 16, FreeLevels.UP, 4, 0);
        start(scene, new Progress());
        tick();
        walk(1, 14, 6, 16, 4);
        float health = stat(1, "health");
        for (int i = 0; i < 60; i++) {
            game.input(1, new InputCommand(1, 0, 0, i, CrystalDepthsGame.SPIN * (i % 2)), STEP);
            tick();
        }
        assertEquals(health, stat(1, "health"), 0.01f);
        assertTrue(game.entities().stream().filter(e -> e.type().equals("warrior")).allMatch(e -> e.health() == 1 && e.animation().equals("sleep")));
    }

    @Test
    void whoeverFallsComesBackToTheNewestRoom() {
        start(FreeLevels.tower(), new Progress());
        tick();
        walk(1, 14, 6);
        fight(1, "minion");
        walk(1, 18, 4, 18, -2);
        for (int i = 0; i < 30 * 12 && stat(1, "respawn") == 0; i++) {
            game.input(1, new InputCommand(1, 0, -1, 0, 0), STEP);
            tick();
        }
        assertTrue(stat(1, "respawn") > 0, being(1).toString());
        for (int i = 0; i < 100; i++) tick();
        assertEquals(0, stat(1, "respawn"));
        assertEquals(2, stat(1, "room"));
        assertEquals(1, stat(1, "falls"));
        assertEquals(0, being(1).y(), 0.05f);
    }

    @Test
    void itGoesOnFromTheMiddle() {
        start(FreeLevels.tower(), new Progress());
        tick();
        walk(1, 14, 6);
        fight(1, "minion");
        walk(1, 24, 4, 26, 10, 26, 24);
        game.keep();
        Progress half = saved;
        assertNotNull(half.moment);
        start(FreeLevels.tower(), half);
        tick();
        assertEquals(26, being(1).x(), 0.2f);
        assertEquals(24, being(1).z(), 0.2f);
        assertTrue(open(0) && open(1) && open(2) && open(3));
        assertEquals(1, game.entities().stream().filter(e -> e.type().equals("minion") && e.health() > 0).count(), "only the one of the optional room");
        // Without the moment: at the door of the newest room, and what was cleared stays empty.
        start(FreeLevels.tower(), half.fromTheRoom());
        tick();
        assertEquals(3, stat(1, "room"));
        assertTrue(open(0) && open(1) && open(2));
        assertEquals(1, game.entities().stream().filter(e -> e.type().equals("minion")).count());
        // After winning, the level begins again.
        Progress won = half.copy();
        won.won = true;
        start(FreeLevels.tower(), won);
        assertEquals(0, stat(1, "room"));
        assertEquals(2, game.entities().stream().filter(e -> e.type().equals("minion")).count());
    }

    @Test
    void theSignalOfARoomGoesOutOnce() {
        Scene scene = FreeLevels.tower();
        Entity prize = scene.create("prize");
        prize.transform.position.set(26, 0, 2);
        Pickup pickup = prize.add(new Pickup());
        pickup.on = "room 1 cleared";
        pickup.coins = 5;
        start(scene, new Progress());
        tick();
        walk(1, 14, 6);
        String type = Pickup.TYPE + prize.id();
        assertTrue(game.entities().stream().noneMatch(e -> e.type().equals(type)));
        fight(1, "minion");
        for (int i = 0; i < 5; i++) tick();
        assertEquals(1, game.entities().stream().filter(e -> e.type().equals(type)).count());
        game.keep();
        start(scene, saved);
        for (int i = 0; i < 5; i++) tick();
        assertEquals(1, game.entities().stream().filter(e -> e.type().equals(type)).count());
    }

    @Test
    void anEditedSaveNeverLosesTheLevel() {
        for (Consumer<Progress> edit : List.<Consumer<Progress>>of(p -> p.room = 59, p -> p.visited = p.cleared = -1, p -> p.visited = Long.MIN_VALUE, p -> {
            p.room = 4;
            p.visited = 1 << 4;
        })) {
            Progress progress = new Progress();
            edit.accept(progress);
            start(FreeLevels.tower(), progress);
            tick();
            assertTrue(being(1).health() > 0);
            assertTrue(stat(1, "room") < 5);
        }
        // A row knows nothing of all this.
        saved = null;
        Progress row = new Progress();
        row.visited = row.cleared = -1;
        start(Level.build(), row);
        tick();
        assertEquals(0, saved == null ? 0 : saved.visited);
        assertFalse(game.stats(1).containsKey("visited0"));
        assertFalse(open(0));
    }

    @Test
    void aHostileLevelIsRefusedWithItsReason() {
        refused("The order of a room goes from 0 to 59", scene -> Level.area(scene, 60, 0, 0, 0, 5, 5));
        refused("The order of a room goes from 0 to 59", scene -> Level.area(scene, -1, 0, 0, 0, 5, 5));
        refused("The order of a room goes from 0 to 59", scene -> Level.area(scene, Integer.MIN_VALUE, 0, 0, 0, 5, 5));
        refused("No room has the order 0", scene -> scene.all(Area.class).forEach(area -> area.order++));
        refused("The start must be in the room", scene -> scene.all(Area.class).forEach(area -> area.order = 4 - area.order));
        refused("no valid position", scene -> Level.area(scene, 1, Float.NaN, 0, 0, 5, 5));
        refused("no valid position", scene -> Level.area(scene, 1, 1e30f, 0, 0, 5, 5));
        refused("More than 500 areas", scene -> {
            for (int i = 0; i < 500; i++) Level.area(scene, 1, i, 0, 0, 5, 5);
        });
        refused("More than 100 doors", scene -> {
            for (int i = 0; i < 100; i++) FreeLevels.put(scene, "door", i, 0, 0, 0);
        });
        // Any size is a size, and the rules go on.
        Scene scene = FreeLevels.tower();
        Area odd = Level.area(scene, 7, 100, 0, 0, Float.NaN, -5);
        odd.height = Float.POSITIVE_INFINITY;
        game = new CrystalDepthsGame(scene, new Progress(), p -> {});
        game.join(1, "Ana");
        for (int i = 0; i < 30; i++) tick();
        assertTrue(open(0), game.stats(1).toString());
    }

    private void refused(String why, Consumer<Scene> edit) {
        Scene scene = FreeLevels.tower();
        edit.accept(scene);
        String said = assertThrows(IllegalArgumentException.class, () -> new CrystalDepthsGame(scene, new Progress(), p -> {})).getMessage();
        assertTrue(said.contains(why), said);
    }

    /** Players that go through the real network client. Returns the seconds of play, or fails. */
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
        return fail("not won: " + first.stats() + " " + first.entities().get(first.player()));
    }

    @Test
    void theBotFindsItsWay() {
        System.out.println("Free level, solo: " + play(FreeLevels.tower(), 1, 0, 300) + " s");
        assertEquals(0b11111, saved.visited, "it looked at all of it");
        assertTrue(saved.coins >= 50);
    }

    @Test
    void twoBotsFindTheirWayWithLatency() {
        System.out.println("Free level, co-op: " + play(FreeLevels.tower(), 2, 60, 300) + " s");
    }

    @Test
    void theOneOfTheWizardCanBeWon() {
        System.out.println("The free level of the wizard: " + play(Level.free(), 1, 0, 60) + " s");
    }

    @Test
    void aTickIsBoundedWithManyEnemies() {
        Scene scene = FreeLevels.tower();
        for (int i = 0; i < 100; i++) FreeLevels.put(scene, i % 2 == 0 ? "minion" : "warrior", 21 + i % 7, 0, 9 + i / 7 * 0.7f, 0);
        start(scene, new Progress());
        tick();
        walk(1, 13.5f, 6);
        long worst = 0, begin = System.nanoTime();
        for (int i = 0; i < 300; i++) {
            long before = System.nanoTime();
            tick();
            worst = Math.max(worst, System.nanoTime() - before);
        }
        System.out.printf("100 enemies that look for a player: %.2f ms per tick, worst %.2f%n", (System.nanoTime() - begin) / 300e6, worst / 1e6);
        assertTrue((System.nanoTime() - begin) / 300e6 < 15);
    }

    /** Only what changes travels, so a large level costs no more than what is awake in it. */
    @Test
    void whatSleepsDoesNotTravel() {
        Scene scene = FreeLevels.tower();
        for (int i = 0; i < 150; i++) FreeLevels.put(scene, "warrior", 13 + i % 14, FreeLevels.UP, 1 + i / 14, 0);
        start(scene, new Progress());
        for (int i = 0; i < 60; i++) tick();
        Message.Snapshot before = new Message.Snapshot(1, 1, List.copyOf(game.entities()), Map.copyOf(game.stats(1)));
        tick();
        Message.Snapshot after = new Message.Snapshot(2, 2, List.copyOf(game.entities()), Map.copyOf(game.stats(1)));
        assertTrue(Message.since(before, after).encode().length < 200, "" + Message.since(before, after).encode().length);
    }

    @Test
    void theCheckWalksALevelOfAnyShape() {
        assertEquals(List.of(), problems(FreeLevels.tower()));
        assertEquals(List.of(), problems(Level.free()));
        Scene shut = FreeLevels.tower();
        // Past the place where whoever falls comes back.
        FreeLevels.wall(shut, 23.5f, 0, 23.5f, 28, 5, 24.5f);
        List<String> found = problems(shut);
        assertTrue(found.contains("The players cannot reach it from where they start"), found.toString());
        assertTrue(problems(edited(scene -> Level.area(scene, 7, 60, 0, 0, 5, 5))).contains("No room has the order {0}, which comes before this one"));
        assertTrue(problems(edited(scene -> Level.area(scene, 3, 6, 0, 6, 5, 5))).contains("It is inside the room {0} too, and what is there belongs to only one of them"));
        assertTrue(problems(edited(scene -> FreeLevels.put(scene, "door", 6, 0, 6, 0))).contains("This door has the same room on both sides, and joins nothing"));
        assertTrue(problems(edited(scene -> FreeLevels.put(scene, "minion", 60, 0, 6, 0))).contains("It is outside all the rooms, so it belongs to the closest one: {0}"));
        List<String> start = problems(edited(scene -> scene.all(Area.class).forEach(area -> area.order = 4 - area.order)));
        assertTrue(start.contains("The start must be in the room of order 0"), start.toString());
        assertTrue(problems(edited(scene -> Level.area(scene, 99, 0, 0, 0, 5, 5))).contains("The order of a room goes from 0 to {0}"));
    }

    private static Scene edited(Consumer<Scene> edit) {
        Scene scene = FreeLevels.tower();
        edit.accept(scene);
        return scene;
    }

    private static List<String> problems(Scene scene) {
        return LevelCheck.of(scene, Level.serializer(), List.of("start"), model -> true, model -> List.of(), sound -> true).stream().map(problem -> problem.text()).toList();
    }
}
