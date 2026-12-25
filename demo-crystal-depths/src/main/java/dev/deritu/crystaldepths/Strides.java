package dev.deritu.crystaldepths;

import dev.deritu.blockgine.physics.Body;
import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.physics.PhysicsWorld;
import dev.deritu.blockgine.physics.Volume;
import java.util.List;
import org.joml.Vector3f;

/**
 * Takes one body where a {@link Gait} lets it go. {@link Ways} found the way with the same physics, and here nothing goes over an edge, into lava or into a
 * water that is not for it, unless the way says that it comes out well. It only sets how fast the body goes: the world moves it.
 */
final class Strides {
    /** What it did in this tick, for its animation. */
    enum Does { WAITS, WALKS, LEAPS, CLIMBS, SWIMS }

    /** Seconds in which a jump is seen coming, and those in which whoever has just landed only gets up. */
    static final float READY = 0.35f, LANDS = 0.25f;
    /** Seconds between two looks at the way, without any way before it goes back to its place, that it waits for a place where somebody stands, and until it tries again what went wrong. */
    private static final float LOOK = 0.25f, PATIENCE = 3, QUEUES = 1.5f, AGAIN = 1;
    /** Metres that it looks ahead, that the floor there may be lower, and that it has to be more than the rounding of the numbers. */
    private static final float AHEAD = 0.2f, LOWER = 0.7f, BIT = 0.01f;
    private static final int POINTS = 6000;

    final Gait gait;
    private final Ways ways;
    private final PhysicsWorld world;
    private final Body body;
    /** Where it was put, where it goes back to, and the way there while it needs one. */
    private final Vector3f home;
    private Ways.Trail back;
    /** Radians. */
    float yaw;
    private Vector3f step;
    private float look, lost, queued, wait;
    /** The one that it is about to do or in the middle of, the seconds until it goes, the ticks since then, and from where. */
    private Ways.Hop hop;
    private float ready;
    private int ticks;
    private boolean begins;
    private final Vector3f from = new Vector3f();
    /** What it stands on and what it goes to, which may move. */
    private PhysicsWorld.Collider floor, end;
    /** The last dry place, for who does not like water. */
    private final Vector3f dry = new Vector3f();

    Strides(PhysicsWorld world, Ways ways, Body body) {
        this.world = world;
        this.ways = ways;
        this.body = body;
        gait = ways.gait;
        gait.give(body);
        home = new Vector3f(body.position);
        dry.set(home);
    }

    /** Whether it is about to jump or in the air: nothing else counts until it lands. */
    boolean busy() {
        return hop != null;
    }

    /** The place to go on from after a save: nobody comes back over a hole. */
    Vector3f safe() {
        return hop != null && ready <= 0 ? from : body.position;
    }

    /** It was pushed, or it fell: whatever it was doing is over. */
    void stop() {
        if (hop == null) return;
        hop = null;
        step = null;
        look = 0;
        body.scales = false;
        body.passes = false;
    }

    /** Where it goes back to, when that is not where it began. */
    void home(Vector3f place) {
        home.set(place);
    }

    /** Whether it has been without any way for a while. */
    boolean lost() {
        return lost > QUEUES;
    }

    /** It was taken somewhere else at once. */
    void moved() {
        stop();
        step = null;
        lost = look = wait = 0;
        dry.set(body.position);
    }

    Ways ways() {
        return ways;
    }

    /** Whether a jump began in this tick. */
    boolean begins() {
        return hop != null && begins;
    }

    /** Goes on with its jump. Only while it is {@link #busy}. */
    Does hop(float seconds) {
        Vector3f to = hop.to();
        yaw = angle(to);
        begins = false;
        if (ready > 0) {
            body.velocity.x = body.velocity.z = 0;
            if ((ready -= seconds) > 0) return Does.LEAPS;
            // Whatever moves may not be there when it lands.
            if (floor != null && world.moves(floor) || end != null && world.moves(end) || !body.onGround && !body.swims || !ways.goes(hop, body.position)) {
                stop();
                wait = AGAIN;
                return Does.WAITS;
            }
            body.velocity.y = hop.up;
            body.passes = true;
            body.scales = hop.wall;
        }
        if (++ticks > 1 && ways.arrived(hop, body) || ticks > (hop.wall ? 210 : 90) || ticks > 3 && body.onGround && Math.abs(body.position.y - to.y) > 0.4f && Math.abs(body.position.y - from.y) > 0.4f) {
            body.velocity.x = body.velocity.z = 0;
            stop();
            wait = LANDS;
            return Does.WAITS;
        }
        ways.steer(body, to);
        // It came down on the wrong side.
        if (hop.up > 0 && ticks > 5 && body.onGround && !safe((float) Math.sin(yaw) * AHEAD, (float) Math.cos(yaw) * AHEAD)) {
            stop();
            return stays(to);
        }
        return hop.wall ? Does.CLIMBS : Does.LEAPS;
    }

    /** Whether it holds on to a ladder or falls: no moment to begin anything else. */
    boolean hangs() {
        return !body.onGround && !body.swims;
    }

    private PhysicsWorld.Collider under(Vector3f place) {
        return world.touching(Box.centered(place.x, place.y - 0.05f, place.z, body.width, 0.04f, body.width));
    }

    /**
     * One tick towards somebody. {@code trail} leads to them, {@code to} is where they are and {@code others} are those that could be in the way.
     * Without any way it goes as near as it can, waits, and after a while goes back to where it came from.
     */
    Does go(Ways.Trail trail, Vector3f to, float speed, float seconds, List<Body> others) {
        body.depth = Float.NaN;
        body.passes = false;
        if (body.onGround && !body.wet) dry.set(body.position);
        trail.follow(to);
        if (dives(to)) return swim(to, speed);
        if (body.wet && gait.water() == Gait.Water.AVOIDS) return walk(dry, speed);
        boolean found = look(trail, seconds);
        if (trail.known()) lost = found ? 0 : lost + seconds;
        if ((wait -= seconds) > 0) return stays(to);
        if (!found && body.blocked) {
            wait = AGAIN;
            return stays(to);
        }
        if (!found) return lost > PATIENCE ? back(speed, seconds, others) : near(to) ? stays(to) : walk(to, speed);
        back = null;
        return follow(trail, to, speed, seconds, others);
    }

    private boolean look(Ways.Trail trail, float seconds) {
        if ((look -= seconds) > 0 && step != null && trail.hop == null && far(step) > 0.15f) return true;
        if (look > 0 && step == null) return false;
        look = LOOK;
        step = trail.from(body.position);
        return step != null;
    }

    private Does follow(Ways.Trail trail, Vector3f to, float speed, float seconds, List<Body> others) {
        // The last steps, inside the same cell, are straight.
        if (trail.there || far(step) < 0.05f && trail.hop == null) return near(to) ? stays(to) : walk(to, speed);
        if (trail.hop != null) return begin(trail, speed, seconds, others);
        if (queues(others) && (queued += seconds) < 4 * QUEUES) return stays(to);
        if (step.y < body.position.y + 1) queued = 0;
        // Where only one fits, the first of them goes through the others.
        body.passes = trail.narrow && first(others);
        return walk(step, speed);
    }

    /** Somebody is on the ladder just over it. */
    private boolean queues(List<Body> others) {
        if (step.y < body.position.y + 1 || hangs() || body.swims) return false;
        for (Body other : others) {
            float up = other.position.y - body.position.y;
            if (other != body && up > 0.2f && up < body.height + 0.5f && !other.onGround && !other.swims && near(other, body.position, other.width)) return true;
        }
        return false;
    }

    private boolean first(List<Body> others) {
        float mine = far(step);
        if (mine > 1.5f) return false;
        for (Body other : others) if (other != body && near(other, step, mine) && Math.abs(other.position.y - body.position.y) < 1) return false;
        return true;
    }

    private static boolean near(Body body, Vector3f place, float metres) {
        return Math.hypot(body.position.x - place.x, body.position.z - place.z) < metres;
    }

    private Does begin(Ways.Trail trail, float speed, float seconds, List<Body> others) {
        Ways.Hop next = trail.hop;
        Vector3f to = next.to();
        if (hangs()) return walk(step, speed);
        body.passes = first(others);
        // One after another, but whoever stays there for ever is no reason to wait for ever.
        for (Body other : others) if (other != body && Math.abs(other.position.y - to.y) < 1 && near(other, to, (other.width + body.width) * 0.4f) && (queued += seconds) < QUEUES) return stays(to);
        if (!ways.goes(next, body.position)) {
            // From the very place where it was tried.
            if (far(step) > 0.05f && (queued += seconds) < 2 * QUEUES) return walk(step, Math.min(speed, 1.5f));
            queued = 0;
            ways.forget(next);
            trail.again();
            wait = AGAIN;
            return stays(to);
        }
        queued = 0;
        hop = next;
        ready = next.wall ? 0.01f : READY;
        ticks = 0;
        from.set(body.position);
        floor = under(body.position);
        end = under(to);
        Does does = hop(seconds);
        begins = true;
        return does;
    }

    /** To the place where it was before it saw anybody. */
    private Does back(float speed, float seconds, List<Body> others) {
        if (near(home) && Math.abs(home.y - body.position.y) < 1) return stays(null);
        if (back == null) back = ways.trail(POINTS);
        back.follow(home);
        // It does not run from anybody.
        step = back.from(body.position);
        Does does = step == null ? stays(null) : follow(back, home, speed * 0.7f, seconds, others);
        step = null;
        return does;
    }

    /** With nobody to go for: back to its place, once it has been a while. */
    Does rest(float speed, float seconds, List<Body> others) {
        body.depth = Float.NaN;
        body.passes = false;
        lost += seconds;
        if ((wait -= seconds) > 0 || lost < PATIENCE) return stays(null);
        return back(speed, seconds, others);
    }

    /** Stays where it is, looking at somebody. */
    Does stays(Vector3f to) {
        if (to != null && far(to) > 0.1f) yaw = angle(to);
        body.velocity.x = body.velocity.z = 0;
        return body.swims ? Does.SWIMS : hangs() && world.in(Volume.Kind.LADDER, body.box()) ? Does.CLIMBS : Does.WAITS;
    }

    /** Stays next to somebody, as deep as they are. */
    Does stays(Vector3f to, Body who) {
        body.depth = gait.water() == Gait.Water.SWIMS && who.wet ? who.position.y : Float.NaN;
        return stays(to);
    }

    /** Goes away from somebody, but not over an edge. */
    Does away(Vector3f from, float speed) {
        Vector3f p = body.position;
        float x = p.x - from.x, z = p.z - from.z, far = Math.max(0.01f, (float) Math.hypot(x, z));
        return walk(new Vector3f(p.x + x / far, p.y, p.z + z / far), speed);
    }

    private Does walk(Vector3f to, float speed) {
        yaw = angle(to);
        float x = (float) Math.sin(yaw), z = (float) Math.cos(yaw);
        // The slower the water, the more it swims.
        float swims = body.swims && gait.water() == Gait.Water.SWIMS ? 1 / PhysicsWorld.IN_WATER : 1, most = Math.min(speed * swims, Math.max(0.5f, far(to) * DepthsSession.TICK_RATE));
        body.velocity.x = x * most;
        body.velocity.z = z * most;
        float ahead = most / DepthsSession.TICK_RATE + 0.02f;
        if (!safe(x * ahead, z * ahead)) return stays(null);
        return body.swims ? Does.SWIMS : hangs() && world.in(Volume.Kind.LADDER, body.box()) ? Does.CLIMBS : Does.WALKS;
    }

    /** Whether there is something to stand on that way, or a ladder or a water where it may go. */
    private boolean safe(float x, float z) {
        if (hangs() || body.burning) return true;
        // Along a wall it slides, and there may be no floor there either.
        if (fits(x, z)) return floor(x, z);
        boolean along = fits(x, 0), across = fits(0, z);
        return (along || across) && (!along || floor(x, 0)) && (!across || floor(0, z));
    }

    private boolean fits(float x, float z) {
        Box there = body.box().move(x, 0, z);
        return world.free(there) || world.free(there.move(0, PhysicsWorld.STEP_HEIGHT, 0));
    }

    private boolean floor(float x, float z) {
        Box box = body.box().move(x, 0, z), low = new Box(box.minX() + BIT, box.minY() - LOWER, box.minZ() + BIT, box.maxX() - BIT, box.minY() - 0.02f, box.maxZ() - BIT, box.yaw(), box.lean());
        // Nobody steps on what goes away, but whoever is already on it walks there.
        if (world.holds(low) || !world.free(low) && !world.holds(body.box().move(0, -LOWER, 0))) return !world.in(Volume.Kind.LAVA, box) && (body.wet || gait.water() != Gait.Water.AVOIDS || !world.in(Volume.Kind.WATER, box));
        if (world.in(Volume.Kind.LAVA, low)) return false;
        return world.in(Volume.Kind.WATER, low) && gait.water().ordinal() < Gait.Water.SINKS.ordinal() || body.ladders && world.in(Volume.Kind.LADDER, low);
    }

    /** Whether it can go straight at somebody who is in the same water. */
    private boolean dives(Vector3f to) {
        if (gait.water() != Gait.Water.SWIMS || !body.wet || world.liquid(to.x, to.y + 0.1f, to.z) == null) return false;
        Vector3f p = body.position;
        float x = to.x - p.x, y = to.y - p.y, z = to.z - p.z;
        int parts = Math.max(1, (int) Math.ceil(Math.sqrt(x * x + y * y + z * z) / 0.4));
        if (parts > 40) return false;
        for (int i = 1; i <= parts; i++) {
            float share = (float) i / parts;
            // Next to the walls and the floor there is a bit less room than for the one who is there.
            if (!world.free(Box.centered(p.x + x * share, p.y + y * share + 0.05f, p.z + z * share, body.width * 0.8f, body.height * 0.5f, body.width * 0.8f))) return i == parts;
            if (world.liquid(p.x + x * share, p.y + y * share + 0.1f, p.z + z * share) == null) return false;
        }
        return true;
    }

    private Does swim(Vector3f to, float speed) {
        step = null;
        lost = look = 0;
        body.depth = to.y;
        if (near(to)) return stays(to);
        yaw = angle(to);
        body.velocity.x = (float) Math.sin(yaw) * speed / PhysicsWorld.IN_WATER;
        body.velocity.z = (float) Math.cos(yaw) * speed / PhysicsWorld.IN_WATER;
        return Does.SWIMS;
    }

    private float far(Vector3f to) {
        return (float) Math.hypot(to.x - body.position.x, to.z - body.position.z);
    }

    /** So near that turning to it would be trembling. */
    private boolean near(Vector3f to) {
        return far(to) < 0.3f;
    }

    private float angle(Vector3f to) {
        return far(to) < 0.02f ? yaw : (float) Math.atan2(to.x - body.position.x, to.z - body.position.z);
    }
}
