package dev.deritu.blockgine.logic;

import dev.deritu.blockgine.physics.Body;
import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.script.Builtin;
import dev.deritu.blockgine.script.Program;
import dev.deritu.blockgine.script.ScriptException;
import dev.deritu.blockgine.script.ScriptList;
import dev.deritu.blockgine.script.ScriptRun;
import dev.deritu.blockgine.script.Thing;
import dev.deritu.blockgine.script.Values;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.joml.Vector3f;

/** All the scripts of a level: what they ask for goes through here, checked, and none of them can take the time of the others. */
final class Scripts {
    /** Steps of all of them in one tick. Those that are left wait for the next one, with their time. */
    private static final int MAX_STEPS = 100_000;
    /** How many sounds, particles and texts there may be at once, and how many more in each tick. */
    private static final int SHOWN = 32, MORE_SHOWN = 2;
    /** The same for what changes the level. */
    private static final int DONE = 200, MORE_DONE = 10;
    /** Farther away there is no level. */
    private static final double FAR = 10_000;
    /** What {@code distance} says of somebody who is gone. */
    private static final double GONE = 1_000_000;

    /** What moves in the level, and its sky. */
    interface Movers {
        /** False when the entity has no mover. */
        boolean move(Entity entity, Vector3f shift, float seconds);

        boolean turn(Entity entity, float degrees, float seconds);

        /** Where a point that hangs from an entity is now. */
        Vector3f now(Entity entity, Vector3f point);

        /** The box of a zone as it is now. */
        Box now(Zone zone);

        /** The one of the level, or null. */
        SkyClock sky();

        /** Shows the scene of an entity. False when nobody will see it, and null when it has none. */
        Boolean play(Entity entity);
    }

    private static final class Running {
        final Script script;
        final ScriptRun run;
        final int source;
        /** The time that it still has to be told of. */
        double owed;
        boolean told;

        Running(Script script, Program program, long seed, ScriptRun.Host host) {
            this.script = script;
            run = new ScriptRun(program, seed, host);
            source = script.text.hashCode();
        }
    }

    private final Scene scene;
    private final ScriptWorld world;
    private final Movers movers;
    private final java.util.function.Consumer<String> send;
    private final List<Running> all = new ArrayList<>();
    private final List<Script> wrong = new ArrayList<>();
    private final Map<String, Entity> named = new HashMap<>();
    private int next, shown = SHOWN, done = DONE;

    Scripts(Scene scene, ScriptWorld world, long seed, Movers movers, java.util.function.Consumer<String> send) {
        this.scene = scene;
        this.world = world;
        this.movers = movers;
        this.send = send;
        List<Script> scripts = scene.all(Script.class);
        if (scripts.size() > Script.MAX) throw new IllegalArgumentException("More than " + Script.MAX + " scripts");
        if (world == null) return;
        for (Script script : scripts) {
            Program program = script.program();
            if (program == null) {
                wrong.add(script);
                continue;
            }
            Entity entity = script.entity();
            all.add(new Running(script, program, seed * 31 + entity.id(), new ScriptRun.Host() {
                @Override
                public void send(String names) {
                    Scripts.this.send.accept(names);
                }

                @Override
                public Object call(Builtin builtin, Object[] values) {
                    return Scripts.this.call(entity, builtin, values);
                }
            }));
        }
    }

    void hear(String name) {
        for (Running each : all) each.run.signal(name);
    }

    void tick(float seconds) {
        shown = Math.min(SHOWN, shown + MORE_SHOWN);
        done = Math.min(DONE, done + MORE_DONE);
        for (Script script : wrong) world.failed(script.entity(), script.mistake());
        wrong.clear();
        for (Running each : all) each.owed += seconds;
        int steps = 0;
        for (int i = 0; i < all.size() && steps < MAX_STEPS; i++) {
            Running each = all.get(next);
            next = (next + 1) % all.size();
            steps += each.run.tick(each.owed);
            each.owed = 0;
            tell(each);
        }
    }

    private void tell(Running each) {
        if (each.told || each.run.error() == null) return;
        each.told = true;
        world.failed(each.script.entity(), each.run.error());
    }

    // ---- What they ask for ----

    private Object call(Entity from, Builtin builtin, Object[] values) {
        return switch (builtin) {
            case SHOW -> {
                float seconds = values.length > 1 ? (float) between(values[1], 0.5, 60) : 4;
                String text = Values.text(values[0]);
                if (visible()) world.show(text, seconds);
                yield null;
            }
            case SOUND -> {
                String name = Values.string(values[0]);
                Vector3f at = values.length > 1 ? place(from, values[1]) : null;
                if ((values.length == 1 || at != null) && visible()) world.sound(name, at);
                yield null;
            }
            case PARTICLES -> {
                String name = Values.string(values[0]);
                Vector3f at = place(from, values[1]);
                int count = values.length > 2 ? (int) between(values[2], 1, 100) : 10;
                if (at != null && visible()) world.particles(name, at, count);
                yield null;
            }
            case SPAWN -> {
                String kind = Values.string(values[0]);
                Vector3f at = place(from, values[1]);
                act();
                yield at == null ? null : world.spawn(kind, find(from, kind), at);
            }
            case DROP -> {
                String what = Values.string(values[0]);
                Vector3f at = place(from, values[1]);
                int count = values.length > 2 ? (int) between(values[2], 1, 1000) : 1;
                act();
                yield at != null && world.drop(what, count, at);
            }
            case GIVE -> {
                if (!(values[0] instanceof Thing player) || player.kind() != Thing.Kind.PLAYER) throw ScriptException.of("This needs a player");
                String what = Values.string(values[1]);
                int count = values.length > 2 ? (int) between(values[2], 1, 1000) : 1;
                act();
                yield (double) world.give(player, what, count);
            }
            case HAS, TAKE -> {
                if (!(values[0] instanceof Thing player) || player.kind() != Thing.Kind.PLAYER) throw ScriptException.of("This needs a player");
                String what = Values.string(values[1]);
                int count = values.length > 2 ? (int) between(values[2], 1, 100_000) : 1;
                if (builtin == Builtin.HAS) yield world.has(player, what, count);
                act();
                yield world.take(player, what, count);
            }
            case HEAL, HURT -> {
                Thing who = who(from, values[0]);
                float amount = (float) between(values[1], 0, 1e6);
                act();
                yield who != null && amount > 0 && (builtin == Builtin.HEAL ? world.heal(who, amount) : world.hurt(who, amount));
            }
            case MOVE -> {
                Vector3f shift = new Vector3f((float) between(values[1], -FAR, FAR), (float) between(values[2], -FAR, FAR), (float) between(values[3], -FAR, FAR));
                Entity entity = object(from, values[0]);
                if (!movers.move(entity, shift, seconds(values, 4))) throw ScriptException.of("{0} needs a Mover to be moved by a script", entity.name);
                yield null;
            }
            case TURN -> {
                Entity entity = object(from, values[0]);
                if (!movers.turn(entity, (float) between(values[1], -36_000, 36_000), seconds(values, 2))) throw ScriptException.of("{0} needs a Mover to be moved by a script", entity.name);
                yield null;
            }
            case CUTSCENE -> {
                Entity entity = object(from, values[0]);
                act();
                Boolean seen = movers.play(entity);
                if (seen == null) throw ScriptException.of("{0} has no scene to show", entity.name);
                yield seen;
            }
            case TALK -> {
                if (!(values[0] instanceof Thing player) || player.kind() != Thing.Kind.PLAYER) throw ScriptException.of("This needs a player");
                Entity entity = object(from, values[1]);
                act();
                yield world.talk(player, entity);
            }
            case HOUR, SETHOUR, WEATHER, SETWEATHER -> {
                SkyClock sky = movers.sky();
                if (sky == null) throw ScriptException.of("This level has no sky");
                if (builtin == Builtin.HOUR) yield Math.round(sky.hour() * 100) / 100.0;
                if (builtin == Builtin.WEATHER) yield sky.weather().word();
                float seconds = values.length > 1 ? (float) between(values[1], 0, SkyChange.LONGEST) : 10;
                if (builtin == Builtin.SETHOUR) {
                    sky.hour((float) between(values[0], 0, 24), seconds);
                } else {
                    Weather to = Weather.of(Values.string(values[0]));
                    if (to == null) throw ScriptException.of("There is no weather like that. It is one of these: {0}", String.join(", ", Weather.NAMES));
                    sky.weather(to, seconds);
                }
                yield null;
            }
            case TASK -> (double) world.task(Values.string(values[0]));
            case STARTTASK, NEXTTASK, ENDTASK -> {
                String name = Values.string(values[0]);
                act();
                yield builtin == Builtin.STARTTASK ? world.startTask(name) : builtin == Builtin.NEXTTASK ? world.nextTask(name) : world.endTask(name);
            }
            case TEAM -> {
                Thing who = who(from, values[0]);
                yield who == null ? 0.0 : (double) world.team(who);
            }
            case POINTS -> (double) world.points((int) between(values[0], 1, 100));
            case SCORE -> {
                int team = (int) between(values[0], 1, 100), points = (int) between(values[1], -1000, 1000);
                act();
                world.score(team, points);
                yield null;
            }
            case POSITION -> {
                Vector3f at = place(from, values[0]);
                yield at == null ? null : ScriptList.of(List.of((double) at.x, (double) at.y, (double) at.z));
            }
            case DISTANCE -> {
                Vector3f a = place(from, values[0]), b = place(from, values[1]);
                yield a == null || b == null ? GONE : (double) a.distance(b);
            }
            case HEALTH -> {
                Thing who = who(from, values[0]);
                yield who == null ? 0.0 : (double) Math.max(0, world.health(who));
            }
            case ALIVE -> {
                Thing who = who(from, values[0]);
                yield who != null && world.health(who) > 0;
            }
            case PLAYERS, ENEMIES -> {
                List<Thing> found = builtin == Builtin.PLAYERS ? world.players() : world.enemies();
                if (values.length == 0) yield ScriptList.of(found.stream().limit(ScriptList.MAX).toList());
                Entity entity = object(from, values[0]);
                List<Box> boxes = new ArrayList<>();
                for (Zone zone : entity.components().stream().filter(Zone.class::isInstance).map(Zone.class::cast).toList()) boxes.add(movers.now(zone));
                Box area = world.area(entity);
                if (area != null) boxes.add(area);
                if (boxes.isEmpty()) throw ScriptException.of("{0} is no area. A Trigger or a room is one", entity.name);
                yield ScriptList.of(found.stream().filter(thing -> {
                    Body body = world.body(thing);
                    return body != null && boxes.stream().anyMatch(box -> box.overlaps(body.box()));
                }).limit(ScriptList.MAX).toList());
            }
            default -> throw new IllegalStateException(builtin.name());
        };
    }

    /** What is only seen or heard may be left out, so that a flood of it does not reach the network. */
    private boolean visible() {
        return shown > 0 && shown-- > 0;
    }

    private void act() {
        if (done == 0) throw ScriptException.of("Too many things at the same time");
        done--;
    }

    private static float seconds(Object[] values, int at) {
        return values.length > at ? (float) between(values[at], 0, 3600) : 1;
    }

    private static double between(Object value, double least, double most) {
        double number = Values.number(value);
        if (number < least || number > most) throw ScriptException.of("This number goes from {0} to {1}", Values.text(least), Values.text(most));
        return number;
    }

    /** The entity that a text calls, or null. The same name always gives the same one, because a level has no new ones. */
    private Entity find(Entity from, String name) {
        String key = from.id() + " " + name;
        if (named.containsKey(key)) return named.get(key);
        // A script may ask for any number of names that are not there.
        if (named.size() == 1000) named.clear();
        Entity found = Teleporter.find(from, name, false);
        named.put(key, found);
        return found;
    }

    private Entity object(Entity from, Object value) {
        String name = Values.string(value);
        Entity found = find(from, name);
        if (found == null) throw ScriptException.of("There is no object called {0}", name.length() > 60 ? name.substring(0, 60) : name);
        return found;
    }

    private Thing who(Entity from, Object value) {
        if (value == null) return null;
        if (value instanceof Thing thing) return thing;
        if (!(value instanceof String)) throw ScriptException.of("This needs a player or an enemy");
        Entity entity = object(from, value);
        return world.enemy(entity);
    }

    /** A list with three numbers, somebody, or the name of an object. Null when they are gone. */
    private Vector3f place(Entity from, Object value) {
        Vector3f at = switch (value) {
            case null -> null;
            case Thing thing -> body(thing);
            case String name -> {
                Entity entity = object(from, name);
                Thing enemy = world.enemy(entity);
                yield enemy != null ? body(enemy) : movers.now(entity, entity.worldMatrix().getTranslation(new Vector3f()));
            }
            case ScriptList list when list.size() == 3 -> new Vector3f((float) between(list.get(0), -FAR, FAR), (float) between(list.get(1), -FAR, FAR), (float) between(list.get(2), -FAR, FAR));
            default -> throw ScriptException.of("This needs a place: three numbers in a list, somebody, or the name of an object");
        };
        return at != null && at.isFinite() ? at : null;
    }

    private Vector3f body(Thing thing) {
        Body body = world.body(thing);
        return body == null ? null : new Vector3f(body.position);
    }

    // ---- A level that goes on ----

    record Kept(int entity, ScriptRun.State state) {}

    List<Kept> save() {
        return all.stream().map(each -> new Kept(each.script.entity().id(), each.run.save(each.source))).toList();
    }

    void restore(List<Kept> kept) {
        Map<Integer, ScriptRun.State> states = new HashMap<>();
        for (Kept each : kept) states.put(each.entity, each.state);
        for (Running each : all) each.run.restore(states.get(each.script.entity().id()), each.source);
    }
}
