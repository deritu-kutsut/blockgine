package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.logic.Hazard;
import dev.deritu.blockgine.logic.Timer;
import dev.deritu.blockgine.logic.Trigger;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.net.InputCommand;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The rules, one by one, on the server alone. */
class RulesTest {
    private static final float STEP = 1 / 30f;
    private Progress saved;
    private CrystalDepthsGame game;
    private final List<GameEvent> events = new ArrayList<>();
    private int sequence;

    private void start(Progress progress) {
        game = new CrystalDepthsGame(DepthsAssets.level(DepthsAssets.open()), progress, p -> saved = p);
        game.join(1, "Ana");
    }

    private EntityState me() {
        return game.entities().stream().filter(e -> e.id() == 1).findFirst().orElseThrow();
    }

    private float stat(String name) {
        return game.stats(1).get(name);
    }

    private long count(String type) {
        return game.entities().stream().filter(e -> e.type().equals(type)).count();
    }

    private long happened(String name) {
        return events.stream().filter(e -> e.name().equals(name)).count();
    }

    private void press(float x, float z, float aim, int buttons) {
        game.input(1, new InputCommand(++sequence, x, z, aim, buttons), STEP);
        game.tick(STEP);
        events.addAll(game.drainEvents());
    }

    /** Walks in a straight line, round nothing. */
    private void walk(float x, float z) {
        for (int i = 0; i < 400; i++) {
            float dx = x - me().x(), dz = z - me().z(), far = (float) Math.hypot(dx, dz);
            if (far < 0.12f) return;
            float speed = Math.min(1, far / (PlayerMotion.SPEED * STEP));
            press(dx / far * speed, dz / far * speed, 0, 0);
        }
        fail("could not reach " + x + " " + z + " from " + me());
    }

    @Test
    void theNetworkOnlyCarriesWhatChanges() {
        start(new Progress());
        dev.deritu.blockgine.net.Message.Snapshot last = null;
        long whole = 0, sent = 0;
        for (int i = 1; i <= 600; i++) {
            press(i % 120 < 60 ? 1 : -1, 0, 0, i % 40 == 0 ? CrystalDepthsGame.ATTACK : 0);
            var now = new dev.deritu.blockgine.net.Message.Snapshot(i, i, List.copyOf(game.entities()), java.util.Map.copyOf(game.stats(1)));
            whole += now.encode().length;
            sent += (last == null ? now : dev.deritu.blockgine.net.Message.since(last, now)).encode().length;
            last = now;
        }
        System.out.println("Network, bytes per tick: " + whole / 600 + " whole, " + sent / 600 + " sent");
        assertTrue(sent < whole / 4, sent + " of " + whole);
    }

    private static Progress at(int room) {
        Progress progress = new Progress();
        progress.room = room;
        return progress;
    }

    @Test
    void aDodgeIsFastSafeAndHasARest() {
        start(new Progress());
        float from = me().x();
        press(1, 0, 0, CrystalDepthsGame.DODGE);
        assertEquals("dodge", me().animation());
        assertTrue(stat("dodge") > 0);
        for (int i = 0; i < 8; i++) press(0, 0, 0, CrystalDepthsGame.DODGE | CrystalDepthsGame.ATTACK);
        assertTrue(me().x() - from > 3.2f && me().x() - from < 5, "moved " + (me().x() - from));
        for (int i = 0; i < 10; i++) press(0, 0, 0, CrystalDepthsGame.DODGE);
        assertEquals(1, happened("dodge"), "it rests before the next one");
        for (int i = 0; i < 20; i++) press(0, 0, 0, CrystalDepthsGame.DODGE);
        assertEquals(2, happened("dodge"));
    }

    @Test
    void aDodgeDoesNotCrossWalls() {
        start(new Progress());
        for (int i = 0; i < 200; i++) press(0, -1, 0, CrystalDepthsGame.DODGE);
        assertTrue(me().z() > 0 && me().y() > -0.1f, me().toString());
    }

    @Test
    void theThirdBlowIsTheStrongOne() {
        start(new Progress());
        for (int i = 0; i < 45; i++) press(0, 0, 0, CrystalDepthsGame.ATTACK);
        assertEquals(1, happened("finish"));
        assertTrue(happened("swing") >= 2);
        // After a while without attacking it starts again.
        for (int i = 0; i < 60; i++) press(0, 0, 0, 0);
        events.clear();
        press(0, 0, 0, CrystalDepthsGame.ATTACK);
        assertEquals(1, happened("swing"));
    }

    @Test
    void aBarrelBreaksDropsSomethingAndLetsThrough() {
        start(new Progress());
        long before = count("barrel");
        walk(3.8f, 3.6f);
        for (int i = 0; i < 12; i++) press(0, 0, (float) Math.PI, CrystalDepthsGame.ATTACK);
        assertTrue(happened("smash") >= 1);
        assertEquals(before - happened("smash"), count("barrel"));
        // One thing each: a potion, coins or an item, which is around the barrel.
        long items = game.entities().stream().filter(e -> e.type().startsWith(Look.DROP)).count() + happened("pick");
        assertEquals(happened("smash"), count("coin") + happened("coin") + count("potion") + happened("potion") + items);
        walk(3.8f, 1.7f);
    }

    @Test
    void shrinesSellUpgradesThatAreSaved() {
        Progress rich = at(4);
        rich.coins = 50;
        rich.sword = true;
        start(rich);
        // The shrines are in the room before.
        walk(78, 6);
        walk(75.2f, 3);
        assertEquals(2, stat("shrine"));
        assertEquals(20, stat("price"));
        press(0, 0, 0, CrystalDepthsGame.INTERACT);
        assertEquals(30, stat("coins"));
        assertEquals(120, stat("maxHealth"));
        assertEquals(120, stat("health"));
        assertEquals(1, saved.vigor);
        assertEquals(30, saved.coins);
        press(0, 0, 0, 0);
        press(0, 0, 0, CrystalDepthsGame.INTERACT);
        assertEquals(1, happened("refuse"), "the second level costs 40");
        assertEquals(1, saved.vigor);
        Progress full = at(4);
        full.coins = 1000;
        full.vigor = 50;
        start(full);
        assertEquals(200, stat("maxHealth"), "a file cannot go over the limit");
        walk(78, 6);
        walk(75.2f, 3);
        press(0, 0, 0, CrystalDepthsGame.INTERACT);
        assertEquals(1000, stat("coins"));
    }

    @Test
    void theSecretOpensWithBothButtons() {
        Progress strong = at(2);
        strong.vigor = 5;
        strong.potions = 9;
        start(strong);
        assertEquals(0, count("coin"));
        walk(42.5f, 13.4f);
        for (int i = 0; i < 30; i++) press(0, 0, 0, 0);
        assertEquals(0, happened("message"));
        walk(47, 14);
        walk(53.9f, 14);
        for (int i = 0; i < 75; i++) press(0, 0, 0, 0);
        assertEquals(1, happened("message"));
        assertTrue(count("coin") >= 1);
    }

    @Test
    void eachVictoryGoesDeeper() {
        Progress won = at(4);
        won.won = true;
        won.sword = true;
        won.might = 2;
        won.seconds = 300;
        won.best = 300;
        start(won);
        press(0, 0, 0, 0);
        assertEquals(1, stat("depth"));
        assertEquals(0, stat("room"));
        assertTrue(stat("time") < 1);
        assertEquals(300, stat("best"));
        assertEquals(Goods.of("diamond_sword").number, stat("bag0"), "what they had stays with them");
        assertEquals(0, stat("sword"), "and the chest has something again");
    }

    // ---- Goals ----

    private static Goal goal(Scene level) {
        return level.create("goal").add(new Goal());
    }

    private static void removeAltar(Scene level) {
        for (Entity e : List.copyOf(level.entities())) if (e.name.equals("altar")) e.remove();
    }

    private static Timer timer(Scene level, String signal, float seconds) {
        Timer timer = level.create("timer").add(new Timer());
        timer.signal = signal;
        timer.every = seconds;
        return timer;
    }

    /** Kills whoever is at the start with each beat. */
    private static Hazard deadly(Scene level) {
        Entity place = level.create("deadly");
        place.transform.position.set(2.5f, 0, 6);
        Hazard hazard = place.add(new Hazard());
        hazard.width = hazard.depth = 3;
        hazard.height = 3;
        hazard.damage = 1000;
        return hazard;
    }

    private void start(Scene level, Progress progress) {
        events.clear();
        saved = null;
        game = new CrystalDepthsGame(level, progress, p -> saved = p);
        game.join(1, "Ana");
    }

    private void rest(float seconds) {
        for (int i = 0; i < seconds / STEP; i++) press(0, 0, 0, 0);
    }

    @Test
    void aSignalWinsWithoutAnAltar() {
        Scene level = Level.blank(1);
        removeAltar(level);
        assertThrows(IllegalArgumentException.class, () -> start(level, new Progress()), "nothing could win");
        Goal goal = goal(level);
        assertThrows(IllegalArgumentException.class, () -> start(level, new Progress()), "a goal without signals changes nothing");
        goal.win = "other, Arrived";
        goal.lose = "late";
        Entity zone = level.create("zone");
        zone.transform.position.set(7, 0, 6);
        Trigger trigger = zone.add(new Trigger());
        trigger.signal = "arrived";
        trigger.width = trigger.depth = 2;
        timer(level, "late", 5).times = 1;
        start(level, new Progress());
        rest(1);
        assertEquals(0, stat("won"));
        assertEquals(0, count("altar") + count("crystal"));
        for (int i = 0; i < 40 && !game.over(); i++) press(1, 0, 0, 0);
        assertEquals(1, stat("won"));
        assertTrue(game.won() && saved.won && saved.best > 0);
        assertNull(saved.entered);
        assertEquals(1, happened("victory"));
        long blows = happened("swing");
        float time = stat("time");
        for (int i = 0; i < 200; i++) press(1, 0, 0, CrystalDepthsGame.ATTACK | CrystalDepthsGame.DODGE);
        assertEquals(blows, happened("swing"), "nobody fights after the end");
        assertEquals(1, stat("won"), "the time limit came late");
        assertEquals(0, stat("lost"));
        assertEquals(time, stat("time"));
        assertTrue(saved.won);
    }

    @Test
    void theAltarStillWinsBesideAGoal() {
        Scene level = Level.blank(1);
        goal(level).win = "never";
        start(level, new Progress());
        rest(1);
        assertEquals(1, count("crystal"));
        EntityState crystal = game.entities().stream().filter(e -> e.type().equals("crystal")).findFirst().orElseThrow();
        walk(crystal.x() - 1, crystal.z());
        rest(1);
        assertEquals(1, stat("won"));
        assertEquals(1, happened("victory"));
    }

    @Test
    void aGolemNeedsNoAltar() {
        Scene level = Level.blank(1);
        removeAltar(level);
        goal(level).win = "room 0 cleared";
        Entity golem = level.create("golem");
        golem.transform.position.set(5, 0, 6);
        golem.add(new Spawner("golem"));
        Progress strong = new Progress();
        strong.might = strong.vigor = 5;
        strong.sword = true;
        start(level, strong);
        for (int i = 0; i < 1800 && !game.over(); i++) {
            EntityState boss = game.entities().stream().filter(e -> e.type().equals("golem")).findFirst().orElseThrow();
            float dx = boss.x() - me().x(), dz = boss.z() - me().z(), far = (float) Math.hypot(dx, dz);
            boolean go = far > 2;
            press(go ? dx / far : 0, go ? dz / far : 0, (float) Math.atan2(dx, dz), CrystalDepthsGame.ATTACK);
        }
        assertTrue(happened("summon") > 0, "the golem got angry");
        assertEquals(0, count("crystal"));
        assertEquals(1, stat("won"));
    }

    @Test
    void aTimeLimitLoses() {
        Scene level = Level.blank(2);
        goal(level).lose = "late";
        timer(level, "late", 1);
        deadly(level).damage = 1;
        Progress brought = new Progress();
        brought.coins = 40;
        brought.depth = 2;
        brought.best = 90;
        start(level, brought);
        rest(3);
        assertEquals(1, stat("lost"));
        assertEquals(0, stat("won"));
        assertFalse(game.won());
        assertEquals(1, happened("defeat"));
        assertTrue(stat("time") < 1.2f, "the clock stops");
        float health = stat("health");
        rest(3);
        assertEquals(health, stat("health"), "nothing hurts any more");
        assertFalse(saved.won);
        assertEquals(0, saved.room);
        assertEquals(0, saved.falls);
        assertEquals(0, saved.seconds);
        assertEquals(40, saved.coins);
        assertEquals(2, saved.depth);
        assertEquals(90, saved.best);
    }

    @Test
    void livesRunOutAndLeavingDoesNotGiveThemBack() {
        Scene level = Level.blank(1);
        goal(level).lives = 2;
        deadly(level);
        Progress brought = new Progress();
        brought.coins = 100;
        brought.might = 1;
        start(level, brought);
        rest(0.5f);
        assertEquals(1, stat("falls"));
        assertEquals(1, saved.falls, "saved with the fall");
        assertEquals(100, saved.coins, "the rest is what the last save had");
        assertEquals(0, stat("lost"));
        start(level, saved);
        assertEquals(1, stat("falls"), "leaving gives nothing back");
        rest(0.5f);
        assertEquals(2, stat("falls"));
        assertEquals(0, stat("lost"), "the team can take two");
        Progress left = saved;
        start(level, left);
        rest(0.5f);
        assertEquals(1, stat("lost"));
        rest(5);
        assertEquals(0, stat("health"), "nobody comes back after the end");
        assertEquals(3, stat("falls"));
        // Another try begins with everything that was brought.
        assertEquals(1, saved.might);
        start(level, saved);
        assertEquals(0, stat("lost"));
        assertEquals(0, stat("falls"));
        assertEquals(100, stat("coins"));
    }

    @Test
    void whatIsWonInALostTryIsNotKept() {
        Scene level = Level.blank(3);
        goal(level).lose = "late";
        timer(level, "late", 12);
        Progress brought = new Progress();
        brought.coins = 7;
        start(level, brought);
        walk(6, 6);
        for (int i = 0; i < 30; i++) press(0, 0, 0, 0);
        assertEquals(1, saved.room, "the first room is empty, so its door opened");
        assertEquals(7, saved.entered.coins);
        // Coming back half way still remembers how the level began.
        Progress half = saved.copy();
        half.coins = 500;
        half.sword = true;
        start(level, half);
        assertEquals(500, stat("coins"));
        rest(13);
        assertEquals(1, stat("lost"));
        assertEquals(7, saved.coins);
        assertFalse(saved.sword);
        assertEquals(0, saved.room);
    }

    @Test
    void levelsWithoutAGoalSaveAsBefore() {
        Scene level = Level.blank(1);
        deadly(level);
        start(level, new Progress());
        rest(0.5f);
        assertEquals(1, stat("falls"));
        assertNull(saved, "a fall alone is not saved");
        rest(8);
        assertEquals(0, stat("lost"));
        Progress strange = new Progress();
        strange.entered = new Progress();
        start(Level.blank(2), strange);
        walk(6, 6);
        rest(1);
        assertNotNull(saved);
        assertNull(saved.entered);
    }

    @Test
    void theGoalSaysWhatPlayersStartWith() {
        Scene level = Level.blank(1);
        assertEquals(2, Goal.start(level).potions);
        Goal goal = goal(level);
        goal.coins = 30;
        goal.potions = 5;
        goal.sword = true;
        start(level, Goal.start(level));
        assertEquals(30, stat("coins"));
        assertEquals(5, stat("potions"));
        assertEquals(Goods.of("diamond_sword").number, stat("bag0"));
        assertEquals(0, stat("sword"), "the chest still has its own");
        goal.coins = Integer.MAX_VALUE;
        goal.potions = -4;
        goal.lives = -7;
        assertEquals(1_000_000, Goal.start(level).coins);
        assertEquals(0, Goal.start(level).potions);
        assertEquals(0, goal.lives());
        goal.lives = Integer.MAX_VALUE;
        assertEquals(999, goal.lives());
    }

    @Test
    void twoGoalsAreRefused() {
        Scene level = Level.blank(1);
        goal(level);
        start(level, new Progress());
        goal(level);
        assertThrows(IllegalArgumentException.class, () -> start(level, new Progress()));
    }
}
