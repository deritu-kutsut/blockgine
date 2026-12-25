package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.logic.Counter;
import dev.deritu.blockgine.logic.Mover;
import dev.deritu.blockgine.logic.Timer;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.net.InputCommand;
import dev.deritu.blockgine.net.Message;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The enemies and items made in the editor, on the server alone. */
class FoesTest {
    private static final float STEP = 1 / 30f;
    private Progress saved;
    private CrystalDepthsGame game;
    private final List<GameEvent> events = new ArrayList<>();
    private int sequence;

    private void start(Scene level, Progress progress, int players) {
        events.clear();
        saved = null;
        // Through the file, as in a real match.
        game = new CrystalDepthsGame(Level.serializer().read(Level.serializer().write(level)), progress, p -> saved = p);
        for (int i = 1; i <= players; i++) game.join(i, "Ana");
    }

    private void start(Scene level) {
        start(level, new Progress(), 1);
    }

    private static Progress at(int room) {
        Progress progress = new Progress();
        progress.room = room;
        return progress;
    }

    /** Breaks weak enemies with one blow and hardly dies. */
    private static Progress strong() {
        Progress progress = new Progress();
        progress.might = progress.vigor = 5;
        progress.sword = true;
        return progress;
    }

    private static Entity put(Scene level, String name, float x, float z) {
        Entity entity = level.create(name);
        entity.transform.position.set(x, 0, z);
        return entity;
    }

    private static Foe foe(Scene level, float x, float z) {
        return put(level, "foe", x, z).add(new Foe());
    }

    private static Pickup item(Scene level, float x, float z) {
        return put(level, "item", x, z).add(new Pickup());
    }

    private static Goal goal(Scene level, String win) {
        Goal goal = level.create("goal").add(new Goal());
        goal.win = win;
        return goal;
    }

    private static void timer(Scene level, String signal, float seconds) {
        Timer timer = level.create("timer").add(new Timer());
        timer.signal = signal;
        timer.every = seconds;
        timer.times = 1;
    }

    private EntityState state(int id) {
        return game.entities().stream().filter(e -> e.id() == id).findFirst().orElseThrow();
    }

    /** What the clients see of something made in the editor, or null. */
    private EntityState seen(dev.deritu.blockgine.scene.Component made) {
        String type = (made instanceof Foe ? Foe.TYPE : Pickup.TYPE) + made.entity().id();
        return game.entities().stream().filter(e -> e.type().equals(type)).findFirst().orElse(null);
    }

    private long count(String type) {
        return game.entities().stream().filter(e -> e.type().equals(type)).count();
    }

    private long happened(String name) {
        return events.stream().filter(e -> e.name().equals(name)).count();
    }

    private float stat(String name) {
        return game.stats(1).get(name);
    }

    private void press(float x, float z, float aim, int buttons) {
        game.input(1, new InputCommand(++sequence, x, z, aim, buttons), STEP);
        game.tick(STEP);
        events.addAll(game.drainEvents());
    }

    private void rest(float seconds) {
        for (int i = 0; i < seconds / STEP; i++) press(0, 0, 0, 0);
    }

    private void walk(float x, float z) {
        for (int i = 0; i < 400; i++) {
            float dx = x - state(1).x(), dz = z - state(1).z(), far = (float) Math.hypot(dx, dz);
            if (far < 0.12f) return;
            float speed = Math.min(1, far / (PlayerMotion.SPEED * STEP));
            press(dx / far * speed, dz / far * speed, 0, 0);
        }
        fail("could not reach " + x + " " + z + " from " + state(1));
    }

    /** Chases it and hits until it falls. */
    private void defeat(Foe foe) {
        for (int i = 0; i < 1800; i++) {
            EntityState enemy = seen(foe);
            if (enemy == null || enemy.health() <= 0) return;
            float dx = enemy.x() - state(1).x(), dz = enemy.z() - state(1).z(), far = (float) Math.hypot(dx, dz);
            boolean go = far > 1.5f;
            press(go ? dx / far : 0, go ? dz / far : 0, (float) Math.atan2(dx, dz), CrystalDepthsGame.ATTACK);
        }
        fail("it did not fall: " + seen(foe));
    }

    // ---- Enemies ----

    @Test
    void aFoeFightsFallsAndSendsItsSignalOnce() {
        Scene level = Level.blank(2);
        Foe foe = foe(level, 8, 6);
        foe.entity().transform.yaw(1);
        foe.signal = "beaten";
        foe.coins = 17;
        Counter twice = level.create("counter").add(new Counter());
        twice.on = "beaten";
        twice.count = 2;
        twice.signal = "twice";
        goal(level, "twice");
        start(level);
        assertEquals("sleep", seen(foe).animation());
        assertEquals(1, seen(foe).yaw(), 1e-4f);
        Set<String> moves = new java.util.HashSet<>();
        for (int i = 0; i < 200; i++) {
            press(0, 0, 0, 0);
            moves.add(seen(foe).animation());
        }
        assertEquals(Set.of("spawn", "idle", "run", "attack"), moves);
        assertTrue(happened("hurt") > 0);
        assertEquals(8, events.stream().filter(e -> e.name().equals("hurt")).findFirst().orElseThrow().amount());
        assertEquals(1, stat("enemies"));
        assertEquals(-1, stat("boss"));
        defeat(foe);
        assertEquals("death", seen(foe).animation());
        assertEquals(1, happened("death"));
        rest(5);
        assertNull(seen(foe), "its body goes away");
        assertEquals(0, stat("enemies"));
        assertEquals(1, saved.room, "the room was cleared");
        assertEquals(17, stat("coins") + 17 * count("coin"));
        assertEquals(0, count("potion"), "it only leaves its coins");
        assertEquals(0, stat("won"), "the signal went out once");
    }

    @Test
    void aFoeThatShootsHitsFromAfar() {
        Scene level = Level.blank(1);
        Foe foe = foe(level, 14, 6);
        foe.shoots = true;
        foe.range = 13;
        foe.speed = 0;
        foe.damage = 5;
        start(level);
        rest(4);
        assertTrue(happened("shoot") > 0 && happened("hurt") > 0);
        assertEquals(5, events.stream().filter(e -> e.name().equals("hurt")).findFirst().orElseThrow().amount());
        assertEquals(14, seen(foe).x(), 1e-3f, "without speed it stays");
    }

    @Test
    void twoThatFallTogetherCountAsTwo() {
        Scene level = Level.blank(1);
        for (float z : new float[] {5.2f, 6.8f}) {
            Foe foe = foe(level, 4.2f, z);
            foe.health = 1;
            foe.signal = "down";
        }
        Counter both = level.create("counter").add(new Counter());
        both.on = "down";
        both.count = 2;
        both.signal = "both";
        goal(level, "both");
        start(level);
        for (int i = 0; i < 12; i++) press(0, 0, 0, i == 0 ? CrystalDepthsGame.SPIN : 0);
        assertEquals(2, happened("death"));
        assertEquals(1, stat("won"));
    }

    @Test
    void aFoeWaitsForItsSignal() {
        Scene level = Level.blank(1);
        Foe foe = foe(level, 10, 6);
        foe.on = "now";
        timer(level, "now", 1);
        start(level);
        rest(0.5f);
        assertNull(seen(foe));
        rest(1);
        assertNotNull(seen(foe));
        assertEquals(1, happened("summon"));
        assertEquals("spawn", seen(foe).animation());
    }

    @Test
    void theAbyssAlsoDefeats() {
        Scene level = Level.blank(1);
        Foe foe = foe(level, -20, 6);
        foe.health = 1e6f;
        foe.signal = "gone";
        goal(level, "gone");
        Progress deep = new Progress();
        deep.depth = Progress.MAX_DEPTH;
        start(level, deep, 4);
        rest(3);
        assertEquals(1, happened("death"));
        assertEquals(1, stat("won"));
    }

    @Test
    void aBossShowsItsHealthAndHoldsTheCrystal() {
        Scene level = Level.blank(1);
        Foe near = foe(level, 7, 6), far = foe(level, 24, 6), waiting = foe(level, 10, 6);
        near.boss = far.boss = waiting.boss = true;
        near.health = 1;
        far.health = 1000;
        far.speed = near.speed = 0;
        waiting.health = 1;
        waiting.on = "near down";
        near.signal = "near down";
        start(level, strong(), 1);
        rest(0.2f);
        assertEquals(1, stat("boss"));
        assertEquals(near.entity().id(), stat("bossId"), "the closest one gives its name");
        defeat(near);
        assertEquals(1, happened("death"), "the others go on");
        assertEquals(1, seen(far).health());
        rest(0.2f);
        assertNotNull(seen(waiting));
        defeat(waiting);
        rest(1);
        assertEquals(0, count("crystal"));
        for (int i = 0; i < 90; i++) press(1, 0, (float) Math.PI / 2, CrystalDepthsGame.ATTACK);
        defeat(far);
        assertEquals(-1, stat("boss"));
        rest(0.2f);
        assertEquals(1, count("crystal"));

        Scene held = Level.blank(1);
        Foe never = foe(held, 10, 6);
        never.boss = true;
        never.on = "never";
        start(held);
        rest(1);
        assertEquals(0, count("crystal"), "it still has to come");
        never.boss = false;
        start(held);
        rest(1);
        assertEquals(1, count("crystal"), "others hold nothing");
    }

    @Test
    void whenAGolemFallsEverythingFalls() {
        Scene level = Level.blank(1);
        put(level, "golem", 6, 6).add(new Spawner("golem"));
        Foe foe = foe(level, 28, 18);
        foe.health = 10_000;
        foe.speed = 0;
        Progress progress = strong();
        progress.depth = 3;
        start(level, progress, 1);
        for (int i = 0; i < 3600 && count("crystal") == 0; i++) {
            EntityState golem = game.entities().stream().filter(e -> e.type().equals("golem")).findFirst().orElseThrow();
            float dx = golem.x() - state(1).x(), dz = golem.z() - state(1).z(), far = (float) Math.hypot(dx, dz);
            press(far > 2 ? dx / far : 0, far > 2 ? dz / far : 0, (float) Math.atan2(dx, dz), CrystalDepthsGame.ATTACK);
        }
        assertEquals(1, count("crystal"));
        assertEquals(0, seen(foe).health());
    }

    @Test
    void moreWithMorePlayersAndDeeper() {
        Scene level = Level.blank(1);
        Foe foe = foe(level, 4.2f, 6);
        foe.speed = 0;
        foe.health = 100;
        float[] left = new float[2];
        for (int i = 0; i < 2; i++) {
            start(level, new Progress(), i == 0 ? 1 : 3);
            for (int t = 0; t < 8; t++) press(0, 0, (float) Math.PI / 2, CrystalDepthsGame.ATTACK);
            left[i] = seen(foe).health();
        }
        assertEquals(0.8f, left[0], 1e-4f);
        assertEquals(1 - 20 / 220f, left[1], 1e-4f);
        Progress deep = new Progress();
        deep.depth = 2;
        start(level, deep, 1);
        for (int t = 0; t < 8; t++) press(0, 0, (float) Math.PI / 2, CrystalDepthsGame.ATTACK);
        assertEquals(1 - 20 / 170f, seen(foe).health(), 1e-4f);
    }

    // ---- Items ----

    @Test
    void anItemGivesWhatItHasAndSendsItsSignal() {
        Scene level = Level.blank(1);
        Pickup item = item(level, 6, 6);
        item.entity().transform.position.y = 1;
        item.coins = 12;
        item.potions = 3;
        item.signal = "key";
        goal(level, "key");
        start(level);
        rest(1);
        assertEquals(1, seen(item).y(), "it does not fall");
        assertEquals("idle", seen(item).animation());
        assertEquals(0, stat("coins"));
        walk(5.5f, 6);
        rest(0.1f);
        assertNull(seen(item));
        assertEquals(12, stat("coins"));
        assertEquals(5, stat("potions"));
        assertEquals(1, happened("coin"));
        assertEquals(1, happened("potion"));
        assertEquals(0, happened("taken"));
        assertEquals(1, stat("won"));
    }

    @Test
    void anItemOnAShelfIsNotTakenFromBelow() {
        Scene level = Level.blank(1);
        Pickup item = item(level, 2.5f, 6);
        item.entity().transform.position.y = 4;
        item.coins = 1;
        start(level);
        rest(1);
        assertNotNull(seen(item));
    }

    @Test
    void anItemIsNotWasted() {
        Scene level = Level.blank(1);
        Pickup potion = item(level, 2.5f, 6), health = item(level, 2.5f, 6), key = item(level, 2.5f, 6), nothing = item(level, 2.5f, 6);
        potion.potions = 1;
        health.health = 30;
        key.health = 30;
        key.signal = "key";
        Progress full = new Progress();
        full.potions = CrystalDepthsGame.MAX_POTIONS;
        start(level, full, 1);
        rest(0.5f);
        assertNotNull(seen(potion));
        assertNotNull(seen(health));
        assertNull(seen(key), "its signal is of use");
        assertNull(seen(nothing), "it is only there to be collected");
        assertEquals(2, happened("taken"));
        assertEquals(CrystalDepthsGame.MAX_POTIONS, stat("potions"));
        // Something hurts, and then the health is of use.
        foe(level, 4, 6);
        start(level, full, 1);
        for (int i = 0; i < 200 && happened("hurt") == 0; i++) press(0, 0, 0, 0);
        rest(0.1f);
        assertNull(seen(health));
        assertEquals(100, stat("health"));
        assertEquals(8, events.stream().filter(e -> e.name().equals("taken")).reduce((a, b) -> b).orElseThrow().amount());
    }

    @Test
    void anItemComesBackOrWaits() {
        Scene level = Level.blank(1);
        Pickup again = item(level, 2.5f, 6), late = item(level, 2.5f, 6), once = item(level, 2.5f, 6);
        again.coins = 1;
        again.again = 1;
        late.coins = 100;
        late.on = "now";
        once.coins = 1000;
        timer(level, "now", 2);
        start(level);
        rest(0.5f);
        assertEquals(1001, stat("coins"));
        assertNull(seen(again));
        rest(1);
        assertEquals(1002, stat("coins"));
        rest(1);
        assertEquals(1103, stat("coins"));
        walk(12, 6);
        rest(1.2f);
        assertNotNull(seen(again));
        assertNull(seen(once));
    }

    // ---- Saved games ----

    @Test
    void roomsLeftBehindStayEmptyButKeysAreKept() {
        Scene level = Level.blank(3);
        Foe guard = foe(level, 8, 6), hidden = foe(level, 9, 6), ahead = foe(level, 30, 6);
        guard.signal = "guard";
        hidden.on = "guard";
        hidden.boss = true;
        hidden.signal = "hidden";
        ahead.health = 77;
        Pickup coins = item(level, 14, 6), key = item(level, 15, 6), later = item(level, 32, 6);
        coins.coins = key.coins = later.coins = 50;
        key.potions = 1;
        key.on = "hidden";
        key.signal = "key";
        goal(level, "key");
        start(level, at(1), 1);
        rest(0.5f);
        assertNull(seen(guard));
        assertNull(seen(hidden));
        assertNotNull(seen(ahead));
        assertNull(seen(coins));
        assertNotNull(seen(later));
        assertNotNull(seen(key), "the signals of those already defeated go out again");
        walk(15, 6);
        rest(0.2f);
        assertNull(seen(key));
        assertEquals(0, stat("coins"));
        assertEquals(2, stat("potions"));
        assertEquals(1, happened("taken"));
        assertEquals(1, stat("won"));
    }

    // ---- Hostile files ----

    @Test
    void strangeValuesAreBrought() {
        for (float bad : new float[] {Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, -5, Float.MAX_VALUE, Float.MIN_VALUE}) {
            Scene level = Level.blank(1);
            Foe foe = foe(level, 5, 6);
            foe.health = foe.damage = foe.speed = foe.range = foe.windup = foe.cooldown = foe.width = foe.height = bad;
            foe.shoots = foe.boss = true;
            foe.coins = bad > 0 ? Integer.MAX_VALUE : Integer.MIN_VALUE;
            foe.on = foe.signal = foe.idle = foe.run = foe.attack = foe.death = null;
            Pickup item = item(level, 2.5f, 6);
            item.health = item.radius = item.again = bad;
            item.coins = item.potions = foe.coins;
            item.on = item.signal = null;
            Foe safe = foe.checked();
            assertTrue(safe.health >= 1 && safe.health <= 10_000 && safe.damage >= 0 && safe.damage <= 1000 && safe.speed >= 0 && safe.speed <= 15);
            assertTrue(safe.range >= 0.5f && safe.range <= 20 && safe.windup >= 0 && safe.windup <= 10 && safe.cooldown >= 0 && safe.cooldown <= 60);
            assertTrue(safe.width >= 0.2f && safe.width <= 6 && safe.height >= 0.2f && safe.height <= 10 && safe.coins >= 0 && safe.coins <= 10_000);
            // Not through the file, which refuses these numbers by itself.
            events.clear();
            game = new CrystalDepthsGame(level, new Progress(), p -> saved = p);
            game.join(1, "Ana");
            for (int i = 0; i < 300; i++) press(i % 2, 0, 0, CrystalDepthsGame.ATTACK);
            for (EntityState e : game.entities()) assertTrue(Float.isFinite(e.x() + e.y() + e.z() + e.yaw() + e.health()), e.toString());
            game.stats(1).forEach((name, value) -> assertTrue(Float.isFinite(value), name));
            assertTrue(stat("coins") >= 0 && stat("coins") <= Progress.MAX_COINS);
            assertTrue(stat("potions") <= CrystalDepthsGame.MAX_POTIONS);
        }
    }

    @Test
    void hugeTextsDoNotStopTheMatch() {
        Scene level = Level.blank(1);
        StringBuilder names = new StringBuilder();
        for (int i = 0; i < 100_000; i++) names.append("signal ").append(i).append(',');
        for (int i = 0; i < 20; i++) {
            Foe foe = foe(level, 4, 6);
            foe.health = 1;
            foe.signal = foe.on = names.toString();
            Pickup item = item(level, 2.5f, 6);
            item.signal = item.on = names.toString();
        }
        timer(level, "signal 0", 0.1f);
        assertTimeoutPreemptively(java.time.Duration.ofSeconds(30), () -> {
            game = new CrystalDepthsGame(level, new Progress(), p -> {});
            game.join(1, "Ana");
            for (int i = 0; i < 150; i++) press(0, 0, 0, CrystalDepthsGame.SPIN * (i % 2));
        });
        assertEquals(20, happened("death"));
        assertEquals(20, happened("taken"));
    }

    @Test
    void whatCannotBeIsRefused() {
        for (boolean enemy : new boolean[] {true, false}) {
            Scene level = Level.blank(1);
            Entity cart = put(level, "cart", 5, 6), thing = put(level, "thing", 0, 0);
            thing.add(enemy ? new Foe() : new Pickup());
            Mover mover = cart.add(new Mover()), own = new Mover();
            start(level);
            thing.parent(cart);
            assertTrue(refusal(level).endsWith("cannot have a mover"));
            cart.remove(mover);
            start(level);
            thing.add(own);
            assertTrue(refusal(level).endsWith("cannot have a mover"));
            thing.remove(own);
            Spawner spawner = thing.add(new Spawner("minion"));
            assertTrue(refusal(level).startsWith("thing can only be one thing"));
            thing.remove(spawner);
            thing.add(enemy ? new Pickup() : new Foe());
            assertTrue(refusal(level).startsWith("thing can only be one thing"));
            Scene lost = Level.blank(1);
            put(lost, "lost", Float.NaN, 0).add(enemy ? new Foe() : new Pickup());
            assertEquals("lost has no valid position", refusal(lost));
            Scene many = Level.blank(1);
            for (int i = 0; i < 200; i++) put(many, "one", 20, 6).add(enemy ? new Foe() : new Pickup());
            start(many);
            put(many, "one", 20, 6).add(enemy ? new Foe() : new Pickup());
            assertEquals("More than 200 " + (enemy ? "enemies" : "items"), refusal(many));
        }
    }

    private static String refusal(Scene level) {
        return assertThrows(IllegalArgumentException.class, () -> new CrystalDepthsGame(level, new Progress(), p -> {})).getMessage();
    }

    // ---- Network ----

    @Test
    void theClientsSeeTheSame() {
        Scene level = Level.blank(1);
        Foe foe = foe(level, 5, 6);
        foe.shoots = true;
        foe.health = 60;
        foe.coins = 3;
        Pickup item = item(level, 2.5f, 6);
        item.coins = 1;
        item.again = 1;
        start(level);
        Message.Snapshot sent = null, known = null;
        boolean gone = false, back = false;
        for (int i = 1; i <= 400; i++) {
            press(0, 0, (float) Math.PI / 2, CrystalDepthsGame.ATTACK);
            Message.Snapshot now = new Message.Snapshot(i, i, List.copyOf(game.entities()), Map.copyOf(game.stats(1)));
            assertEquals(now.entities().size(), now.entities().stream().mapToInt(EntityState::id).distinct().count(), "two things with one id");
            Message arrived = Message.decode((sent == null ? now : Message.since(sent, now)).encode());
            known = arrived instanceof Message.Delta delta ? Message.apply(known, delta) : (Message.Snapshot) arrived;
            sent = now;
            assertEquals(Set.copyOf(now.entities()), Set.copyOf(known.entities()));
            boolean there = known.entities().stream().anyMatch(e -> e.type().equals("item:" + item.entity().id()));
            gone |= !there;
            back |= gone && there;
            if (i == 1) assertTrue(known.entities().stream().anyMatch(e -> e.type().equals("enemy:" + foe.entity().id())));
            if (i == 200) walk(9, 12);
        }
        assertTrue(gone && back);
    }
}
