package dev.deritu.blockgine.logic;

import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.physics.Body;
import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.physics.PhysicsWorld;
import dev.deritu.blockgine.plugin.Meter;
import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.script.ScriptRun;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import org.joml.Vector3f;

/** Runs everything of a scene that works with signals. Only the server has one. */
public final class LevelLogic {
    /** The signal that goes out by itself when the level begins. */
    public static final String START = "start";
    private static final int MAX_WAITING = 1000;
    private static final System.Logger LOG = System.getLogger("Blockgine/Logic");

    /** What only the game can do. */
    public interface Host {
        void hurt(Body player, float damage);

        /** The same for a game that cares about what it was. */
        default void hurt(Body player, float damage, Hazard by) {
            hurt(player, damage);
        }

        void message(Entity entity);

        /** A signal went out. The game may wait for it too. */
        void signal(String name);

        /** A trigger went off or something began to move, for sounds. {@code name} is "trigger", "mover", "teleport" or "box". */
        void happened(String name, Entity entity);

        /** How many ticks a player needs to hear of something and do something about it, see {@link dev.deritu.blockgine.net.NetGame#delay}. */
        default int delay(Body player) {
            return 0;
        }

        /** The team of a player, from 1, or 0 when there are none. What is for a team is not there for the others. */
        default int team(Body player) {
            return 0;
        }

        /** What the scripts of a level can do in this game. Without it they do not run. */
        default ScriptWorld scripts() {
            return null;
        }

        /** Whether the players saw this scene before this match, so that only its signals go out. */
        default boolean seen(Cutscene scene) {
            return false;
        }

        /** They see it now, to the end or until they skip it. */
        default void shown(Cutscene scene) {}

        /** Lightning falls there, for all to see and to hear. It hurts nobody. */
        default void lightning(float x, float y, float z) {}

        /** Where the random numbers of the scripts begin. */
        default long seed() {
            return 0;
        }
    }

    private record Turn(int tick, boolean active) {}

    private static final class Moving {
        final MovingPart part;
        boolean active, back;
        /** From 0, at home, to 1. */
        float progress;
        /** What signals said and did not begin yet: each one the tick and which way. */
        final List<Turn> turns = new ArrayList<>();
        /** What scripts add: how far, and, in x, how many radians. */
        final Slide shift = new Slide(), spin = new Slide();
        /** The ticks when a script last asked for each of them. */
        final int[] asked = {-1000, -1000};

        Moving(MovingPart part) {
            this.part = part;
        }

        /** Its mover has nothing to do. */
        boolean rests() {
            return !(active && part.mover.loop) && progress == (active ? 1 : 0);
        }

        /** The last thing that signals said. */
        boolean told() {
            return turns.isEmpty() ? active : turns.getLast().active;
        }
    }

    private final class Watched<T extends Zone> {
        final T zone;
        final Box box;
        final MovingPart part;
        final Map<Body, Float> inside = new IdentityHashMap<>();
        boolean sent, left;
        /** Of a level that goes on: somebody was inside, and for how long a hazard lets those who come back be. */
        boolean held;
        float rest;

        Watched(T zone, List<Moving> parts) {
            this.zone = zone;
            box = zone.box();
            Entity carrier = MovingPart.carrier(zone.entity());
            part = parts.stream().map(m -> m.part).filter(p -> p.mover.entity() == carrier).findFirst().orElse(null);
        }

        boolean holds(Body body) {
            if (zone.forTeam() != 0 && zone.forTeam() != host.team(body)) return false;
            return (part == null ? box : part.place(box, zone.followTurn, part.offset, part.turn)).overlaps(body.box());
        }
    }

    private static final class Switch {
        final int id;
        final Effect effect;
        final Vector3f at;
        boolean on;
        int heard;

        Switch(int id, Effect effect) {
            this.id = id;
            this.effect = effect;
            at = effect.entity().worldMatrix().getTranslation(new Vector3f());
            on = SignalUser.names(effect.on).isEmpty();
        }
    }

    private static final class Ticking {
        final Timer timer;
        boolean on;
        float wait;
        int sent;

        Ticking(Timer timer) {
            this.timer = timer;
        }

        void start() {
            on = true;
            sent = 0;
            wait = every();
        }

        float every() {
            return Math.max(0.1f, timer.every);
        }
    }

    private static final class Portal {
        final Watched<Teleporter> from;
        final Vector3f to;
        final Entity target;
        /** What carries the target, or null. */
        final MovingPart part;
        boolean on;

        Portal(Watched<Teleporter> from, Entity target, List<Moving> parts) {
            Entity carrier = target == null ? null : MovingPart.carrier(target);
            part = parts.stream().map(m -> m.part).filter(p -> p.mover.entity() == carrier).findFirst().orElse(null);
            this.from = from;
            this.target = target;
            to = target == null ? null : target.worldMatrix().getTranslation(new Vector3f());
            on = SignalUser.names(from.zone.on).isEmpty();
        }
    }

    /** A scene that is on. {@code sent} are its signals that went out already. */
    private static final class Showing {
        final Cutscene scene;
        final List<Cutscene.Step> signals;
        final float length;
        float time;
        int sent;

        Showing(Cutscene scene) {
            this.scene = scene;
            signals = scene.signals();
            length = new CutsceneTrack(scene).length();
        }
    }

    private record Waiting(String name, float[] seconds) {}

    private final PhysicsWorld world;
    private final Host host;
    private final List<Moving> movers = new ArrayList<>();
    private final List<Watched<Trigger>> triggers = new ArrayList<>();
    private final List<Watched<Hazard>> hazards = new ArrayList<>();
    private final Map<Relay, Set<String>> relays = new LinkedHashMap<>();
    private final List<Message> messages;
    private final List<Waiting> waiting = new ArrayList<>();
    private final List<Switch> switches = new ArrayList<>();
    private final List<Ticking> timers = new ArrayList<>();
    private final Map<Counter, int[]> counters = new LinkedHashMap<>();
    private final LevelVolumes volumes;
    final List<PushedBox> boxes;
    /** Those who hold triggers down: the players and the boxes. */
    private final List<Body> pressing = new ArrayList<>();
    private final List<Portal> portals = new ArrayList<>();
    /** Those that plugins bring. */
    private final List<ServerComponent> acting = new ArrayList<>();
    private final Scripts scripts;
    private final List<Cutscene> cutscenes;
    /** Null in a level without a {@link Sky}. */
    private final SkyClock sky;
    private final List<SkyChange> changes;
    /** Those that wait until the one before ends, and those that began in this level. */
    private final List<Cutscene> next = new ArrayList<>();
    private final Set<Cutscene> shown = new HashSet<>();
    private Showing showing;
    private boolean started, closed, resting;
    private int tick;
    /** Who may stand on something. */
    private Collection<Body> bodies = List.of();
    /** Metres from a player to something that moves, within which they are told before it does. */
    private static final float NEAR = 6;
    /** A script that moves the same thing again within so many ticks, or for less than these seconds, does it all the time. */
    private static final int OFTEN = 6;
    private static final float SHORT = 0.25f;

    public LevelLogic(Scene scene, PhysicsWorld world, Host host) {
        this.world = world;
        this.host = host;
        for (MovingPart part : MovingPart.of(scene, world)) movers.add(new Moving(part));
        volumes = new LevelVolumes(scene, world, movers.stream().map(m -> m.part).toList());
        boxes = PushedBox.of(scene, world);
        for (Trigger trigger : scene.all(Trigger.class)) triggers.add(new Watched<>(trigger, movers));
        for (Hazard hazard : scene.all(Hazard.class)) {
            if (!Float.isFinite(hazard.damage)) throw new IllegalArgumentException(hazard.entity().name + " has no valid damage");
            hazards.add(new Watched<>(hazard, movers));
        }
        for (Relay relay : scene.all(Relay.class)) relays.put(relay, new HashSet<>());
        messages = scene.all(Message.class);
        cutscenes = scene.all(Cutscene.class);
        if (cutscenes.size() > Cutscene.MAX) throw new IllegalArgumentException("More than " + Cutscene.MAX + " cutscenes");
        sky = Sky.of(scene) == null ? null : new SkyClock(Sky.of(scene), host.seed());
        changes = scene.all(SkyChange.class);
        for (Timer timer : scene.all(Timer.class)) timers.add(new Ticking(timer));
        for (Counter counter : scene.all(Counter.class)) counters.put(counter, new int[1]);
        for (Teleporter teleporter : scene.all(Teleporter.class)) portals.add(new Portal(new Watched<>(teleporter, movers), teleporter.target(), movers));
        for (Entity entity : scene.entities()) for (Component component : entity.components()) if (component instanceof ServerComponent server) acting.add(server);
        int id = LevelEffects.FIRST_ID;
        for (Effect effect : LevelEffects.of(scene)) {
            // The others never change, so nobody has to be told.
            if (!effect.hears().isEmpty()) switches.add(new Switch(id, effect));
            id++;
        }
        scripts = new Scripts(scene, host.scripts(), host.seed(), new Scripts.Movers() {
            @Override
            public boolean move(Entity entity, Vector3f shift, float seconds) {
                Moving m = moving(entity);
                if (m != null) slide(m, m.shift, shift, seconds);
                return m != null;
            }

            @Override
            public boolean turn(Entity entity, float degrees, float seconds) {
                Moving m = moving(entity);
                if (m != null) slide(m, m.spin, new Vector3f((float) Math.toRadians(degrees), 0, 0), seconds);
                return m != null;
            }

            @Override
            public Vector3f now(Entity entity, Vector3f point) {
                return LevelLogic.this.now(entity, point);
            }

            @Override
            public Box now(Zone zone) {
                return LevelLogic.this.now(zone.entity(), zone.box(), zone.followTurn);
            }

            @Override
            public Boolean play(Entity entity) {
                Cutscene scene = entity.get(Cutscene.class);
                return scene == null ? null : LevelLogic.this.play(scene);
            }

            @Override
            public SkyClock sky() {
                return sky;
            }
        }, names -> send(names, 0));
    }

    /** Where a point of an entity is after what moves it. */
    public Vector3f now(Entity entity, Vector3f point) {
        Moving m = moving(MovingPart.carrier(entity));
        return m == null ? point : m.part.matrix(m.part.state()).transformPosition(point);
    }

    /** The same for a box, that turns only when {@code follows} says so. */
    public Box now(Entity entity, Box box, boolean follows) {
        Moving m = moving(MovingPart.carrier(entity));
        return m == null ? box : m.part.place(box, follows, m.part.offset, m.part.turn);
    }

    private Moving moving(Entity entity) {
        for (Moving m : movers) if (m.part.mover.entity() == entity) return m;
        return null;
    }

    /** Sends a signal, or several with commas between them. Nothing hears it until the next tick, so a circle of signals cannot hang the game. */
    public void send(String names, float delay) {
        for (String name : SignalUser.names(names)) {
            if (waiting.size() < MAX_WAITING) waiting.add(new Waiting(name, new float[] {Float.isFinite(delay) ? delay : 0}));
        }
    }

    // ---- Scenes ----

    /**
     * Shows a scene now, or after the one that is on. One that is already on or waits does not begin again. If it is only for once and they
     * have seen it, all its signals go out, so that a door that waits for its end opens. False when they do not see it.
     */
    private boolean play(Cutscene scene) {
        if (showing != null && showing.scene == scene || next.contains(scene) || scene.once && shown.contains(scene)) return false;
        boolean before = shown.contains(scene);
        shown.add(scene);
        if (closed || scene.once && !before && host.seen(scene)) {
            finish(new Showing(scene));
            return false;
        }
        next.add(scene);
        begin();
        return true;
    }

    /** Shows the scene of an object, as a script does. False when nobody will see it. */
    public boolean show(Entity entity) {
        Cutscene scene = entity.get(Cutscene.class);
        return scene != null && play(scene);
    }

    private void begin() {
        if (showing != null || next.isEmpty()) return;
        showing = new Showing(next.removeFirst());
        host.shown(showing.scene);
    }

    /** The signals that did not go out yet, each one once and in its order, and the one of the end. */
    private void finish(Showing scene) {
        List<String> names = new ArrayList<>();
        while (scene.sent < scene.signals.size()) names.addAll(SignalUser.names(scene.signals.get(scene.sent++).text));
        names.addAll(SignalUser.names(scene.scene.atEnd));
        // A name is heard once per tick, so the second time that it goes out waits a little, or a counter would miss it.
        Map<String, Integer> times = new HashMap<>();
        for (String name : names) send(name, (times.merge(name, 1, Integer::sum) - 1) * 0.05f);
    }

    private void show(float seconds) {
        showing.time += seconds;
        while (showing.sent < showing.signals.size() && showing.signals.get(showing.sent).time <= showing.time) send(showing.signals.get(showing.sent++).text, 0);
        if (showing.time >= showing.length) skip();
    }

    /** Ends the scene that is on, as if all of it had been seen. */
    public void skip() {
        if (showing == null) return;
        finish(showing);
        showing = null;
        begin();
    }

    /** The match is over: no other scene begins, and those that did not end only give their signals. */
    public void close() {
        closed = true;
        if (showing != null) finish(showing);
        showing = null;
        for (Cutscene scene : next) finish(new Showing(scene));
        next.clear();
    }

    /** The scene that is on, or null. */
    public Cutscene scene() {
        return showing == null ? null : showing.scene;
    }

    /** Seconds since the scene that is on began. */
    public float sceneTime() {
        return showing == null ? 0 : showing.time;
    }

    /** While it rests, everything waits as during a scene. */
    public void rest(boolean now) {
        resting = now;
    }

    /**
     * While a scene is on, signals arrive and what moves goes on, so that it can show a gate that opens. The rest waits for its end as if
     * no time went by: timers, scripts, what plugins bring, triggers, hazards and teleporters.
     */
    public void tick(float seconds, Collection<Body> players) {
        tick++;
        bodies = players;
        // The level begins with the first player: before that nobody would see it.
        if (!started && players.isEmpty()) return;
        if (!started) {
            started = true;
            for (Moving m : movers) if (m.part.mover.hears().isEmpty() || SignalUser.names(m.part.mover.on).isEmpty()) m.active = true;
            for (Message message : messages) if (message.hears().isEmpty()) host.message(message.entity());
            for (Ticking t : timers) if (SignalUser.names(t.timer.on).isEmpty()) t.start();
            send(START, 0);
        }
        if (!boxes.isEmpty()) {
            world.crowd.clear();
            world.crowd.addAll(players);
        }
        List<String> due = new ArrayList<>();
        waiting.removeIf(w -> {
            if ((w.seconds[0] -= seconds) > 0) return false;
            if (!due.contains(w.name)) due.add(w.name);
            return true;
        });
        // One that begins now is seen from its first moment, and the rest already waits.
        if (showing != null) show(seconds);
        due.forEach(this::hear);
        boolean goesOn = showing == null && !resting;
        if (sky != null) sky.tick(seconds, goesOn, names -> send(names, 0), () -> strike(players));
        if (goesOn) {
            for (Ticking t : timers) count(t, seconds);
            act(component -> component.tick(seconds, names -> send(names, 0)));
            scripts.tick(seconds);
        }
        for (Moving m : movers) {
            move(m, seconds, players);
            m.shift.begin(tick);
            m.spin.begin(tick);
            m.shift.go(m.part, world, m.shift, m.spin, m.part.way(m.progress), m.part.turned(m.progress), seconds, players);
            m.spin.go(m.part, world, m.shift, m.spin, m.part.way(m.progress), m.part.turned(m.progress), seconds, players);
            m.part.tell(m.shift, m.spin, tick, m.rests());
        }
        volumes.follow();
        if (!boxes.isEmpty()) for (PushedBox box : PushedBox.back(boxes, world)) {
            host.happened("box", box.box.entity());
            send(box.box.then, 0);
        }
        if (!goesOn) return;
        Collection<Body> press = players;
        if (!boxes.isEmpty()) {
            pressing.clear();
            pressing.addAll(players);
            for (PushedBox box : boxes) pressing.add(box.crate.body);
            press = pressing;
        }
        for (Watched<Trigger> t : triggers) watch(t, t.zone.use ? players : press);
        for (Watched<Hazard> h : hazards) burn(h, seconds, players);
        for (Portal p : portals) teleport(p, players);
    }

    private void strike(Collection<Body> players) {
        if (players.isEmpty()) return;
        Body near = players.stream().skip(sky.pick(players.size())).findFirst().orElseThrow();
        float[] at = sky.near(near.position.x, near.position.z);
        host.lightning(at[0], near.position.y, at[1]);
    }

    /** The code of a plugin may fail in any way, and that must not end the match. */
    private void act(Consumer<ServerComponent> what) {
        acting.removeIf(component -> {
            try {
                Meter.run(component, () -> what.accept(component));
                return false;
            } catch (Exception | LinkageError | AssertionError | StackOverflowError e) {
                LOG.log(System.Logger.Level.ERROR, component.getClass().getName() + " failed and stops until the next match", e);
                return true;
            }
        });
    }

    private void count(Ticking t, float seconds) {
        if (!t.on || (t.wait -= seconds) > 0) return;
        // What is left over counts for the next time, so it keeps the pace.
        t.wait = Math.max(t.wait, -t.every()) + t.every();
        send(t.timer.signal, 0);
        if (t.timer.times > 0 && ++t.sent >= t.timer.times) t.on = false;
    }

    private void teleport(Portal p, Collection<Body> players) {
        Map<Body, Float> inside = p.from.inside;
        inside.keySet().removeIf(body -> !players.contains(body) || !p.from.holds(body));
        if (!p.on || p.to == null) return;
        for (Body body : players) {
            if (inside.containsKey(body) || !p.from.holds(body)) continue;
            host.happened("teleport", p.from.zone.entity());
            body.position.set(p.part == null ? p.to : p.part.matrix(p.part.state()).transformPosition(new Vector3f(p.to)));
            body.still();
            host.happened("teleport", p.target);
            // Whoever arrives at another one has to go out first: a pair does not send anybody back and forth.
            for (Portal other : portals) if (other.from.holds(body)) other.from.inside.put(body, 0f);
        }
    }

    private void hear(String name) {
        host.signal(name);
        if (!acting.isEmpty()) act(component -> component.hear(name));
        scripts.hear(name);
        for (Moving m : movers) {
            if (SignalUser.names(m.part.mover.off).contains(name)) turn(m, false);
            if (SignalUser.names(m.part.mover.on).contains(name)) turn(m, true);
        }
        volumes.hear(name);
        for (PushedBox box : boxes) if (SignalUser.names(box.box.reset).contains(name)) box.returns = true;
        for (Switch s : switches) {
            if (SignalUser.names(s.effect.off).contains(name)) s.on = false;
            if (!SignalUser.names(s.effect.on).contains(name)) continue;
            s.on = true;
            s.heard++;
        }
        for (Ticking t : timers) {
            if (SignalUser.names(t.timer.off).contains(name)) t.on = false;
            if (SignalUser.names(t.timer.on).contains(name)) t.start();
        }
        for (Portal p : portals) {
            if (SignalUser.names(p.from.zone.off).contains(name)) p.on = false;
            if (SignalUser.names(p.from.zone.on).contains(name)) p.on = true;
        }
        counters.forEach((counter, heard) -> {
            if (SignalUser.names(counter.reset).contains(name)) heard[0] = 0;
            if (!SignalUser.names(counter.on).contains(name) || ++heard[0] < counter.count) return;
            heard[0] = 0;
            send(counter.signal, 0);
        });
        if (sky != null) for (SkyChange change : changes) if (change.hears().contains(name)) sky.change(change);
        for (Message message : messages) if (message.hears().contains(name)) host.message(message.entity());
        for (Cutscene scene : cutscenes) if (scene.hears().contains(name)) play(scene);
        relays.forEach((relay, heard) -> {
            List<String> needed = relay.hears();
            if (!needed.contains(name)) return;
            heard.add(name);
            if (!heard.containsAll(needed)) return;
            heard.clear();
            send(relay.signal, relay.delay);
        });
    }

    /**
     * A signal takes something away from home or back: now, or in as many ticks as the furthest of the guests next to it needs to hear of it. Then it begins for them
     * at the same time as for the match, and not once they have walked on it as if it stood still.
     */
    private void turn(Moving m, boolean active) {
        if (m.told() == active) return;
        int ticks = 0;
        for (Body body : bodies) {
            int delay = host.delay(body);
            if (delay > ticks && near(m.part, body)) ticks = delay;
        }
        int from = m.turns.isEmpty() ? tick : m.turns.getLast().tick;
        int when = Math.max(tick + Math.min(ticks, MovingPart.MOST_CHANGE), from);
        // With another one that comes in this tick, the order has to stay.
        if (when == tick && m.turns.isEmpty()) {
            turned(m, active);
            return;
        }
        // Of two in the same tick the last one counts.
        if (!m.turns.isEmpty() && when == from) m.turns.removeLast();
        if (m.told() != active) m.turns.add(new Turn(when, active));
    }

    private static boolean near(MovingPart part, Body body) {
        for (MovingPart each : part.family) if (each.far(body) < NEAR) return true;
        return false;
    }

    private void turned(Moving m, boolean active) {
        if (active && !m.active) host.happened("mover", m.part.mover.entity());
        m.active = active;
    }

    private void move(Moving m, float seconds, Collection<Body> players) {
        while (!m.turns.isEmpty() && m.turns.getFirst().tick <= tick) turned(m, m.turns.removeFirst().active);
        m.part.goes = m.active;
        m.part.change = m.turns.isEmpty() ? 0 : m.turns.getFirst().tick - tick;
        m.part.again = m.turns.size() < 2 ? 0 : m.turns.get(1).tick - tick;
        Mover mover = m.part.mover;
        if (m.active && mover.loop) {
            if (m.progress >= 1) m.back = true;
            if (m.progress <= 0) m.back = false;
        } else {
            m.back = !m.active;
        }
        if (m.progress == (m.back ? 0 : 1)) return;
        m.progress = m.part.go(world, m.progress, m.back, m.shift.now(), m.spin.now().x, seconds, players);
        if (!m.back && m.progress == 1) send(mover.then, 0);
    }

    /**
     * A script gives something a way: now, or, as with {@link #turn}, once the furthest of the guests next to it can know. One that lasts a moment, or that comes right
     * after another, is of a script that says all the time where it goes: that would be late for nothing and fill the line, so it begins at once and nobody is told.
     */
    private void slide(Moving m, Slide slide, Vector3f goal, float seconds) {
        int asked = slide == m.spin ? 1 : 0, gap = tick - m.asked[asked], ticks = 0;
        boolean often = gap < OFTEN;
        m.asked[asked] = tick;
        // The one before did not begin and has no time left.
        if (often && !slide.next.isEmpty()) slide.next.removeLast();
        if (!often && seconds >= SHORT) for (Body body : bodies) {
            int delay = host.delay(body);
            if (delay > ticks && near(m.part, body)) ticks = delay;
        }
        int when = tick + Math.min(ticks, MovingPart.MOST_CHANGE);
        if (!slide.next.isEmpty()) when = Math.max(when, slide.next.getLast().tick() + 1);
        if (when == tick || slide.next.size() == Slide.MOST) {
            slide.next.clear();
            slide.start(goal, seconds);
            slide.told = !often && seconds >= SHORT;
        } else slide.next.add(new Slide.Next(when, new Vector3f(goal), Math.max(0.05f, seconds)));
    }

    private void watch(Watched<Trigger> t, Collection<Body> players) {
        boolean before = t.held || !t.inside.isEmpty();
        t.held = false;
        t.inside.keySet().removeIf(body -> !players.contains(body) || !t.holds(body));
        for (Body body : players) if (t.holds(body)) t.inside.put(body, 0f);
        boolean now = !t.inside.isEmpty();
        if (now && !before && !t.zone.use) fire(t);
        if (!now && before && (t.zone.repeat || !t.left)) {
            t.left = true;
            send(t.zone.leave, 0);
        }
    }

    private void fire(Watched<Trigger> t) {
        if (t.sent && !t.zone.repeat) return;
        t.sent = true;
        host.happened("trigger", t.zone.entity());
        send(t.zone.signal, t.zone.delay);
    }

    /** True if the key would do something here. */
    public boolean usable(Body player) {
        if (showing != null) return false;
        for (Watched<Trigger> t : triggers) if (t.zone.use && (!t.sent || t.zone.repeat) && t.holds(player)) return true;
        return false;
    }

    public void use(Body player) {
        if (showing != null) return;
        for (Watched<Trigger> t : triggers) if (t.zone.use && t.holds(player)) fire(t);
    }

    private void burn(Watched<Hazard> h, float seconds, Collection<Body> players) {
        h.inside.keySet().removeIf(body -> !players.contains(body));
        for (Body body : players) {
            // The wait goes on outside, so going in and out does not hurt more often.
            float wait = h.inside.getOrDefault(body, h.rest) - seconds;
            if (wait <= 0 && h.holds(body)) {
                host.hurt(body, Math.max(0, h.zone.damage), h.zone);
                wait = every(h.zone);
            }
            h.inside.put(body, Math.max(0, wait));
        }
        h.rest = Math.max(0, h.rest - seconds);
    }

    private static float every(Hazard hazard) {
        return Math.max(0.1f, hazard.every);
    }

    /** The longest text that a component of a plugin may leave in a save, and all of them together. */
    public static final int MAX_SAVED = 16_384, MAX_ALL_SAVED = 1 << 18;
    /** More than this in one list of a save is not from this engine. */
    private static final int MAX_LIST = 10_000;

    /**
     * How a level is half way, as plain data. Things are called by their entity in the scene, so it only makes sense with the same
     * scene. Of the players it only knows what cannot be seen from where they are.
     */
    public record State(boolean started, List<Pending> waiting, List<Moved> movers, List<Stepped> triggers, List<Rest> hazards, List<Heard> relays,
                        List<Ticked> timers, List<Count> counters, List<Gate> portals, List<Switched> switches, List<Plugged> plugins,
                        List<Glided> glided, List<Scripted> scripts, Scenes scenes,
                        List<Flowing> volumes, List<Boxed> boxes, SkyClock.State sky) {
        /** A liquid or a zone that pushes, whose signals may have turned it on. */
        public record Flowing(int entity, String type, boolean on) {}

        /** Where a box that somebody pushed is, how fast it falls and a pad threw it, and whether it has to go back as soon as nobody is there. */
        public record Boxed(int entity, float x, float y, float z, float fall, float flungX, float flungZ, boolean returns) {}

        public record Pending(String name, float seconds) {}

        public record Moved(int entity, boolean active, boolean back, float progress) {}

        /** {@code held}: somebody was inside, so going on does not count as coming in. */
        public record Stepped(int entity, boolean sent, boolean left, boolean held) {}

        /** Seconds until it hurts whoever was inside. */
        public record Rest(int entity, float seconds) {}

        public record Heard(int entity, List<String> names) {}

        public record Ticked(int entity, boolean on, float left, int sent) {}

        public record Count(int entity, int heard) {}

        /** {@code held}: somebody was inside, who has to go out before it takes them. */
        public record Gate(int entity, boolean on, boolean held) {}

        /** An entity may have effects of several types. */
        public record Switched(int entity, String type, boolean on, int heard) {}

        public record Plugged(int entity, String type, String text) {}

        /** What a script moved or turned: x, y and z, or radians in x. {@code progress}: from 0 to 1 between those two. */
        public record Glided(int entity, boolean turns, float fromX, float fromY, float fromZ, float toX, float toY, float toZ, float seconds, float progress) {}

        public record Scripted(int entity, ScriptRun.State state) {}

        /** {@code on} is the scene that is seen, or 0, with its seconds and how many of its signals went out. {@code next} wait for its end, and {@code shown} began in this level. */
        public record Scenes(int on, float time, int sent, List<Integer> next, List<Integer> shown) {}
    }

    public State save() {
        List<State.Heard> heard = new ArrayList<>();
        relays.forEach((relay, names) -> {
            if (!names.isEmpty()) heard.add(new State.Heard(relay.entity().id(), List.copyOf(names)));
        });
        List<State.Count> counts = new ArrayList<>();
        counters.forEach((counter, count) -> counts.add(new State.Count(counter.entity().id(), count[0])));
        List<State.Plugged> plugged = new ArrayList<>();
        int[] letters = {0};
        act(component -> {
            String text = component.save();
            if (text == null) return;
            if (text.length() > MAX_SAVED || letters[0] + text.length() > MAX_ALL_SAVED) {
                LOG.log(System.Logger.Level.WARNING, component.getClass().getName() + " wants to save too much, so nothing of it is kept");
                return;
            }
            letters[0] += text.length();
            plugged.add(new State.Plugged(((Component) component).entity().id(), component.getClass().getName(), text));
        });
        return new State(started, waiting.stream().map(w -> new State.Pending(w.name, w.seconds[0])).toList(),
                movers.stream().map(m -> new State.Moved(m.part.mover.entity().id(), m.told(), m.back, m.progress)).toList(),
                triggers.stream().map(t -> new State.Stepped(t.zone.entity().id(), t.sent, t.left, t.held || !t.inside.isEmpty())).toList(),
                hazards.stream().map(h -> new State.Rest(h.zone.entity().id(), h.inside.values().stream().reduce(h.rest, Math::max))).toList(),
                heard, timers.stream().map(t -> new State.Ticked(t.timer.entity().id(), t.on, t.wait, t.sent)).toList(), counts,
                portals.stream().map(p -> new State.Gate(p.from.zone.entity().id(), p.on, !p.from.inside.isEmpty())).toList(),
                switches.stream().map(s -> new State.Switched(s.effect.entity().id(), s.effect.getClass().getSimpleName(), s.on, s.heard)).toList(), plugged, glided(),
                scripts.save().stream().map(kept -> new State.Scripted(kept.entity(), kept.state())).toList(),
                new State.Scenes(showing == null ? 0 : showing.scene.entity().id(), sceneTime(), showing == null ? 0 : showing.sent, ids(next), ids(shown)), volumes.save(),
                boxes.stream().map(b -> new State.Boxed(b.box.entity().id(), b.crate.body.position.x, b.crate.body.position.y, b.crate.body.position.z, b.crate.body.velocity.y, b.crate.body.flung.x, b.crate.body.flung.z, b.returns)).toList(), sky == null ? null : sky.save());
    }

    private static List<Integer> ids(Collection<Cutscene> scenes) {
        return scenes.stream().map(scene -> scene.entity().id()).toList();
    }

    private List<State.Glided> glided() {
        List<State.Glided> glided = new ArrayList<>();
        for (Moving m : movers) {
            for (boolean turns : new boolean[] {false, true}) {
                Slide g = turns ? m.spin : m.shift;
                if (!g.next.isEmpty()) {
                    // Nobody waits for it when the match goes on: it begins there.
                    Slide then = new Slide();
                    then.set(g);
                    then.start(g.next.getLast().to(), g.next.getLast().seconds());
                    g = then;
                }
                if (g.progress == 1 && g.to.lengthSquared() == 0) continue;
                glided.add(new State.Glided(m.part.mover.entity().id(), turns, g.from.x, g.from.y, g.from.z, g.to.x, g.to.y, g.to.z, g.seconds, g.progress));
            }
        }
        return glided;
    }

    /**
     * Goes on from there. Only before the first tick, and with nobody inside. The file may have been edited: what does not fit is
     * ignored, and numbers are brought to what the level could have reached.
     */
    public void restore(State state) {
        started = state.started;
        for (State.Pending w : some(state.waiting)) {
            if (w.name != null && waiting.size() < MAX_WAITING) waiting.add(new Waiting(w.name, new float[] {limit(w.seconds, Float.MAX_VALUE)}));
        }
        Map<Integer, State.Moved> moved = by(state.movers, State.Moved::entity);
        for (Moving m : movers) {
            State.Moved was = moved.get(m.part.mover.entity().id());
            if (was == null) continue;
            m.active = was.active;
            m.back = was.back;
            m.progress = limit(was.progress, 1);
        }
        for (State.Glided was : some(state.glided)) {
            Moving m = movers.stream().filter(each -> each.part.mover.entity().id() == was.entity).findFirst().orElse(null);
            if (m == null) continue;
            Slide g = was.turns ? m.spin : m.shift;
            g.from.set(reach(was.fromX), reach(was.fromY), reach(was.fromZ));
            g.to.set(reach(was.toX), reach(was.toY), reach(was.toZ));
            g.seconds = Math.max(0.05f, limit(was.seconds, 3600));
            g.progress = limit(was.progress, 1);
            g.told = true;
        }
        for (Moving m : movers) {
            m.part.goes = m.active;
            m.part.put(m.part.way(m.progress).add(m.shift.now()), m.part.turned(m.progress) + m.spin.now().x);
            m.part.tell(m.shift, m.spin, tick, m.rests());
        }
        scripts.restore(some(state.scripts).stream().filter(was -> was.state != null).map(was -> new Scripts.Kept(was.entity, was.state)).toList());
        MovingPart.settle(movers.stream().map(m -> m.part).toList());
        volumes.restore(some(state.volumes));
        volumes.follow();
        Map<Integer, State.Boxed> boxed = by(state.boxes, State.Boxed::entity);
        // First away with all of them, because one may be now where another one was.
        for (PushedBox box : boxes) box.crate.put(box.home.x, -10_000 - 100 * box.id, box.home.z);
        for (PushedBox box : boxes) {
            State.Boxed was = boxed.get(box.box.entity().id());
            Vector3f to = was == null ? box.home : new Vector3f(reach(was.x), reach(was.y), reach(was.z));
            // Of a file that somebody changed, one inside of a wall goes home.
            if (was != null && !world.vacant(box.crate, to)) to = box.home;
            box.returns = was != null && was.returns;
            box.crate.body.velocity.set(0, was == null ? 0 : Math.clamp(reach(was.fall), -50, 50), 0);
            if (was != null) box.crate.body.flung.set(Math.clamp(reach(was.flungX), -LevelVolumes.MAX_PUSH, LevelVolumes.MAX_PUSH), 0, Math.clamp(reach(was.flungZ), -LevelVolumes.MAX_PUSH, LevelVolumes.MAX_PUSH));
            box.crate.put(to.x, to.y, to.z);
        }
        Map<Integer, State.Stepped> stepped = by(state.triggers, State.Stepped::entity);
        for (Watched<Trigger> t : triggers) {
            State.Stepped was = stepped.get(t.zone.entity().id());
            if (was == null) continue;
            t.sent = was.sent;
            t.left = was.left;
            t.held = was.held;
        }
        Map<Integer, State.Rest> rests = by(state.hazards, State.Rest::entity);
        for (Watched<Hazard> h : hazards) {
            State.Rest was = rests.get(h.zone.entity().id());
            if (was != null) h.rest = limit(was.seconds, every(h.zone));
        }
        Map<Integer, State.Heard> heard = by(state.relays, State.Heard::entity);
        relays.forEach((relay, names) -> {
            State.Heard was = heard.get(relay.entity().id());
            if (was == null) return;
            names.addAll(some(was.names));
            names.retainAll(relay.hears());
        });
        Map<Integer, State.Ticked> ticked = by(state.timers, State.Ticked::entity);
        for (Ticking t : timers) {
            State.Ticked was = ticked.get(t.timer.entity().id());
            if (was == null) continue;
            t.on = was.on;
            t.wait = limit(was.left, t.every());
            t.sent = Math.max(0, was.sent);
        }
        Map<Integer, State.Count> counts = by(state.counters, State.Count::entity);
        counters.forEach((counter, count) -> {
            State.Count was = counts.get(counter.entity().id());
            if (was != null) count[0] = Math.clamp(was.heard, 0, Math.max(0, counter.count - 1));
        });
        Map<Integer, State.Gate> open = by(state.portals, State.Gate::entity);
        for (Portal p : portals) {
            State.Gate was = open.get(p.from.zone.entity().id());
            if (was == null) continue;
            p.on = was.on;
            p.from.held = was.held;
        }
        Map<String, State.Switched> on = by(state.switches, was -> was.type + was.entity);
        for (Switch s : switches) {
            State.Switched was = on.get(s.effect.getClass().getSimpleName() + s.effect.entity().id());
            if (was == null) continue;
            s.on = was.on;
            s.heard = Math.max(0, was.heard);
        }
        if (state.scenes != null) restore(state.scenes);
        if (sky != null && state.sky != null) sky.restore(state.sky);
        List<State.Plugged> plugged = new ArrayList<>(some(state.plugins));
        act(component -> {
            int entity = ((Component) component).entity().id();
            State.Plugged was = plugged.stream().filter(p -> p.entity == entity && component.getClass().getName().equals(p.type)).findFirst().orElse(null);
            // An entity may have two of the same type, and then each one takes its own.
            if (plugged.remove(was) && was.text != null && was.text.length() <= MAX_SAVED) component.restore(was.text);
        });
    }

    private void restore(State.Scenes was) {
        Map<Integer, Cutscene> scenes = new HashMap<>();
        for (Cutscene scene : cutscenes) scenes.put(scene.entity().id(), scene);
        for (int id : some(was.shown)) if (scenes.get(id) instanceof Cutscene scene) shown.add(scene);
        if (scenes.get(was.on) instanceof Cutscene scene) {
            showing = new Showing(scene);
            showing.time = limit(was.time, showing.length);
            showing.sent = Math.clamp(was.sent, 0, showing.signals.size());
        }
        for (int id : some(was.next)) if (id != was.on && scenes.get(id) instanceof Cutscene scene && !next.contains(scene)) next.add(scene);
        shown.addAll(next);
        if (showing != null) shown.add(showing.scene);
        else begin();
    }

    /** Someone who comes back to a level that goes on, maybe to the teleporter where they had just arrived. */
    public void arrive(Body body) {
        for (Portal p : portals) if (p.from.held && p.from.holds(body)) p.from.inside.put(body, 0f);
    }

    private static float reach(float value) {
        return Float.isNaN(value) ? 0 : Math.clamp(value, -10_000, 10_000);
    }

    private static float limit(float value, float max) {
        return Float.isNaN(value) ? 0 : Math.clamp(value, 0, max);
    }

    /** What a list of an edited file has of use. */
    private static <T> List<T> some(List<T> list) {
        return list == null ? List.of() : list.stream().limit(MAX_LIST).filter(java.util.Objects::nonNull).toList();
    }

    private static <K, T> Map<K, T> by(List<T> list, Function<T, K> key) {
        Map<K, T> found = new HashMap<>();
        for (T one : some(list)) found.put(key.apply(one), one);
        return found;
    }

    public List<EntityState> states() {
        List<EntityState> states = new ArrayList<>();
        for (Moving m : movers) states.add(m.part.state());
        for (Switch s : switches) states.add(new EntityState(s.id, LevelEffects.TYPE, s.at.x, s.at.y, s.at.z, 0, 0, s.on ? "on" : "off", s.heard, 1));
        volumes.states(states);
        for (PushedBox box : boxes) states.add(box.state());
        if (sky != null) states.add(sky.state());
        return states;
    }
}
