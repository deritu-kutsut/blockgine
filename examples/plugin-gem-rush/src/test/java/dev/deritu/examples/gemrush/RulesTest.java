package dev.deritu.examples.gemrush;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.core.SaveStore;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.net.GameServer;
import dev.deritu.blockgine.net.InputCommand;
import dev.deritu.blockgine.net.LocalConnection;
import dev.deritu.blockgine.net.Message;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.BooleanSupplier;
import java.util.function.IntFunction;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RulesTest {
    private static final float TICK = 1 / 30f;
    private static final InputCommand STILL = new InputCommand(0, 0, 0, 0, 0);

    @TempDir
    Path folder;
    private SaveStore saves;
    private Rules rules;
    private List<GameEvent> events;

    @BeforeEach
    void begin() {
        saves = new SaveStore(folder);
        rules = new Rules(saves, new Random(5));
        events = new ArrayList<>();
    }

    /** The best score is written by another thread, which would find its folder gone or leave a file in it while it is deleted. */
    @AfterEach
    void written() {
        saves.finish();
    }

    /** One tick in which each player does what {@code command} says. */
    private void tick(IntFunction<InputCommand> command) {
        for (EntityState player : players()) rules.input(player.id(), command.apply(player.id()), TICK);
        rules.tick(TICK);
        events = rules.drainEvents();
    }

    private void until(BooleanSupplier done, IntFunction<InputCommand> command) {
        events = List.of();
        for (int i = 0; i < 30 * 200; i++) {
            if (done.getAsBoolean()) return;
            tick(command);
        }
        fail("It never happened");
    }

    private InputCommand bot(int id) {
        return Bot.command(0, rules.entities(), rules.stats(id), id);
    }

    private InputCommand to(int id, float x, float z, int buttons) {
        return new InputCommand(0, (x - player(id).x()) * 3, (z - player(id).z()) * 3, 0, buttons).sanitized();
    }

    private boolean happened(String name) {
        return event(name) != null;
    }

    private GameEvent event(String name) {
        return events.stream().filter(e -> e.name().equals(name)).findFirst().orElse(null);
    }

    private List<EntityState> players() {
        return rules.entities().stream().filter(e -> e.type().startsWith("player:")).toList();
    }

    private EntityState player(int id) {
        return rules.entities().stream().filter(e -> e.id() == id).findFirst().orElseThrow();
    }

    private long gems() {
        return rules.entities().stream().filter(e -> e.type().equals("gem")).count();
    }

    private int phase() {
        return rules.stats(1).get("phase").intValue();
    }

    private float score(int id) {
        return rules.stats(1).get("score:" + id);
    }

    @Test
    void gemsAreTakenToTheBaseAndMoreAtOnceAreWorthMore() {
        rules.join(1, "One");
        until(() -> player(1).health() == 4, this::bot);
        assertEquals(0, score(1), "only the base gives points");
        until(() -> happened("scored"), id -> player(1).health() > 0 ? to(1, 0, 0, 0) : bot(1));
        float points = event("scored").amount();
        assertEquals(points, score(1));
        assertEquals(0, player(1).health());
        assertEquals(1, Rules.points(1));
        assertEquals(10, Rules.points(4));
        assertEquals(36, Rules.points(Motion.MAX_LOAD));
    }

    @Test
    void carryingMakesItSlower() {
        rules.join(1, "One");
        until(() -> phase() == Rules.PLAY, id -> STILL);
        float[] fastest = new float[Motion.MAX_LOAD + 1];
        for (int i = 0; i < 30 * 40; i++) {
            EntityState before = player(1);
            tick(this::bot);
            EntityState after = player(1);
            boolean hit = !after.animation().isEmpty() || !before.animation().isEmpty();
            if (!hit && before.health() == after.health()) {
                int load = (int) after.health();
                fastest[load] = Math.max(fastest[load], (float) Math.hypot(after.x() - before.x(), after.z() - before.z()) / TICK);
            }
        }
        for (int load = 0; load <= 3; load++) assertEquals(Motion.speed(load), fastest[load], 0.02f, "with " + load);
        assertTrue(Motion.speed(Motion.MAX_LOAD) < Motion.speed(0) * 0.6f);
    }

    @Test
    void aDashPushesAndMakesTheOtherDropEverything() {
        rules.join(1, "One");
        rules.join(2, "Two");
        until(() -> player(1).health() >= 3, id -> id == 1 ? bot(1) : STILL);
        InputCommand[] chase = new InputCommand[1];
        // The other one waits far from the hazards until it arrives.
        until(() -> happened("hit") && event("hit").entity() == 1 && event("hit").amount() > 0, id -> {
            if (id == 1) return player(1).health() < 3 ? bot(1) : to(1, 0.5f, -7.5f, 0);
            boolean near = Math.hypot(player(1).x() - player(2).x(), player(1).z() - player(2).z()) < 3;
            chase[0] = to(2, player(1).x(), player(1).z(), near ? Motion.DASH : 0);
            return chase[0];
        });
        assertEquals("dashing", player(2).animation());
        assertEquals("stunned", player(1).animation());
        assertEquals(0, player(1).health());
        float lost = event("hit").amount();
        assertTrue(lost >= 3);
        assertTrue(gems() >= lost, "they are on the floor again");
        float x = player(1).x(), z = player(1).z();
        tick(id -> new InputCommand(0, 1, 0, 0, Motion.DASH));
        assertTrue(Math.hypot(player(1).x() - x, player(1).z() - z) > 0.3, "it flies away");
        assertFalse(happened("hit"), "nothing hits it again so soon");
    }

    @Test
    void theSweeperAndTheBouldersAlsoMakeItDropThem() {
        for (float[] place : new float[][] {{4.5f, 0, 0}, {10, Arena.LANE_Z, 1}}) {
            begin();
            rules.join(1, "One");
            until(() -> happened("hit") && event("hit").amount() > 0 && Math.hypot(event("hit").x() - place[0], event("hit").z() - place[1]) < 1, id -> player(1).health() < 1 ? bot(1) : to(1, place[0], place[1], 0));
            GameEvent hit = event("hit");
            boolean boulder = rules.entities().stream().anyMatch(e -> e.type().equals("boulder") && Math.hypot(e.x() - hit.x(), e.z() - hit.z()) < 1.5);
            assertEquals(place[2] == 1, boulder);
            assertEquals(0, player(1).health());
        }
    }

    @Test
    void theRoundEndsAndAnotherOneBegins() {
        rules.join(1, "One");
        rules.join(2, "Two");
        assertEquals(Rules.READY, phase());
        until(() -> phase() == Rules.PLAY, id -> STILL);
        assertEquals(Rules.ROUND_SECONDS, rules.stats(1).get("time"), 0.1f);
        until(() -> happened("over"), this::bot);
        assertEquals(Rules.RESULTS, phase());
        GameEvent over = event("over");
        assertEquals(Math.max(score(1), score(2)), over.amount());
        assertTrue(over.amount() > 0);
        assertEquals(0, gems());
        for (EntityState player : players()) assertEquals(0, player.health());
        int waited = 0;
        for (; phase() == Rules.RESULTS; waited++) tick(id -> STILL);
        assertEquals(Rules.RESULTS_SECONDS, waited * TICK, 0.1f);
        assertEquals(0, score(1) + score(2));

        until(() -> phase() == Rules.RESULTS, id -> STILL);
        for (waited = 0; phase() == Rules.RESULTS; waited++) tick(id -> new InputCommand(0, 0, 0, 0, id == 2 ? Rules.AGAIN : 0));
        assertTrue(waited * TICK > 1.9f && waited * TICK < 2.2f, "the results are seen for a moment, but nobody has to wait");
    }

    @Test
    void theBestScoreAloneIsKept() {
        rules.join(1, "One");
        assertEquals(0, rules.stats(1).get("best"));
        until(() -> happened("over"), this::bot);
        float best = score(1);
        assertTrue(best > 0);
        assertTrue(happened("record"));
        assertEquals(best, rules.stats(1).get("best"));

        rules = new Rules(saves, new Random(1));
        rules.join(1, "One");
        assertEquals(best, rules.stats(1).get("best"), "also in another match");
        until(() -> happened("over"), id -> STILL);
        assertFalse(happened("record"));
        assertEquals(best, rules.stats(1).get("best"));
    }

    @Test
    void aRoundWithCompanyIsNoRecord() {
        rules.join(1, "One");
        until(() -> phase() == Rules.PLAY, id -> STILL);
        rules.join(2, "Two");
        tick(id -> STILL);
        rules.leave(2);
        until(() -> happened("over"), this::bot);
        assertTrue(score(1) > 0);
        assertFalse(happened("record"));
        assertNull(saves.load("best", Rules.Best.class));
    }

    @Test
    void aDamagedSaveIsNoReasonNotToPlay() throws Exception {
        for (String text : new String[] {"{\"score\":-50}", "{\"score\":\"many\"}", "{", "", "[]"}) {
            Files.writeString(folder.resolve("best.json"), text);
            rules = new Rules(saves, new Random(1));
            assertEquals(0, rules.stats(1).get("best"), text);
        }
    }

    @Test
    void whoLeavesDropsTheGems() {
        rules.join(1, "One");
        rules.join(2, "Two");
        until(() -> player(2).health() >= 2, id -> id == 2 ? bot(2) : STILL);
        long before = gems();
        float load = player(2).health();
        rules.leave(2);
        assertEquals(before + load, gems());
        assertEquals(1, players().size());
        assertNull(rules.stats(1).get("score:2"));
        rules.leave(1);
        rules.leave(1);
        rules.join(3, "Three");
        assertEquals(Rules.READY, phase(), "an empty arena begins again");
        assertEquals(0, gems());
    }

    @Test
    void eightPlayersHaveTheirOwnColourAndStayInside() {
        for (int id = 1; id <= Rules.MAX_PLAYERS; id++) rules.join(id, "P" + id);
        assertEquals(8, players().stream().map(ArenaView::dye).distinct().count());
        rules.leave(3);
        rules.join(9, "a:b:c");
        assertEquals(8, players().stream().map(ArenaView::dye).distinct().count());
        assertEquals("a:b:c", ArenaView.name(player(9)));
        Random random = new Random(3);
        for (int i = 0; i < 30 * 95; i++) {
            tick(id -> id % 2 == 0 ? bot(id) : new InputCommand(0, random.nextFloat() * 2 - 1, random.nextFloat() * 2 - 1, 0, random.nextInt()).sanitized());
            for (EntityState e : rules.entities()) {
                if (e.type().equals("boulder")) continue;
                assertTrue(Math.abs(e.x()) <= Arena.HALF_X && Math.abs(e.z()) <= Arena.HALF_Z && e.y() >= 0, () -> "outside: " + e);
                assertTrue(e.health() >= 0 && e.health() <= Motion.MAX_LOAD);
            }
        }
    }

    @Test
    void nothingIsInTheWayOfTheBoulders() {
        for (Arena.Lane lane : Arena.LANES) {
            for (float way = 0; way < lane.length(); way += 0.2f) {
                float x = lane.x() + lane.dirX() * way, z = lane.z() + lane.dirZ() * way;
                var boulder = dev.deritu.blockgine.physics.Box.centered(x, 0, z, Rules.BOULDER_RADIUS * 2, 1, Rules.BOULDER_RADIUS * 2);
                assertTrue(Arena.OBSTACLES.stream().noneMatch(boulder::overlaps), lane.toString());
            }
        }
    }

    @Test
    void aCheatingClientGainsNothing() {
        GameServer server = new GameServer(rules, 30, new AssetDatabase(), List.of());
        LocalConnection[] pair = LocalConnection.pair();
        server.accept(pair[0]);
        pair[1].send(new Message.Hello(Message.PROTOCOL, "", "Cheat", "").encode());
        server.tick();
        pair[1].send(new Message.Ready().encode());
        server.tick();
        float[] odd = {Float.NaN, Float.POSITIVE_INFINITY, -1e38f, 50, -0f};
        Random random = new Random(1);
        EntityState before = player(1);
        for (int i = 1; i < 30 * 30; i++) {
            // Three commands in each tick, and all the buttons at once.
            for (int j = 0; j < 3; j++) pair[1].send(new Message.Input(new InputCommand(i * 3 + j, odd[random.nextInt(5)], odd[random.nextInt(5)], odd[random.nextInt(5)], random.nextInt())).encode());
            server.tick();
        }
        EntityState after = player(1);
        assertTrue(Float.isFinite(after.x()) && Float.isFinite(after.z()) && Float.isFinite(after.yaw()));
        assertNotEquals(before, after);
        // The next ones find the saved time already spent: one step for each tick.
        for (int i = 3000; i < 3060; i++) {
            float x = player(1).x(), z = player(1).z();
            for (int j = 0; j < 3; j++) pair[1].send(new Message.Input(new InputCommand(i * 3 + j, 50, 0, 0, 0)).encode());
            server.tick();
            assertTrue(Math.hypot(player(1).x() - x, player(1).z() - z) < 1.1);
        }
        // Someone who is not in the match.
        rules.input(77, new InputCommand(1, 1, 1, 0, -1), TICK);
        rules.leave(77);
        assertTrue(rules.stats(77).containsKey("time"));
        assertEquals(1, players().size());
    }
}
