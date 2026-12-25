package dev.deritu.blockgine;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import dev.deritu.blockgine.logic.*;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.physics.Body;
import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.physics.PhysicsWorld;
import dev.deritu.blockgine.scene.BoxCollider;
import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.scene.SceneSerializer;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

class LogicTest {
    private static final float TICK = 1 / 30f;

    private final Scene scene = new Scene();
    private final PhysicsWorld world = new PhysicsWorld();
    private final Body player = new Body(0.8f, 1.8f);
    private final List<String> log = new ArrayList<>();
    private LevelLogic logic;
    private float hurt;
    /** Ticks that the player needs to hear of something. */
    private int far;

    private void start() {
        world.addStatic(new Box(-50, -1, -50, 50, 0, 50));
        player.manual = true;
        logic = new LevelLogic(scene, world, new LevelLogic.Host() {
            public void hurt(Body body, float damage) {
                hurt += damage;
            }

            public int delay(Body body) {
                return far;
            }

            public void message(Entity entity) {
                log.add("message:" + entity.name);
            }

            public void signal(String name) {
                log.add(name);
            }

            public void happened(String name, Entity entity) {}
        });
    }

    private void run(float seconds) {
        for (int i = 0; i < Math.round(seconds / TICK); i++) {
            logic.tick(TICK, List.of(player));
            world.move(player, TICK);
        }
    }

    private Entity at(String name, float x, float y, float z) {
        Entity entity = scene.create(name);
        entity.transform.position.set(x, y, z);
        return entity;
    }

    private Trigger trigger(String name, float x, String signal) {
        Trigger trigger = at(name, x, 0, 0).add(new Trigger());
        trigger.signal = signal;
        return trigger;
    }

    private Mover mover(Entity entity, String on, float x, float y, float seconds) {
        Mover mover = entity.add(new Mover());
        mover.on = on;
        mover.moveX = x;
        mover.moveY = y;
        mover.seconds = seconds;
        return mover;
    }

    @Test
    void aTriggerFiresOnceUnlessItRepeats() {
        trigger("once", 5, "A").leave = "out";
        trigger("again", 5, "b").repeat = true;
        start();
        for (int i = 0; i < 3; i++) {
            player.position.set(5, 0, 0);
            run(0.2f);
            player.position.set(0, 0, 0);
            run(0.2f);
        }
        assertEquals(List.of("start", "a", "b", "out", "b", "b"), log);
    }

    @Test
    void theKeyWorksOnlyInsideAndDelaysAreKept() {
        Trigger trigger = trigger("lever", 5, "go");
        trigger.use = true;
        trigger.delay = 1;
        start();
        logic.use(player);
        assertFalse(logic.usable(player));
        player.position.set(5, 0, 0);
        run(0.2f);
        assertTrue(logic.usable(player));
        logic.use(player);
        assertFalse(logic.usable(player), "used up");
        run(0.8f);
        assertFalse(log.contains("go"));
        run(0.4f);
        assertTrue(log.contains("go"));
    }

    /** Somebody with a slow line hears of it before it begins, and all that comes from it goes on as always, only later. */
    @Test
    void aPlatformWaitsForWhoIsFarAwayAndNextToIt() {
        Entity entity = at("lift", 2, 0, 0);
        entity.add(new BoxCollider(1, 0.5f, 1));
        Mover mover = mover(entity, "go", 0, 3, 0.05f);
        mover.off = "back";
        mover.then = "there";
        far = 10;
        start();
        run(0.1f);
        logic.send("go", 0);
        run(2 * TICK);
        logic.send("back", 0);
        EntityState said = logic.states().getFirst();
        assertEquals(9, said.verticalSpeed(), "it says when");
        assertEquals(0, said.y());
        run(8 * TICK);
        assertEquals(0, logic.states().getFirst().y());
        run(TICK);
        assertTrue(logic.states().getFirst().y() > 0);
        run(1);
        assertEquals(0, logic.states().getFirst().y());
        assertTrue(log.contains("there"), "it arrived in the two ticks that it had");
        player.position.set(30, 0, 0);
        logic.send("go", 0);
        run(TICK);
        assertTrue(logic.states().getFirst().y() > 0, "nobody is next to it");
        assertTrue(logic.save().movers().getFirst().active());
    }

    /** The one that waited must not come after another that did not have to. */
    @Test
    void theLastSignalCountsWhenWhoWasFarAwayIsGone() {
        Entity entity = at("lift", 2, 0, 0);
        entity.add(new BoxCollider(1, 0.5f, 1));
        mover(entity, "go", 0, 3, 0.05f).off = "back";
        far = 10;
        start();
        run(0.1f);
        logic.send("go", 0);
        run(TICK);
        far = 0;
        run(9 * TICK);
        logic.send("back", 0);
        run(1);
        assertFalse(logic.save().movers().getFirst().active());
        assertEquals(0, logic.states().getFirst().y());
    }

    @Test
    void aRelayWaitsForEverySignal() {
        Relay relay = at("relay", 0, 0, 0).add(new Relay());
        relay.on = "a, B";
        relay.signal = "both";
        Message message = at("text", 0, 0, 0).add(new Message());
        message.on = "both";
        start();
        logic.send("a", 0);
        logic.send("a", 0.1f);
        run(0.5f);
        assertFalse(log.contains("both"));
        logic.send("b", 0);
        run(0.2f);
        assertTrue(log.containsAll(List.of("both", "message:text")));
    }

    @Test
    void aCircleOfSignalsDoesNotHang() {
        for (String[] pair : new String[][] {{"a", "b, b, a"}, {"b", "a, a, b"}}) {
            Relay relay = at(pair[0], 0, 0, 0).add(new Relay());
            relay.on = pair[0];
            relay.signal = pair[1];
        }
        start();
        logic.send("a", 0);
        assertTimeout(java.time.Duration.ofSeconds(5), () -> run(20));
    }

    @Test
    void aPlatformCarriesWhoeverStandsOnIt() {
        Entity platform = at("platform", 0, 0, 0);
        platform.add(new BoxCollider(3, 0.5f, 3));
        Mover mover = mover(platform, "go", 10, 5, 2);
        mover.then = "arrived";
        start();
        player.position.set(1, 0.5f, 0);
        run(0.2f);
        logic.send("go", 0);
        run(1);
        assertTrue(player.position.x > 3 && player.position.y > 1.5f, "half way " + player.position);
        run(1.5f);
        assertEquals(11, player.position.x, 0.02f);
        assertEquals(5.5f, player.position.y, 0.02f);
        assertTrue(player.onGround && log.contains("arrived"));
    }

    @Test
    void aLiftComesDownWithItsPassenger() {
        Entity lift = at("lift", 0, 0, 0);
        lift.add(new BoxCollider(3, 0.5f, 3));
        mover(lift, "", 0, 4, 1).off = "down";
        start();
        player.position.set(0, 0.5f, 0);
        run(1.5f);
        assertEquals(4.5f, player.position.y, 0.02f);
        logic.send("down", 0);
        run(1.5f);
        assertEquals(0.5f, player.position.y, 0.02f);
    }

    @Test
    void aTurntableCarriesAndABarSweeps() {
        Entity table = at("table", 0, 0, 0);
        table.add(new BoxCollider(6, 0.5f, 6)).followTurn = true;
        Mover turn = mover(table, "", 0, 0, 2);
        turn.turn = 120;
        start();
        player.position.set(2, 0.5f, 0);
        run(3);
        Vector3f end = new Vector3f(2, 0.5f, 0).rotateY((float) Math.toRadians(120));
        assertEquals(0, player.position.distance(end), 0.05f, "it goes round with the table " + player.position);

        Entity bar = at("bar", 20, 0, 0);
        bar.add(new BoxCollider(8, 2, 0.5f)).followTurn = true;
        mover(bar, "", 0, 0, 1).turn = -80;
        start();
        player.position.set(23, 0, 1);
        run(3);
        assertTrue(player.position.distance(23, 0, 1) > 1, "the bar takes it along " + player.position);
        Box last = Box.centered(20, 0, 0, 8, 2, 0.5f).turn((float) Math.toRadians(-80), 20, 0);
        assertFalse(last.overlaps(player.box()));
        assertEquals(Math.toRadians(-80), logic.states().getLast().yaw(), 1e-3, "and it reaches the end");
    }

    @Test
    void aMoverCanHangFromAnother() {
        // Seat before table: the order of the file does not matter.
        Entity seat = at("seat", 0, 0, 0), table = at("table", 10, 0, 0);
        seat.parent(table);
        seat.transform.position.set(4, 0, 0);
        seat.add(new BoxCollider(2, 0.5f, 2)).followTurn = true;
        mover(seat, "", 0, 2, 2);
        mover(table, "", 0, 0, 3).turn = 90;
        start();
        player.position.set(14, 0.5f, 0.5f);
        run(4);
        // A quarter turn takes +X to -Z.
        assertEquals(0, new Vector3f(10, 2, -4).distance(logic.states().getFirst().x(), logic.states().getFirst().y(), logic.states().getFirst().z()), 0.01f, "" + logic.states());
        assertEquals(Math.PI / 2, logic.states().getFirst().yaw(), 1e-3);
        assertEquals(0, player.position.distance(10.5f, 2.5f, -4), 0.06f, "the passenger " + player.position);

        Entity lift = at("lift", 30, 0, 0), wall = at("wall", 0, 0, 0);
        wall.parent(lift);
        wall.add(new BoxCollider(1, 3, 3));
        mover(lift, "", 0, 0, 1).moveX = 3;
        mover(wall, "", 0, 0, 1).moveX = 3;
        world.addStatic(new Box(38, 0, -5, 39, 3, 5));
        start();
        player.position.set(33, 0, 0);
        run(4);
        assertFalse(player.box().overlaps(Box.centered(logic.states().getLast().x(), 0, 0, 1, 3, 3)), "it is never inside " + player.position + logic.states());
        assertEquals(36, logic.states().getLast().x(), 0.01f, "both movements add up");
    }

    @Test
    void aWallPushesButNeverSquashes() {
        Entity wall = at("wall", -3, 0, 0);
        wall.add(new BoxCollider(1, 3, 3));
        mover(wall, "", 20, 0, 4);
        world.addStatic(new Box(5, 0, -5, 6, 3, 5));
        start();
        run(5);
        assertTrue(player.position.x > 3 && player.position.x < 4.7f, "against the wall " + player.position);
        assertFalse(player.box().overlaps(new Box(5, 0, -5, 6, 3, 5)));
        // It waits, and goes on when the player leaves.
        player.position.set(0, 0, 20);
        run(5);
        assertEquals(17, logic.states().getFirst().x(), 0.01f);
    }

    @Test
    void aGateDoesNotCloseOnSomebody() {
        Entity gate = at("gate", 0, 0, 0);
        gate.add(new BoxCollider(4, 3, 1));
        mover(gate, "open", 0, 4, 1).off = "close";
        start();
        player.position.set(0, 0, 5);
        logic.send("open", 0);
        run(1.5f);
        player.position.set(0, 0, 0);
        logic.send("close", 0);
        run(2);
        assertTrue(logic.states().getFirst().y() >= 1.79f);
        assertEquals(0, player.position.y, 0.001f);
        player.position.set(0, 0, 5);
        run(2);
        assertEquals(0, logic.states().getFirst().y(), 0.001f);
    }

    @Test
    void aHazardHurtsAtItsOwnPaceAndFollowsItsCarrier() {
        Entity base = at("base", 10, 0, 0), blade = scene.create("blade");
        blade.parent(base);
        Hazard hazard = blade.add(new Hazard());
        hazard.damage = 10;
        hazard.every = 0.5f;
        mover(base, "go", -10, 0, 0.1f);
        start();
        run(1);
        assertEquals(0, hurt);
        logic.send("go", 0);
        run(1.3f);
        assertEquals(30, hurt, 0.01f);
    }

    @Test
    void brokenLogicIsRejectedOrHarmless() {
        Entity outer = at("outer", 0, 0, 0), inner = scene.create("inner");
        inner.parent(outer);
        mover(outer, "", 1, 0, 1);
        mover(inner, "", 1, 0, 1);
        assertEquals(2, MovingPart.of(scene, null).size(), "one may carry another");
        inner.remove();
        outer.get(Mover.class).moveX = Float.NaN;
        assertThrows(IllegalArgumentException.class, () -> MovingPart.of(scene, null));
        outer.get(Mover.class).moveX = 1e5f;
        outer.get(Mover.class).seconds = -3;
        Trigger trigger = trigger("empty", 0, null);
        trigger.leave = null;
        at("silent", 0, 0, 0).add(new Message()).text = null;
        at("lonely", 0, 0, 0).add(new Relay()).on = null;
        start();
        run(1);
        SceneSerializer serializer = new SceneSerializer();
        String once = serializer.write(serializer.read(serializer.write(scene)));
        assertEquals(once, serializer.write(serializer.read(once)));
    }

    private int sparks(LevelEffects effects, List<String> heard, Vector3f ear, dev.deritu.blockgine.render.Particles particles) {
        var states = new java.util.HashMap<Integer, dev.deritu.blockgine.net.EntityState>();
        if (logic != null) for (var state : logic.states()) states.put(state.id(), state);
        effects.update(TICK, states, ear, particles, (sound, volume, pitch, pan) -> heard.add(sound + " " + Math.round(volume * 100)), (entity, point) -> point);
        var queue = new dev.deritu.blockgine.render.RenderQueue();
        particles.draw(queue);
        return queue.batches().values().stream().mapToInt(b -> b.indexCount()).sum() / 24;
    }

    @Test
    void effectsObeyTheirSignals() {
        ParticleEmitter burst = at("burst", 0, 0, 0).add(new ParticleEmitter());
        burst.rate = 0;
        burst.burst = 7;
        burst.on = "go";
        SoundEmitter bell = at("bell", 7, 0, 0).add(new SoundEmitter());
        bell.sound = "bell";
        bell.on = "go";
        SoundEmitter fire = at("fire", 0, 0, 0).add(new SoundEmitter());
        fire.sound = "fire";
        fire.every = 1;
        fire.off = "stop";
        start();
        LevelEffects effects = new LevelEffects(scene);
        var particles = new dev.deritu.blockgine.render.Particles();
        List<String> heard = new ArrayList<>();
        assertEquals(0, sparks(effects, heard, new Vector3f(), particles));
        assertFalse(heard.contains("bell 50"));
        logic.send("go", 0);
        logic.tick(TICK, List.of(player));
        assertEquals(7, sparks(effects, heard, new Vector3f(), particles));
        assertEquals(7, sparks(effects, heard, new Vector3f(), particles), "once for each signal");
        assertEquals(1, heard.stream().filter("bell 50"::equals).count(), "half as loud half way: " + heard);
        logic.send("go", 0);
        logic.tick(TICK, List.of(player));
        assertEquals(14, sparks(effects, heard, new Vector3f(), particles));
        heard.clear();
        for (int i = 0; i < 90; i++) sparks(effects, heard, new Vector3f(), particles);
        assertEquals(3, heard.size(), 1, "every second: " + heard);
        logic.send("stop", 0);
        logic.tick(TICK, List.of(player));
        heard.clear();
        for (int i = 0; i < 90; i++) sparks(effects, heard, new Vector3f(), particles);
        assertTrue(heard.isEmpty());
    }

    @Test
    void theOffsetOfAnEffectTurnsWithItsEntity() {
        Entity entity = at("bell", 0, 0, 0);
        entity.transform.rotation.rotateY((float) Math.PI / 2);
        SoundEmitter bell = entity.add(new SoundEmitter());
        bell.sound = "bell";
        bell.offsetZ = 7;
        List<Vector3f> places = new ArrayList<>();
        new LevelEffects(scene).update(TICK, java.util.Map.of(), new Vector3f(), new dev.deritu.blockgine.render.Particles(), (sound, volume, pitch, pan) -> {}, (e, point) -> {
            places.add(new Vector3f(point));
            return point;
        });
        assertEquals(0, places.getFirst().distance(7, 0, 0), 1e-4);
    }

    @Test
    void effectsWithoutSignalsAreNotSentAndHaveLimits() {
        ParticleEmitter wild = at("wild", 0, 0, 0).add(new ParticleEmitter());
        wild.rate = wild.life = wild.speed = wild.spread = 1_000_000;
        wild.size = -5;
        SoundEmitter once = at("once", 0, 0, 0).add(new SoundEmitter());
        once.sound = "x";
        start();
        assertTrue(logic.states().isEmpty());
        LevelEffects effects = new LevelEffects(scene);
        var particles = new dev.deritu.blockgine.render.Particles();
        List<String> heard = new ArrayList<>();
        int most = 0;
        for (int i = 0; i < 600; i++) most = Math.max(most, sparks(effects, heard, new Vector3f(), particles));
        assertTrue(most > 100 && most <= 1200, "sparks: " + most);
        assertEquals(List.of("x 100"), heard, "without a time it sounds once");
        Scene again = new SceneSerializer().read(new SceneSerializer().write(scene));
        assertEquals(1, again.all(ParticleEmitter.class).size());
        assertEquals("x", again.all(SoundEmitter.class).getFirst().sound);
    }

    @Test
    void aTimerRepeatsAndACounterCounts() {
        Timer timer = at("timer", 0, 0, 0).add(new Timer());
        timer.signal = "tick";
        timer.every = 0.5f;
        timer.times = 7;
        Counter counter = at("counter", 0, 0, 0).add(new Counter());
        counter.on = "tick";
        counter.signal = "full";
        counter.reset = "again";
        Timer late = at("late", 0, 0, 0).add(new Timer());
        late.on = "full";
        late.off = "stop";
        late.signal = "late";
        late.every = 0.2f;
        start();
        run(0.4f);
        assertFalse(log.contains("tick"));
        run(1.3f);
        assertEquals(3, java.util.Collections.frequency(log, "tick"));
        assertEquals(1, java.util.Collections.frequency(log, "full"));
        run(10);
        assertEquals(7, java.util.Collections.frequency(log, "tick"), "only that many times");
        assertEquals(2, java.util.Collections.frequency(log, "full"));
        assertTrue(log.contains("late"));
        logic.send("tick, stop", 0);
        run(0.1f);
        log.clear();
        logic.send("again", 0);
        run(0.1f);
        logic.send("tick", 0);
        run(0.1f);
        assertFalse(log.contains("full"), "back to nothing before the third");
        run(2);
        assertFalse(log.contains("late"), "stopped");
    }

    @Test
    void oddTimersDoNotFloodTheGame() {
        Timer timer = at("timer", 0, 0, 0).add(new Timer());
        timer.signal = "tick";
        timer.every = -5;
        Counter counter = at("counter", 0, 0, 0).add(new Counter());
        counter.on = "tick";
        counter.signal = "full";
        counter.count = 0;
        start();
        run(3);
        assertTrue(java.util.Collections.frequency(log, "tick") <= 31, log.size() + " signals");
        assertTrue(log.contains("full"));
    }

    private Teleporter pad(Entity entity, String to) {
        Teleporter teleporter = entity.add(new Teleporter());
        teleporter.to = to;
        return teleporter;
    }

    @Test
    void aPairOfTeleportersTakesThePlayerOnce() {
        pad(at("a", 5, 0, 0), "B");
        pad(at("b", 20, 0, 3), "a").on = "open";
        start();
        run(0.2f);
        assertEquals(0, player.position.x, 1e-3);
        player.position.set(5, 0, 0);
        run(0.5f);
        assertEquals(20, player.position.x, 0.1f);
        assertEquals(3, player.position.z, 0.1f);
        logic.send("open", 0);
        run(0.5f);
        assertEquals(20, player.position.x, 0.1f, "it has to go out first");
        player.position.set(24, 0, 3);
        run(0.2f);
        player.position.set(20, 0, 3);
        run(0.2f);
        assertEquals(5, player.position.x, 0.1f, "and back");
    }

    @Test
    void aTeleporterLeadsToWhereItsTargetIsNow() {
        pad(at("a", 5, 0, 0), "raft");
        mover(at("raft", 20, 0, 0), "go", 6, 0, 0.5f);
        start();
        logic.send("go", 0);
        run(2);
        player.position.set(5, 0, 0);
        run(0.1f);
        assertEquals(26, player.position.x, 0.1f);
    }

    @Test
    void teleportersFindTheirTarget() {
        Entity group = at("one", 0, 0, 0), other = at("two", 0, 0, 0), far = at("exit", 1, 0, 0), near = at("exit", 2, 0, 0), from = at("in", 3, 0, 0);
        near.parent(other);
        from.parent(other);
        Teleporter pad = pad(from, "exit");
        assertSame(near, pad.target(), "the one of its group");
        near.parent(group);
        assertSame(far, pad.target());
        pad.to = "#" + group.id();
        assertSame(group, pad.target());
        for (String nowhere : new String[] {"", "  ", "in", "#99999", "#x", "nobody"}) {
            pad.to = nowhere;
            assertNull(pad.target(), nowhere);
        }
        start();
        player.position.set(3, 0, 0);
        run(0.3f);
        assertEquals(3, player.position.x, 1e-3);
    }

    // ---- Saving half way ----

    /** A level on its own, played by one body with inputs that can be repeated. */
    private static final class Run {
        final PhysicsWorld world = new PhysicsWorld();
        final Body player = new Body(0.8f, 1.8f);
        final LevelLogic logic;
        List<String> log = new ArrayList<>();

        Run(Scene scene) {
            world.addStatic(new Box(-50, -1, -50, 50, 0, 50));
            player.manual = true;
            logic = new LevelLogic(scene, world, new LevelLogic.Host() {
                public void hurt(Body body, float damage) {
                    log.add("hurt " + damage);
                }

                public void message(Entity entity) {
                    log.add("message " + entity.id());
                }

                public void signal(String name) {
                    log.add(name);
                }

                public void happened(String name, Entity entity) {
                    log.add(name + " " + entity.id());
                }
            });
        }

        /** The same level somewhere else, through the text of a file. */
        Run again(Scene scene) {
            Run other = new Run(scene);
            Gson gson = new Gson();
            other.logic.restore(gson.fromJson(gson.toJson(logic.save()), LevelLogic.State.class));
            other.player.position.set(player.position);
            other.player.velocity.set(player.velocity);
            other.player.flung.set(player.flung);
            other.logic.arrive(other.player);
            return other;
        }

        void step(float x, float z, boolean use) {
            player.velocity.x = x;
            player.velocity.z = z;
            world.move(player, TICK);
            if (use) logic.use(player);
            logic.tick(TICK, List.of(player));
            world.step(TICK);
        }

        String seen() {
            String all = log + " " + player.position.x + " " + player.position.y + " " + player.position.z + " " + logic.states() + " " + logic.usable(player);
            log = new ArrayList<>();
            return all;
        }
    }

    /** Everything that hears or sends, crowded together so that it happens. */
    private static Scene anything(Random random) {
        Scene scene = new Scene();
        List<Entity> all = new ArrayList<>();
        for (int i = 0; i < 24; i++) {
            Entity entity = scene.create("thing " + i);
            entity.transform.position.set(random.nextInt(-6, 7), 0, random.nextInt(-6, 7));
            if (random.nextInt(3) == 0 && !all.isEmpty()) entity.parent(all.get(random.nextInt(all.size())));
            all.add(entity);
            switch (random.nextInt(12)) {
                case 0, 1 -> {
                    Mover mover = entity.add(new Mover());
                    mover.on = some(random);
                    mover.off = some(random);
                    mover.then = some(random);
                    mover.moveX = random.nextInt(-3, 4);
                    mover.moveY = random.nextInt(0, 3);
                    mover.turn = random.nextInt(3) * 45;
                    mover.seconds = random.nextFloat(0.2f, 3);
                    mover.loop = random.nextBoolean();
                    mover.passable = random.nextInt(4) == 0;
                    BoxCollider box = entity.add(new BoxCollider(2, 0.3f, 2));
                    box.followTurn = random.nextBoolean();
                }
                case 2 -> {
                    Trigger trigger = entity.add(new Trigger());
                    trigger.signal = some(random);
                    trigger.leave = some(random);
                    trigger.repeat = random.nextInt(4) > 0;
                    trigger.use = random.nextInt(3) == 0;
                    trigger.delay = random.nextInt(3) * 0.4f;
                    trigger.width = trigger.depth = 4;
                }
                case 3 -> {
                    Timer timer = entity.add(new Timer());
                    timer.on = some(random);
                    timer.off = some(random);
                    timer.signal = some(random);
                    timer.every = random.nextFloat(0.3f, 2);
                    timer.times = random.nextInt(4);
                }
                case 4 -> {
                    Counter counter = entity.add(new Counter());
                    counter.on = some(random) + ", " + some(random);
                    counter.reset = some(random);
                    counter.signal = some(random);
                    counter.count = random.nextInt(1, 6);
                }
                case 5 -> {
                    Relay relay = entity.add(new Relay());
                    relay.on = some(random) + ", " + some(random);
                    relay.signal = some(random);
                    relay.delay = random.nextFloat();
                }
                case 6 -> {
                    Teleporter teleporter = entity.add(new Teleporter());
                    teleporter.to = "thing " + random.nextInt(24);
                    teleporter.on = random.nextBoolean() ? "" : some(random);
                    teleporter.off = some(random);
                }
                case 7 -> {
                    Cutscene shown = entity.add(new Cutscene());
                    shown.on = some(random);
                    shown.atEnd = some(random);
                    shown.once = random.nextInt(3) > 0;
                    for (int step = random.nextInt(4); step > 0; step--) shown.steps.add(CutsceneTest.signal(random.nextFloat(), some(random)));
                }
                case 8 -> {
                    Liquid liquid = entity.add(new Liquid());
                    liquid.on = random.nextBoolean() ? "" : some(random);
                    liquid.off = some(random);
                    liquid.width = liquid.depth = 4;
                    liquid.currentX = random.nextInt(-1, 2);
                }
                case 9 -> {
                    Push push = entity.add(new Push());
                    push.on = random.nextBoolean() ? "" : some(random);
                    push.off = some(random);
                    push.pad = random.nextBoolean();
                    push.followTurn = random.nextBoolean();
                    push.pushZ = random.nextInt(-3, 4);
                    push.pushY = random.nextInt(9);
                }
                case 10 -> {
                    entity.parent(null);
                    entity.transform.position.y = 4;
                    Pushable box = entity.add(new Pushable());
                    box.reset = some(random);
                    box.then = some(random);
                }
                default -> {
                    Hazard hazard = entity.add(new Hazard());
                    hazard.width = hazard.depth = 3;
                    ParticleEmitter effect = entity.add(new ParticleEmitter());
                    effect.on = some(random);
                    effect.off = some(random);
                    SoundEmitter sound = entity.add(new SoundEmitter());
                    sound.on = some(random);
                }
            }
        }
        return scene;
    }

    private static String some(Random random) {
        return random.nextInt(5) == 0 ? "" : random.nextInt(6) == 0 ? "start" : "s" + random.nextInt(8);
    }

    @Test
    void aLevelThatWasSavedGoesOnTheSame() {
        int busy = 0;
        for (int seed = 0; seed < 80; seed++) {
            Random random = new Random(seed);
            Scene scene = anything(random);
            Run whole = new Run(scene), parts = whole;
            int cut = random.nextInt(1, 400);
            float x = 0, z = 0;
            for (int tick = 0; tick < 600; tick++) {
                if (tick % 20 == 0) {
                    x = random.nextInt(-1, 2) * 4;
                    z = random.nextInt(-1, 2) * 4;
                }
                boolean use = random.nextInt(10) == 0;
                whole.step(x, z, use);
                String expected = whole.seen();
                if (parts != whole) {
                    parts.step(x, z, use);
                    assertEquals(expected, parts.seen(), "seed " + seed + ", saved at " + cut + ", tick " + tick);
                }
                if (!expected.startsWith("[]")) busy++;
                // And once more later, from what was already restored.
                if (tick == cut || tick == cut + 150) parts = (parts == whole ? whole : parts).again(scene);
            }
        }
        assertTrue(busy > 5_000, "the levels did very little: " + busy);
    }

    @Test
    void aSaveThatDoesNotFitIsIgnored() {
        mover(at("lift", 0, 0, 0), "up", 0, 3, 1).loop = true;
        at("clock", 0, 0, 9).add(new Timer()).signal = "tick";
        at("counter", 0, 0, 9).add(new Counter()).on = "tick";
        Run empty = new Run(scene);
        empty.logic.restore(new LevelLogic.State(true, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null));
        empty.step(0, 0, false);
        Gson gson = new Gson();
        String good = gson.toJson(empty.logic.save());
        Random random = new Random(3);
        String[] wrong = {"null", "-7", "1e30", "2147483647", "[]", "true", "\"NaN\"", "\"x\""};
        for (int i = 0; i < 500; i++) {
            String bad = java.util.regex.Pattern.compile("(?<=[:\\[,])(-?[0-9.]+|true|false|\"[a-z]+\"(?!:))").matcher(good).replaceAll(m -> random.nextInt(4) == 0 ? wrong[random.nextInt(wrong.length)] : m.group());
            LevelLogic.State state;
            try {
                state = gson.fromJson(bad, LevelLogic.State.class);
            } catch (com.google.gson.JsonParseException | NumberFormatException e) {
                continue;
            }
            Run run = new Run(scene);
            run.logic.restore(state);
            for (int tick = 0; tick < 60; tick++) run.step(1, 0, true);
            for (var part : run.logic.states()) assertTrue(part.y() >= 0 && part.y() <= 3, bad);
        }
    }

    public static final class Memory extends Component implements ServerComponent {
        String kept = "";
        boolean broken;
        int ticks;

        @Override
        public void tick(float seconds, java.util.function.Consumer<String> send) {
            ticks++;
        }

        @Override
        public String save() {
            if (broken) throw new NoSuchMethodError("old engine");
            return kept;
        }

        @Override
        public void restore(String saved) {
            if (saved.equals("bad")) throw new IllegalStateException("cannot read it");
            kept = saved;
        }
    }

    @Test
    void componentsOfPluginsRememberWhatTheyWant() {
        Entity entity = at("two", 0, 0, 0);
        Memory first = entity.add(new Memory()), second = entity.add(new Memory()), broken = at("broken", 0, 0, 0).add(new Memory()), large = at("large", 0, 0, 0).add(new Memory());
        first.kept = "one";
        second.kept = "two";
        broken.broken = true;
        large.kept = "x".repeat(LevelLogic.MAX_SAVED + 1);
        Run run = new Run(scene);
        run.step(0, 0, false);
        LevelLogic.State state = run.logic.save();
        assertEquals(2, state.plugins().size());
        run.step(0, 0, false);
        assertEquals(1, broken.ticks, "one that fails stops, and the match goes on");
        first.kept = second.kept = "";
        new Run(scene).logic.restore(state);
        assertEquals("one two", first.kept + " " + second.kept);
        int before = second.ticks;
        first.kept = "bad";
        Run again = run.again(scene);
        again.step(0, 0, false);
        assertEquals(before + 1, second.ticks);
        assertEquals(2, first.ticks, "it could not read its save");
    }
}
