package dev.deritu.blockgine.physics;

import dev.deritu.blockgine.core.LongMap;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.IdentityHashMap;
import java.util.Collections;
import java.util.Set;
import java.util.function.Consumer;
import org.joml.Vector3f;

/**
 * Boxes, gravity, sliding along walls, steps, ramps, triggers and ray casts. Same input, same result: the network prediction relies on it.
 *
 * <p>A body stands on a box that leans with the edge of its base that is highest there, and walks up and down as fast as on the floor
 * where it is not steeper than {@link #STEEPEST}. It slides down from the others. Nothing of that depends on what happened in the move
 * before, because a client that corrects itself only knows where the body is and how fast it falls.
 */
public final class PhysicsWorld {
    public static final float GRAVITY = -25, STEP_HEIGHT = 0.35f;
    /** The steepest ramp to walk on, in degrees. */
    public static final float STEEPEST = 45;
    /** How much the face of such a ramp looks up, with half a degree for the rounding, and how much it rises in each metre. */
    static final double FLATTEST = 0.70091;
    private static final double CLIMB = 1.01762;
    /** Nobody slides faster than this, in metres per second. */
    private static final float SLIDE = 12;
    /** No body crosses more than this per sub-step, so fast ones cannot jump through a wall. */
    private static final float MAX_MOVE = 0.4f;
    private static final float SKIN = 0.001f;
    /** Metres along each side of a place of the index, and the most of them that a box may be in. */
    private static final int PLACE = 4, MAX_PLACES = 4096;

    public static final class Collider {
        /** Change it through {@link PhysicsWorld#push} if bodies may be near. */
        public Box box;
        public boolean enabled = true;
        /** How high bodies walk up on it. */
        private final float step;
        /** The place in the order in which they were added: the first one in the way is the one that counts. */
        private final int order;
        /** What it is of, if somebody can push it. */
        private Crate crate;
        /** The step of the world in which something took it elsewhere. */
        private int moved = Integer.MIN_VALUE / 2;

        private Collider(Box box, float step, int order) {
            this.box = box;
            this.step = step;
            this.order = order;
        }
    }

    private static final class Trigger {
        final Box box;
        final Consumer<Body> entered;
        final Set<Body> inside = new HashSet<>();

        Trigger(Box box, Consumer<Body> entered) {
            this.box = box;
            this.entered = entered;
        }
    }

    public record Hit(float distance, Vector3f point, Vector3f normal, Collider collider) {}

    /** Those that may move, and those that are too large for the index. */
    private final List<Collider> colliders = new ArrayList<>();
    /** The others by their place on the floor plane, so that thousands of them cost little. */
    private final LongMap<List<Collider>> index = new LongMap<>();
    private int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE, added;
    private final List<Body> bodies = new ArrayList<>();
    private final List<Trigger> triggers = new ArrayList<>();
    /** How many boxes lean. Without any, nothing looks for ramps. */
    private int leaning;
    private final Lean.Top top = new Lean.Top();
    /** What {@link #climb} could not go up on, when it says no. */
    private Collider stopper;
    private final List<Volume> volumes = new ArrayList<>();
    private final List<Crate> crates = new ArrayList<>();
    /** Always the same order for the same places, so that a level that was saved goes on as it was. */
    private static final java.util.Comparator<Crate> LOWEST = java.util.Comparator.<Crate>comparingDouble(crate -> crate.body.position.y).thenComparingInt(crate -> crate.collider.order);
    /** Bodies that are in no list of this world but stop a crate: the players, where they are known. */
    public final List<Body> crowd = new ArrayList<>();

    public Collider addStatic(Box box) {
        Collider collider = new Collider(box, STEP_HEIGHT, added++);
        colliders.add(collider);
        if (box.lean() != null) leaning++;
        return collider;
    }

    /** One whose {@link Collider#box} never changes. The world may have a great many of these. Bodies walk up on it when it is not higher than {@code step}. */
    public Collider addFixed(Box box, float step) {
        Collider collider = new Collider(box, step, added++);
        if (box.lean() != null) leaning++;
        int[] places = places(box);
        if ((long) (places[2] - places[0] + 1) * (places[3] - places[1] + 1) > MAX_PLACES) {
            colliders.add(collider);
            return collider;
        }
        for (int x = places[0]; x <= places[2]; x++) for (int z = places[1]; z <= places[3]; z++) {
            List<Collider> here = index.get(LongMap.key(x, z));
            if (here == null) index.put(LongMap.key(x, z), here = new ArrayList<>(4));
            here.add(collider);
        }
        minX = Math.min(minX, places[0]);
        minZ = Math.min(minZ, places[1]);
        maxX = Math.max(maxX, places[2]);
        maxZ = Math.max(maxZ, places[3]);
        return collider;
    }

    public void removeStatic(Collider collider) {
        if (collider.box.lean() != null) leaning--;
        if (colliders.remove(collider)) return;
        int[] places = places(collider.box);
        for (int x = places[0]; x <= places[2]; x++) for (int z = places[1]; z <= places[3]; z++) {
            List<Collider> here = index.get(LongMap.key(x, z));
            if (here != null) here.remove(collider);
        }
    }

    /** The first and the last place that a box touches, along X and Z. */
    private static int[] places(Box box) {
        float x = (box.maxX() - box.minX()) / 2, z = (box.maxZ() - box.minZ()) / 2;
        // A turned one is inside its circle.
        if (box.yaw() != 0) x = z = (float) Math.hypot(x, z);
        // A bit more on each side forgives the rounding.
        return new int[] {floor(box.centerX() - x - 0.1f), floor(box.centerZ() - z - 0.1f), floor(box.centerX() + x + 0.1f), floor(box.centerZ() + z + 0.1f)};
    }

    private static int floor(float at) {
        return (int) Math.floor(at / PLACE);
    }

    public void add(Body body) {
        bodies.add(body);
    }

    public void remove(Body body) {
        bodies.remove(body);
        for (Trigger trigger : triggers) trigger.inside.remove(body);
    }

    /** From now on it counts for every body that moves. */
    public void add(Volume volume) {
        volumes.add(volume);
    }

    /** A box that can be pushed, with its place in the middle of its base. */
    public Crate addCrate(float x, float y, float z, float width, float height, float speed) {
        Body body = new Body(width, height);
        body.solid = false;
        body.manual = true;
        body.position.set(x, y, z);
        Collider collider = addStatic(body.box());
        body.own = collider;
        Crate crate = new Crate(body, speed, collider);
        collider.crate = crate;
        crates.add(crate);
        return crate;
    }

    /** Calls {@code entered} once each time a body goes in. */
    public void addTrigger(Box box, Consumer<Body> entered) {
        triggers.add(new Trigger(box, entered));
    }

    public void step(float seconds) {
        steps++;
        for (Body body : bodies) if (!body.manual) move(body, seconds);
        if (!crates.isEmpty()) fall(seconds);
        separate();
        for (Trigger trigger : List.copyOf(triggers)) {
            for (Body body : List.copyOf(bodies)) {
                if (!trigger.box.overlaps(body.box())) trigger.inside.remove(body);
                else if (trigger.inside.add(body)) trigger.entered.accept(body);
            }
        }
    }

    /** Moves one body by its velocity. Clients use it alone to predict their own character. */
    public void move(Body body, float seconds) {
        if (!volumes.isEmpty() && !body.dry || !crates.isEmpty() || body.flung.x != 0 || body.flung.z != 0 || body.scales) {
            carried(body, seconds);
            return;
        }
        if (body.gravity) body.velocity.y += GRAVITY * body.weight * seconds;
        body.onGround = false;
        body.blocked = false;
        float dx = body.velocity.x * seconds, dy = body.velocity.y * seconds, dz = body.velocity.z * seconds;
        travel(body, dx, dy, dz);
    }

    private void travel(Body body, float dx, float dy, float dz) {
        float longest = Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz)));
        int steps = Math.clamp((long) Math.ceil(longest / MAX_MOVE), 1, 1000);
        for (int i = 0; i < steps; i++) {
            moveY(body, dy / steps);
            moveSide(body, dx / steps, 0);
            moveSide(body, 0, dz / steps);
            if (leaning > 0 && body.onGround && body.gravity && (dx != 0 || dz != 0)) follow(body, (float) Math.sqrt(dx * dx + dz * dz) / steps);
        }
    }

    /**
     * Moves solid boxes to new places, all together. Whoever stands on them travels along and whoever is beside gets pushed.
     * Returns false, and changes nothing, if somebody would end up squashed. {@code others} are bodies outside this world's list.
     */
    public boolean push(List<Collider> group, List<Box> to, Iterable<Body> others) {
        if (!crates.isEmpty()) return pushAll(group, to, others);
        // A guest does this many times in a frame, so it makes little.
        List<Body> near = new ArrayList<>(bodies.size() + 4);
        for (Body body : bodies) if (body.solid || body.manual) near.add(body);
        for (Body body : others) if (!near.contains(body)) near.add(body);
        List<Vector3f> places = new ArrayList<>(near.size());
        for (Body body : near) places.add(new Vector3f(body.position));
        Box[] from = new Box[group.size()];
        boolean[] were = new boolean[from.length];
        for (int i = 0; i < from.length; i++) {
            Collider collider = group.get(i);
            from[i] = collider.box;
            were[i] = collider.enabled;
            collider.enabled = false;
        }
        boolean free = true;
        // Whoever stands on two boxes of the group travels only once.
        Set<Body> carried = near.isEmpty() ? Set.of() : Collections.newSetFromMap(new IdentityHashMap<>(4));
        for (int i = 0; i < from.length && free; i++) {
            for (Body body : near) if (free) free = shove(body, were[i] ? from[i] : null, to.get(i), carried);
        }
        for (int i = 0; i < from.length; i++) for (Body body : near) free &= !to.get(i).overlaps(body.box());
        for (int i = 0; i < from.length; i++) {
            group.get(i).box = free ? to.get(i) : from[i];
            if (free) group.get(i).moved = steps;
            group.get(i).enabled = free || were[i];
        }
        if (!free) for (int i = 0; i < near.size(); i++) near.get(i).position.set(places.get(i));
        return free;
    }

    /** The boxes that move are switched off meanwhile. {@code from} is null if it was not solid before. */
    private boolean shove(Body body, Box from, Box to, Set<Body> carried) {
        if (to.lean() != null || from != null && from.lean() != null) return shoveLeaning(body, from, to, carried);
        Vector3f p = body.position, before = new Vector3f(p);
        Box box = body.box();
        boolean above = from != null && Math.abs(p.y - from.maxY()) < 0.02f && from.over(box);
        if (above && carried.add(body)) {
            p.y = to.maxY();
            if (overlap(body) != null) {
                // A ceiling stops it. A floor under a platform that goes down just keeps the body.
                p.y = before.y;
                if (to.maxY() > before.y) return false;
            }
            float turned = turned(from, to), cos = (float) Math.cos(turned), sin = (float) Math.sin(turned), x = p.x - from.centerX(), z = p.z - from.centerZ();
            p.x = to.centerX() + x * cos + z * sin;
            p.z = to.centerZ() - x * sin + z * cos;
            if (overlap(body) != null) p.set(before.x, p.y, before.z);
            return true;
        }
        if (!to.overlaps(box)) return true;
        float rise = to.maxY() - p.y;
        if (rise > 0 && rise <= STEP_HEIGHT) {
            p.y = to.maxY();
            if (overlap(body) == null) return true;
            p.y = before.y;
        }
        if (from == null) return false;
        if (from.yaw() != 0 || to.yaw() != 0) {
            float[] exit = to.exit(box);
            float corner = (float) Math.hypot(to.maxX() - to.minX(), to.maxZ() - to.minZ()) / 2;
            float travel = (float) Math.hypot(to.centerX() - from.centerX(), to.centerZ() - from.centerZ()) + Math.abs(turned(from, to)) * corner;
            if (Math.hypot(exit[0], exit[1]) > travel + 0.1f) return false;
            leave(p, exit);
            if (overlap(body) == null) return true;
            p.set(before);
            return false;
        }
        float dx = to.minX() - from.minX(), dz = to.minZ() - from.minZ(), half = body.width / 2 + SKIN;
        if (dx != 0) {
            p.x = dx > 0 ? to.maxX() + half : to.minX() - half;
            if (Math.abs(p.x - before.x) <= Math.abs(dx) + 0.1f && overlap(body) == null) return true;
            p.x = before.x;
        }
        if (dz != 0) {
            p.z = dz > 0 ? to.maxZ() + half : to.minZ() - half;
            if (Math.abs(p.z - before.z) <= Math.abs(dz) + 0.1f && overlap(body) == null) return true;
            p.z = before.z;
        }
        return false;
    }

    /** How much a box turned in a small step. A quarter more or less is the same box with its sides swapped. */
    private static float turned(Box from, Box to) {
        return (float) Math.IEEEremainder(to.yaw() - from.yaw(), Math.PI / 2);
    }

    private static void leave(Vector3f position, float[] exit) {
        float length = Math.max(1e-6f, (float) Math.hypot(exit[0], exit[1])), scale = (length + SKIN) / length;
        position.add(exit[0] * scale, 0, exit[1] * scale);
    }

    private void moveY(Body body, float amount) {
        if (amount == 0) return;
        body.position.y += amount;
        Collider hit = overlap(body);
        if (leaning > 0) {
            if (amount < 0) land(body, amount, hit);
            else if (hit != null) bump(body, amount);
            return;
        }
        if (hit == null) return;
        if (amount < 0) {
            body.position.y = hit.box.maxY();
            for (Collider other; (other = overlap(body)) != null; ) body.position.y = other.box.maxY();
            body.onGround = true;
        } else {
            body.position.y = hit.box.minY() - body.height - SKIN;
        }
        body.velocity.y = 0;
    }

    private void moveSide(Body body, float dx, float dz) {
        if (dx == 0 && dz == 0) return;
        float x = body.position.x, y = body.position.y, z = body.position.z;
        body.position.add(dx, 0, dz);
        Collider hit = overlap(body);
        if (hit == null) return;
        if (body.pushes) {
            // Also one that is behind the start of a ramp.
            for (int i = 0; i < crates.size(); i++) {
                Collider crate = crates.get(i).collider;
                if (crate.enabled && crate != body.own && crate.box.overlaps(body.box())) pushed(body, crate.crate, dx, dz, y);
            }
            hit = overlap(body);
            if (hit == null) return;
        }
        if (leaning > 0) {
            if (climb(body, x, y, z, (float) Math.sqrt(dx * dx + dz * dz))) return;
            hit = overlap(body);
            if (hit.box.lean() != null && stopper != null && stopper != hit) {
                // The ramp under it is not what is in the way, whichever of both was added first: it goes along the wall, and does not slide back down.
                hit = stopper;
                if (!hit.box.overlaps(body.box())) {
                    // A ceiling, which is only there further up.
                    body.position.set(x, y, z);
                    body.blocked = true;
                    return;
                }
                if (hit.box.yaw() != 0 || hit.box.lean() != null) {
                    leave(body, hit);
                    if (overlap(body) != null && !climb(body, x, y, z, (float) Math.sqrt(dx * dx + dz * dz))) body.position.set(x, y, z);
                    body.blocked = true;
                    return;
                }
            }
        }
        float rise = hit.box.maxY() - y;
        if (leaning == 0 && body.gravity && rise > 0 && rise <= hit.step && body.velocity.y <= 0) {
            body.position.y = hit.box.maxY();
            if (overlap(body) == null) return;
            body.position.y = y;
        }
        if (hit.box.yaw() != 0 || hit.box.lean() != null) {
            slide(body);
            if (overlap(body) != null) body.position.set(x, y, z);
            body.blocked = true;
            return;
        }
        float half = body.width / 2 + SKIN;
        if (dx != 0) {
            body.position.x = dx > 0 ? hit.box.minX() - half : hit.box.maxX() + half;
            body.velocity.x = 0;
        } else {
            body.position.z = dz > 0 ? hit.box.minZ() - half : hit.box.maxZ() + half;
            body.velocity.z = 0;
        }
        // Another box may be in the way of that correction: staying put is always valid. Behind a crate it may only be the ramp that both go up.
        if (overlap(body) != null && !(hit.crate != null && leaning > 0 && climb(body, x, y, z, (float) Math.sqrt(dx * dx + dz * dz)))) body.position.set(x, y, z);
        body.blocked = true;
    }

    // ---- Liquids, wind, pads and ladders ----

    /** Metres per second of who swims up or down, of what sinks, and of who climbs. */
    private static final float SWIM = 3, SINK = 1.6f, CLIMB_SPEED = 3.2f;
    /** How much of the speed along the floor is left in water and in lava. */
    public static final float IN_WATER = 0.6f;
    private static final float IN_LAVA = 0.35f;
    /** The highest edge over a liquid that who swims gets out on. */
    public static final float OUT = 0.65f;
    /** How fast bodies take the speed of a liquid and of the wind, and lose the one of a pad on the floor and in a liquid: the share left after a second is e to the minus this. */
    private static final float VISCOUS = 8, WINDY = 5;
    public static final float FRICTION = 8;

    /** The highest place of a liquid over the feet of a body, or minus infinity when it is not in any. */
    private float surface(Body body, float below, boolean lava) {
        float side = body.width / 2, x = body.position.x, y = body.position.y - below, z = body.position.z, surface = Float.NEGATIVE_INFINITY;
        for (int i = 0; i < volumes.size(); i++) {
            Volume volume = volumes.get(i);
            if (!volume.enabled || !volume.kind.liquid() || lava && volume.kind != Volume.Kind.LAVA || volume.box.maxY() <= surface) continue;
            if (volume.box.overlaps(x - side, y, z - side, x + side, y + body.height + below, z + side)) surface = volume.box.maxY();
        }
        return surface;
    }

    /** The highest place of the liquids where a body is, or minus infinity when it is in none. */
    public float surface(Body body) {
        return surface(body, 0, false);
    }

    /** Whether a box touches some volume of a kind that is on. */
    public boolean in(Volume.Kind kind, Box box) {
        for (int i = 0; i < volumes.size(); i++) {
            Volume volume = volumes.get(i);
            if (volume.kind == kind && volume.enabled && volume.box.overlaps(box)) return true;
        }
        return false;
    }

    /** The liquid at a point, or null. */
    public Volume liquid(float x, float y, float z) {
        for (int i = 0; i < volumes.size(); i++) {
            Volume volume = volumes.get(i);
            if (volume.enabled && volume.kind.liquid() && volume.box.overlaps(x, y, z, x, y, z)) return volume;
        }
        return null;
    }

    /** All that was added, for who draws it or looks for a way. Not to be changed. */
    public List<Volume> volumes() {
        return volumes;
    }

    /** Whether nothing and nobody would be in the way of a crate at another place. */
    public boolean vacant(Crate crate, Vector3f place) {
        return vacant(crate, place, 0);
    }

    /** {@code sunk} are the metres that it may be inside of something on each side. */
    public boolean vacant(Crate crate, Vector3f place, float sunk) {
        Vector3f was = new Vector3f(crate.body.position);
        crate.body.position.set(place);
        Box to = crate.body.box();
        boolean own = crate.collider.enabled;
        crate.collider.enabled = false;
        boolean vacant = overlap(to.minX() + sunk, to.minY() + sunk, to.minZ() + sunk, to.maxX() - sunk, to.maxY() - sunk, to.maxZ() - sunk, null) == null;
        crate.collider.enabled = own;
        for (int i = 0; i < bodies.size() && vacant; i++) vacant = !bodies.get(i).solid || !to.overlaps(bodies.get(i).box());
        for (int i = 0; i < crowd.size() && vacant; i++) vacant = !to.overlaps(crowd.get(i).box());
        crate.body.position.set(was);
        return vacant;
    }

    /** Whether the world has any volume of a kind, also one that is off. */
    public boolean has(Volume.Kind kind) {
        for (int i = 0; i < volumes.size(); i++) if (volumes.get(i).kind == kind) return true;
        return false;
    }

    /** The height of the feet of a body that floats where it is now, or NaN when no liquid there is so deep. Deeper water over it counts too. */
    public float floating(Body body) {
        float y = body.position.y, last = Float.NaN;
        // Water made of blocks may be several boxes, one on top of the other.
        for (int i = 0; i < 64; i++) {
            float surface = surface(body, 0, false);
            if (!(surface - body.position.y > body.draught * body.height * 0.999f) || body.position.y == last) break;
            last = body.position.y;
            body.position.y = surface - body.draught * body.height;
        }
        float found = body.position.y;
        body.position.y = y;
        return Float.isNaN(last) ? Float.NaN : found;
    }

    /**
     * {@link #move} where there is something that takes bodies along or that can be pushed. As there, all that counts comes from where the body is,
     * how fast it falls and what a pad gave it, because that is what a client knows.
     */
    private void carried(Body body, float seconds) {
        float side = body.width / 2, x = body.position.x, y = body.position.y, z = body.position.z, wishX = body.velocity.x, wishZ = body.velocity.z;
        float surface = Float.NEGATIVE_INFINITY, driftX = 0, driftZ = 0, windY = 0;
        boolean wind = false, ladder = false;
        Volume liquid = null, pad = null;
        body.harm = 0;
        body.wet = body.burning = body.swims = body.thrown = false;
        for (int i = 0; i < volumes.size() && !body.dry; i++) {
            Volume volume = volumes.get(i);
            if (!volume.enabled || !volume.box.overlaps(x - side, y, z - side, x + side, y + body.height, z + side)) continue;
            switch (volume.kind) {
                case WATER, LAVA -> {
                    body.wet |= volume.kind == Volume.Kind.WATER;
                    body.burning |= volume.kind == Volume.Kind.LAVA;
                    body.harm = Math.max(body.harm, volume.harm);
                    if (volume.box.maxY() <= surface) continue;
                    surface = volume.box.maxY();
                    liquid = volume;
                }
                case WIND -> {
                    wind = true;
                    driftX += volume.push.x;
                    driftZ += volume.push.z;
                    windY += volume.push.y;
                }
                case PAD -> pad = volume;
                case LADDER -> ladder = body.climbs && body.ladders;
            }
        }
        float slow = 1;
        ladder &= body.velocity.y <= CLIMB_SPEED;
        // How much of it is in the liquid: with 1, its weight no longer counts.
        float held = liquid == null ? 0 : Math.clamp((surface - y) / (0.4f * body.height), 0, 1);
        if (body.gravity) {
            body.velocity.y += GRAVITY * body.weight * seconds * (1 - held);
            if (wind && windY != 0 && (windY > 0 || body.velocity.y > windY)) {
                body.velocity.y -= windY > 0 ? GRAVITY * body.weight * seconds * (1 - held) : 0;
                body.velocity.y += (windY - body.velocity.y) * (1 - (float) Math.exp(-WINDY * seconds));
            }
        }
        // Down a ladder nobody falls: they slide.
        if (ladder) body.velocity.y = Math.max(body.velocity.y, -CLIMB_SPEED);
        if (liquid != null) {
            slow = 1 + ((liquid.kind == Volume.Kind.LAVA ? IN_LAVA : IN_WATER) - 1) * held;
            driftX += liquid.push.x * held;
            driftZ += liquid.push.z * held;
            if (body.gravity) {
                float rest = surface - body.draught * body.height - y;
                if (body.depth < rest + y) rest = body.depth - y;
                float want = body.dives ? -SWIM : body.draught > 1 ? -SINK : Math.clamp(rest * 3, -SWIM, SWIM);
                if (!body.dives && body.draught <= 1 && Math.abs(want) * seconds > Math.abs(rest)) want = rest / seconds;
                body.velocity.y += (want + liquid.push.y - body.velocity.y) * held * (1 - (float) Math.exp(-VISCOUS * seconds));
            }
        }
        // What flies by itself goes on.
        if (pad != null && body.gravity && body.velocity.y <= 0) {
            body.velocity.y = pad.push.y;
            body.flung.set(pad.push.x, 0, pad.push.z);
            body.thrown = true;
        }
        float dx = (wishX * slow + driftX + body.flung.x) * seconds, dy = body.velocity.y * seconds, dz = (wishZ * slow + driftZ + body.flung.z) * seconds;
        body.onGround = false;
        body.blocked = false;
        body.pushLeft = Float.MAX_VALUE;
        this.seconds = seconds;
        travel(body, dx, dy, dz);
        if (body.flung.x != 0 || body.flung.z != 0) {
            float left = body.blocked ? 0 : body.onGround || liquid != null ? (float) Math.exp(-FRICTION * seconds) : 1;
            body.flung.mul(left);
            if (Math.hypot(body.flung.x, body.flung.z) < 0.2f) body.flung.zero();
        }
        if (body.climbs && body.blocked && !body.dives && (wishX != 0 || wishZ != 0)) {
            if (ladder || body.scales) rise(body, Float.POSITIVE_INFINITY, wishX, wishZ, seconds);
            else if (!body.onGround) {
                float near = surface(body, OUT, false);
                if (!body.dry && near > Float.NEGATIVE_INFINITY && body.velocity.y <= SWIM) rise(body, near + OUT, wishX, wishZ, seconds);
            }
        }
        body.swims = liquid != null && !body.onGround && surface - body.position.y > 0.3f * body.height;
    }

    /** Of the move that goes on now, for whoever pushes something in it. */
    private float seconds;

    /** Goes up along what is in the way, when it ends below {@code most}: out of the water, or up a ladder. */
    private void rise(Body body, float most, float wishX, float wishZ, float seconds) {
        Vector3f p = body.position;
        float x = p.x, y = p.y, z = p.z, length = (float) Math.sqrt(wishX * wishX + wishZ * wishZ), top = Float.POSITIVE_INFINITY;
        if (most < Float.POSITIVE_INFINITY) {
            // Along one side at a time, as walls are touched.
            boolean found = false;
            for (int i = 0; i < 3 && !found; i++) {
                float wx = i == 2 ? 0 : wishX / length, wz = i == 1 ? 0 : wishZ / length;
                p.set(x + wx * 0.15f, y, z + wz * 0.15f);
                Collider hit = null;
                for (int k = 0; k < 8 && p.y <= most && (hit = overlap(body)) != null; k++) p.y = Math.max(p.y + Lean.TOUCH, hit.box.lean() == null ? hit.box.maxY() : hit.box.top(p.x, p.z, body.width / 2));
                found = p.y > y && p.y <= most && hit == null;
                top = p.y;
            }
            if (!found) {
                p.set(x, y, z);
                return;
            }
        }
        p.set(x, Math.min(y + CLIMB_SPEED * seconds, top + SKIN), z);
        if (overlap(body) != null) p.y = y;
        else body.velocity.y = 0;
    }

    // ---- Boxes that are pushed ----

    /** Somebody went into a crate from a height, by some metres along one axis. It goes as far ahead as it can, no faster than it lets. */
    private void pushed(Body body, Crate crate, float dx, float dz, float y) {
        Body box = crate.body;
        // Neither with the feet, nor with the head.
        if (y >= box.position.y + box.height - 0.05f || y + body.height * 0.6f < box.position.y) return;
        if (body.pushLeft == Float.MAX_VALUE) body.pushLeft = crate.speed * seconds;
        float into = (body.width + box.width) / 2 + SKIN - Math.abs(dx != 0 ? box.position.x - body.position.x : box.position.z - body.position.z);
        float way = Math.min(into, body.pushLeft);
        if (!(way > 0)) return;
        float x = box.position.x, z = box.position.z;
        slide(crate, Math.signum(dx) * way, Math.signum(dz) * way, body);
        float moved = Math.abs(box.position.x - x) + Math.abs(box.position.z - z);
        body.pushLeft -= moved;
    }

    /** Moves a crate along the floor, with what is on it, unless somebody else is there. */
    private void slide(Crate crate, float dx, float dz, Body by) {
        Body box = crate.body;
        Box from = crate.collider.box;
        Vector3f was = new Vector3f(box.position);
        float fall = box.velocity.y;
        // Only then it goes up on a step.
        box.velocity.y = Math.min(0, fall);
        moveSide(box, dx, dz);
        box.velocity.set(0, fall, 0);
        // Down is only for its own weight, which the server alone counts.
        if (stops(crate, by, from) || Math.abs(box.position.x - was.x) + Math.abs(box.position.z - was.z) > Math.abs(dx + dz) + 0.01f) {
            box.position.set(was);
            return;
        }
        crate.settle();
        if (!ride(from, crate, by)) {
            box.position.set(was);
            crate.settle();
        }
    }

    /** Whether somebody is where a crate is now, without those who stood on it where it was, who go with it. */
    private boolean stops(Crate crate, Body by, Box was) {
        Box box = crate.body.box();
        for (int i = 0; i < bodies.size(); i++) if (bodies.get(i).solid && stops(box, bodies.get(i), by, was)) return true;
        for (int i = 0; i < crowd.size(); i++) if (stops(box, crowd.get(i), by, was)) return true;
        return false;
    }

    private static boolean stops(Box box, Body body, Body by, Box was) {
        return body != by && box.overlaps(body.box()) && !on(was, body);
    }

    /** Takes along what stands on a crate that has moved already. False, with everybody where they were, if something over it stops it from going up. */
    private boolean ride(Box from, Crate crate, Body by) {
        Box to = crate.collider.box;
        List<Body> on = new ArrayList<>();
        for (Body body : bodies) if (body != by && on(from, body)) on.add(body);
        for (Body body : crowd) if (body != by && on(from, body)) on.add(body);
        for (Crate other : crates) if (other != crate && on(from, other.body)) on.add(other.body);
        if (on.isEmpty()) return true;
        List<Vector3f> places = on.stream().map(body -> new Vector3f(body.position)).toList();
        float dx = to.minX() - from.minX(), dy = to.maxY() - from.maxY(), dz = to.minZ() - from.minZ();
        for (int i = 0; i < on.size(); i++) {
            Body body = on.get(i);
            Vector3f p = body.position;
            Box own = body.own == null ? null : body.own.box;
            p.y += dy;
            boolean free = overlap(body) == null && (body.own == null || !stops(body.own.crate, by, own));
            if (!free && dy > 0) {
                for (int k = 0; k <= i; k++) {
                    on.get(k).position.set(places.get(k));
                    if (on.get(k).own != null) on.get(k).own.crate.settle();
                }
                return false;
            }
            // A floor that is under both keeps it.
            if (!free) p.y -= dy;
            float y = p.y;
            p.add(dx, 0, dz);
            if (overlap(body) != null || body.own != null && stops(body.own.crate, by, own)) p.set(places.get(i).x, y, places.get(i).z);
            if (own == null) continue;
            body.own.crate.settle();
            if (!ride(own, body.own.crate, by)) {
                p.set(places.get(i));
                body.own.crate.settle();
            }
        }
        return true;
    }

    private static boolean on(Box box, Body body) {
        return Math.abs(body.position.y - box.maxY()) < 0.02f && box.over(body.box());
    }

    /** Whether a body stands on a box, which may lean. */
    private static boolean rests(Box box, Body body) {
        return box.lean() == null ? on(box, body) : Math.abs(body.position.y - box.top(body.position.x, body.position.z, body.width / 2)) < 0.03f;
    }

    /** The crates go where their weight, the water and the wind take them. */
    private void fall(float seconds) {
        // From the lowest, so that a pile falls together.
        crates.sort(LOWEST);
        for (Crate crate : List.copyOf(crates)) {
            if (!crate.collider.enabled) continue;
            Body box = crate.body;
            Box from = crate.collider.box;
            Vector3f was = new Vector3f(box.position);
            box.velocity.x = box.velocity.z = 0;
            List<Crate> over = over(crate);
            for (Crate other : over) other.collider.enabled = false;
            move(box, seconds);
            for (Crate other : over) other.collider.enabled = true;
            if (stops(crate, null, from)) {
                // On somebody it waits until they go, and beside them it can still fall.
                Vector3f to = new Vector3f(box.position);
                box.position.set(was.x, to.y, was.z);
                if (stops(crate, null, from)) {
                    box.position.set(to.x, was.y, to.z);
                    if (stops(crate, null, from)) box.position.set(was);
                    box.velocity.y = 0;
                }
            }
            if (box.position.equals(was)) continue;
            crate.settle();
            if (ride(from, crate, null)) continue;
            box.position.set(was);
            box.velocity.y = 0;
            crate.settle();
        }
    }

    /** The pile on a crate, which goes up with it instead of holding it down. */
    private List<Crate> over(Crate crate) {
        List<Crate> over = new ArrayList<>();
        for (int i = -1; i < over.size(); i++) {
            Box box = (i < 0 ? crate : over.get(i)).collider.box;
            for (Crate other : crates) if (other != crate && other.collider.enabled && !over.contains(other) && on(box, other.body)) over.add(other);
        }
        return over;
    }

    private record Shift(Box from, Box to) {}

    /** {@link #push} where there are crates: one that moves pushes and carries the others in its turn. */
    private boolean pushAll(List<Collider> group, List<Box> to, Iterable<Body> others) {
        List<Body> near = new ArrayList<>();
        for (Body body : bodies) if (body.solid || body.manual) near.add(body);
        for (Body body : others) if (!near.contains(body)) near.add(body);
        crates.sort(LOWEST);
        List<Crate> there = new ArrayList<>();
        for (Crate crate : crates) if (crate.collider.enabled) there.add(crate);
        for (int i = there.size() - 1; i >= 0; i--) near.addFirst(there.get(i).body);
        List<Vector3f> places = near.stream().map(body -> new Vector3f(body.position)).toList();
        List<Box> from = group.stream().map(collider -> collider.box).toList();
        List<Boolean> were = group.stream().map(collider -> collider.enabled).toList();
        for (Collider collider : group) collider.enabled = false;
        List<Shift> shifts = new ArrayList<>();
        for (int i = 0; i < group.size(); i++) shifts.add(new Shift(were.get(i) ? from.get(i) : null, to.get(i)));
        boolean free = true;
        Set<Body> carried = Collections.newSetFromMap(new IdentityHashMap<>());
        // A pile, or two side by side, goes together: those that are carried stop each other only once they are where they go.
        Set<Crate> waiting = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Crate crate : there) {
            boolean on = false;
            for (int i = 0; i < group.size() && !on; i++) on = were.get(i) && rests(from.get(i), crate.body);
            for (int i = 0; i < there.size() && !on; i++) on = waiting.contains(there.get(i)) && on(there.get(i).collider.box, crate.body);
            if (on) waiting.add(crate);
        }
        for (Crate crate : waiting) crate.collider.enabled = false;
        // Two crates between two walls could push each other for ever.
        for (int i = 0; i < shifts.size() && free; i++) {
            free = i < group.size() + 4 * crates.size();
            for (Body body : near) {
                if (!free || body.own != null && body.own.box == shifts.get(i).to) continue;
                Box was = body.own == null ? null : body.own.box;
                free = shove(body, shifts.get(i).from, shifts.get(i).to, carried);
                if (body.own == null || !free) continue;
                body.own.crate.settle();
                if (carried.contains(body) && waiting.remove(body.own.crate)) body.own.enabled = true;
                if (!body.own.box.equals(was)) shifts.add(new Shift(was, body.own.box));
                else body.own.box = was;
            }
        }
        for (Crate crate : there) crate.collider.enabled = true;
        for (int i = 0; i < group.size(); i++) for (Body body : near) free &= !to.get(i).overlaps(body.box());
        for (Body body : near) if (free && body.own == null) for (Crate crate : crates) free &= !crate.collider.enabled || !crate.collider.box.overlaps(body.box()) || inside(places.get(near.indexOf(body)), body, crate, places, near);
        for (int i = 0; i < group.size(); i++) {
            group.get(i).box = free ? to.get(i) : from.get(i);
            if (free) group.get(i).moved = steps;
            group.get(i).enabled = free || were.get(i);
        }
        if (!free) for (int i = 0; i < near.size(); i++) {
            near.get(i).position.set(places.get(i));
            if (near.get(i).own != null) near.get(i).own.crate.settle();
        }
        return free;
    }

    /** Whether a body was in a crate already before all this, which is then not what has to stop it. */
    private static boolean inside(Vector3f place, Body body, Crate crate, List<Vector3f> places, List<Body> near) {
        Vector3f p = places.get(near.indexOf(crate.body));
        return Box.centered(p.x, p.y, p.z, crate.body.width, crate.body.height, crate.body.width).overlaps(Box.centered(place.x, place.y, place.z, body.width, body.height, body.width));
    }

    // ---- Boxes that lean ----

    /** The same as {@link #shove} for a box that leans, which may also turn around the vertical. */
    private boolean shoveLeaning(Body body, Box from, Box to, Set<Body> carried) {
        Vector3f p = body.position, before = new Vector3f(p);
        float half = body.width / 2, under = from == null ? Float.NEGATIVE_INFINITY : from.top(p.x, p.z, half);
        if (Math.abs(p.y - under) < 0.03f && carried.add(body)) {
            Vector3f a = from.corner(0), b = to.corner(0), c = from.corner(7), d = to.corner(7), wasX = from.corner(1).sub(a), nowX = to.corner(1).sub(b);
            float turned = (float) (Math.atan2(nowX.x, nowX.z) - Math.atan2(wasX.x, wasX.z)), cos = (float) Math.cos(turned), sin = (float) Math.sin(turned);
            float x = p.x - (a.x + c.x) / 2, z = p.z - (a.z + c.z) / 2;
            p.x = (b.x + d.x) / 2 + x * cos + z * sin;
            p.z = (b.z + d.z) / 2 - x * sin + z * cos;
            float top = to.top(p.x, p.z, half);
            // At its edge the turn may leave them beside it, and then they fall.
            p.y = top > Float.NEGATIVE_INFINITY ? top : before.y + b.y - a.y;
            if (overlap(body) == null) return true;
            // Something beside stops them, and it goes on under their feet.
            p.set(before);
            top = to.top(p.x, p.z, half);
            if (top > p.y) p.y = top;
            if (overlap(body) == null) return true;
            p.set(before);
            return !to.overlaps(body.box());
        }
        if (!to.overlaps(body.box())) return true;
        float top = to.top(p.x, p.z, half);
        if (top > p.y && top - p.y <= STEP_HEIGHT) {
            p.y = top;
            if (overlap(body) == null) return true;
            p.y = before.y;
        }
        if (from == null) return false;
        float[] exit = to.exit(body.box());
        if (exit == null) return false;
        float corner = 0;
        for (int i = 0; i < 8; i++) corner = Math.max(corner, from.corner(i).distance(to.corner(i)));
        if (Math.hypot(exit[0], exit[1]) > corner * 1.5f + 0.1f) return false;
        leave(p, exit);
        if (overlap(body) == null) return true;
        p.set(before);
        return false;
    }

    /** Looks for the highest or, from {@code below}, the lowest of a box over the base of a body, in {@link #top}. */
    private boolean over(Collider collider, Body body, float less, boolean below) {
        Box box = collider.box;
        float side = body.width / 2 - less, x0 = body.position.x - side, z0 = body.position.z - side, x1 = body.position.x + side, z1 = body.position.z + side;
        if (box.lean() != null) return box.lean().top(x0, z0, x1, z1, below, top);
        top.height = below ? box.minY() : box.maxY();
        top.normalX = top.normalZ = 0;
        top.normalY = 1;
        return true;
    }

    /** It has fallen by {@code amount}, onto {@code hit} if it is not null. */
    private void land(Body body, float amount, Collider hit) {
        Vector3f p = body.position;
        float before = p.y - amount;
        // Less than a hair inside of a ramp still counts as being on it, or short ticks would sink into it and come back.
        if (hit == null && (hit = under(body, p.y, before + Lean.TOUCH, true)) == null) return;
        double x = 0, y = 1, z = 0;
        for (int i = 0; i < 8 && hit != null; i++, hit = overlap(body)) {
            if (!over(hit, body, 0, false)) break;
            float height = (float) top.height;
            if (hit.box.lean() != null && !top.walkable() && body.gravity) {
                x = top.normalX;
                y = top.normalY;
                z = top.normalZ;
            } else {
                y = 1;
            }
            // The same place again would be the rounding of a corner.
            p.y = height > p.y ? height : p.y + Lean.TOUCH;
        }
        if (y < 1) {
            // Too steep: it goes on down along the face, unless something else holds it.
            float rest = p.y, left = rest - (before + amount), atX = p.x, atZ = p.z;
            double flat = Math.sqrt(x * x + z * z), along = left * y / flat + SKIN;
            body.blocked = true;
            p.set((float) (atX + x / flat * along), rest - left, (float) (atZ + z / flat * along));
            for (int i = 0; i < 4; i++) {
                Collider under = overlap(body);
                if (under == null) {
                    // At its foot there is a floor to stand on.
                    body.onGround = i > 0;
                    body.velocity.y = i > 0 ? 0 : Math.max(body.velocity.y, -SLIDE);
                    return;
                }
                if (!over(under, body, 0, false) || !top.walkable() || top.height > rest || top.height <= p.y) break;
                p.y = (float) top.height;
            }
            p.set(atX, rest, atZ);
        }
        body.onGround = true;
        body.velocity.y = 0;
    }

    /** It hit a ceiling. */
    private void bump(Body body, float amount) {
        Vector3f p = body.position;
        float before = p.y - amount;
        Collider hit;
        for (int i = 0; i < 8 && (hit = overlap(body)) != null && over(hit, body, 0, true); i++) p.y = (float) top.height - body.height - SKIN;
        // Never lower than it was: that is always free.
        if (p.y < before || overlap(body) != null) p.y = before;
        body.velocity.y = 0;
    }

    /** Goes up on what is in the way after moving {@code way} metres along the floor: steps, and ramps as far as they rise in that way. False, where the body was moved, if it cannot. */
    private boolean climb(Body body, float x, float y, float z, float way) {
        Vector3f p = body.position;
        stopper = null;
        if (body.gravity && body.velocity.y <= 0) {
            Collider hit;
            for (int i = 0; i < 6 && (hit = overlap(body)) != null; i++) {
                stopper = hit;
                if (!over(hit, body, 0, false)) break;
                float height = (float) top.height, most = hit.step;
                // A steep one is only a step when all of it is that low.
                if (hit.box.lean() != null) {
                    if (top.walkable()) most = Math.max(most, (float) (way * CLIMB) + 0.01f);
                    else if (hit.box.maxY() - y > hit.step) break;
                }
                if (height - y > most) break;
                p.y = height > p.y ? height : p.y + Lean.TOUCH;
            }
            if (overlap(body) == null) return true;
        }
        p.y = y;
        return false;
    }

    /** Whoever walks down a ramp, or from it to the floor, stays on it instead of falling after it. */
    private void follow(Body body, float way) {
        float y = body.position.y, least = y - (float) (way * CLIMB) - 0.01f;
        if (under(body, least, y, false) == null || !top.walkable() || top.height >= y) return;
        Vector3f p = body.position;
        p.y = (float) top.height;
        // The edge of something may hold it a little higher.
        Collider hit;
        for (int i = 0; i < 4 && (hit = overlap(body)) != null && over(hit, body, 0, false); i++) p.y = top.height > p.y ? (float) top.height : p.y + Lean.TOUCH;
        if (p.y > y || overlap(body) != null) p.y = y;
    }

    /** The highest box, or only among those that lean, that holds a body at a height over {@code least} and up to {@code most}, or null. It leaves its height in {@link #top}. */
    private Collider under(Body body, float least, float most, boolean leans) {
        float side = body.width / 2, x = body.position.x, z = body.position.z;
        Collider best = null;
        double height = least;
        for (int i = 0; i < colliders.size(); i++) if (holds(colliders.get(i), body, height, most, leans)) height = held(best = colliders.get(i), body);
        if (!index.isEmpty()) {
            int lastX = Math.min(maxX, floor(x + side)), firstZ = Math.max(minZ, floor(z - side)), lastZ = Math.min(maxZ, floor(z + side));
            for (int cx = Math.max(minX, floor(x - side)); cx <= lastX; cx++) for (int cz = firstZ; cz <= lastZ; cz++) {
                List<Collider> here = index.get(LongMap.key(cx, cz));
                for (int i = 0; here != null && i < here.size(); i++) if (holds(here.get(i), body, height, most, leans)) height = held(best = here.get(i), body);
            }
        }
        if (best != null) over(best, body, 0, false);
        return best;
    }

    private double held(Collider collider, Body body) {
        over(collider, body, 0, false);
        return top.height;
    }

    private boolean holds(Collider collider, Body body, double least, float most, boolean leans) {
        if (collider == body.own) return false;
        Box box = collider.box;
        if (leans && box.lean() == null || !collider.enabled || box.maxY() <= least || box.minY() > most) return false;
        float side = body.width / 2, x = body.position.x, z = body.position.z;
        if (box.minX() >= x + side || box.maxX() <= x - side || box.minZ() >= z + side || box.maxZ() <= z - side) return false;
        if (box.lean() == null && box.yaw() != 0 && !box.overlaps(x - side, box.minY() - 1, z - side, x + side, box.maxY() + 1, z + side)) return false;
        // Beside it is not on it.
        return over(collider, body, 1e-4f, false) && over(collider, body, 0, false) && top.height > least && top.height <= most;
    }

    /** Leaves turned walls by the shortest way, which is what makes a body follow them. */
    private void slide(Body body) {
        Collider hit;
        for (int i = 0; i < 4 && (hit = overlap(body)) != null; i++) {
            if (!leave(body, hit)) return;
        }
    }

    private static boolean leave(Body body, Collider hit) {
        float[] exit = hit.box.exit(body.box());
        // Flat over it or under it, there is no way out along the floor.
        if (exit == null) return false;
        leave(body.position, exit);
        float length = Math.max(1e-6f, (float) Math.hypot(exit[0], exit[1])), nx = exit[0] / length, nz = exit[1] / length;
        float into = Math.min(0, body.velocity.x * nx + body.velocity.z * nz);
        body.velocity.sub(nx * into, 0, nz * into);
        return true;
    }

    /** The first one in the way of a body, or null. Asked many times for each body in each tick, so it makes no {@link Box}. */
    private Collider overlap(Body body) {
        float side = body.width / 2, x = body.position.x, y = body.position.y, z = body.position.z;
        if (Float.isNaN(x + y + z)) throw new IllegalArgumentException("Body without a place");
        if (body.own == null || !body.own.enabled) return overlap(x - side, y, z - side, x + side, y + body.height, z + side, null);
        body.own.enabled = false;
        try {
            return overlap(x - side, y, z - side, x + side, y + body.height, z + side, null);
        } finally {
            body.own.enabled = true;
        }
    }

    /** {@code turned} is the whole box when it has a yaw, or null. */
    private Collider overlap(float x0, float y0, float z0, float x1, float y1, float z1, Box turned) {
        Collider first = null;
        for (int i = 0; i < colliders.size(); i++) {
            Collider collider = colliders.get(i);
            if (!collider.enabled || !(turned != null ? collider.box.overlaps(turned) : collider.box.overlaps(x0, y0, z0, x1, y1, z1))) continue;
            first = collider;
            break;
        }
        if (index.isEmpty()) return first;
        float centerX = (x0 + x1) / 2, centerZ = (z0 + z1) / 2, sideX = (x1 - x0) / 2, sideZ = (z1 - z0) / 2;
        if (turned != null) sideX = sideZ = (float) Math.hypot(sideX, sideZ);
        int lastX = Math.min(maxX, floor(centerX + sideX + 0.1f)), firstZ = Math.max(minZ, floor(centerZ - sideZ - 0.1f)), lastZ = Math.min(maxZ, floor(centerZ + sideZ + 0.1f));
        for (int x = Math.max(minX, floor(centerX - sideX - 0.1f)); x <= lastX; x++) for (int z = firstZ; z <= lastZ; z++) {
            List<Collider> here = index.get(LongMap.key(x, z));
            for (int i = 0; here != null && i < here.size(); i++) {
                Collider collider = here.get(i);
                // They are in order.
                if (first != null && collider.order >= first.order) break;
                if (collider.enabled && (turned != null ? collider.box.overlaps(turned) : collider.box.overlaps(x0, y0, z0, x1, y1, z1))) first = collider;
            }
        }
        return first;
    }

    /** True if there is nothing solid inside. */
    public boolean free(Box box) {
        return overlap(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ(), box.yaw() == 0 ? null : box) == null;
    }

    /** Metres under a body in which there has to be something for a {@link Body#careful} one to go there. */
    private static final float EDGE = 0.6f;

    /** How many steps something has to be still before it counts as a floor for {@link #holds}: more than what turns around takes. */
    private static final int STILL = 45;
    private int steps;

    /** Whether something is on its way, or was until a moment ago. */
    public boolean moves(Collider collider) {
        return steps - collider.moved < STILL;
    }

    /** Whether a box touches something that does not go away. */
    public boolean holds(Box box) {
        List<Collider> moving = null;
        try {
            for (Collider found; (found = touching(box)) != null; ) {
                if (!moves(found)) return true;
                if (moving == null) moving = new ArrayList<>(2);
                moving.add(found);
                found.enabled = false;
            }
            return false;
        } finally {
            if (moving != null) for (Collider each : moving) each.enabled = true;
        }
    }

    /** What a box touches, or null. */
    public Collider touching(Box box) {
        return overlap(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ(), box.yaw() == 0 ? null : box);
    }

    /** Pushes solid bodies apart on the floor plane, never into a wall. */
    private void separate() {
        for (int i = 0; i < bodies.size(); i++) {
            Body a = bodies.get(i);
            if (!a.solid || a.passes) continue;
            for (int j = i + 1; j < bodies.size(); j++) {
                Body b = bodies.get(j);
                if (!b.solid || b.passes || Math.abs(a.position.y - b.position.y) > Math.max(a.height, b.height)) continue;
                float dx = b.position.x - a.position.x, dz = b.position.z - a.position.z;
                float distance = (float) Math.sqrt(dx * dx + dz * dz), overlap = (a.width + b.width) / 2 - distance;
                if (overlap <= 0) continue;
                if (distance < 1e-4f) {
                    dx = 1;
                    dz = 0;
                    distance = 1;
                }
                push(a, -dx / distance * overlap / 2, -dz / distance * overlap / 2);
                push(b, dx / distance * overlap / 2, dz / distance * overlap / 2);
            }
        }
    }

    private void push(Body body, float dx, float dz) {
        float x = body.position.x, y = body.position.y, z = body.position.z;
        if (body.careful && body.onGround && !holds(body.box().move(dx, -EDGE, dz))) return;
        body.position.add(dx, 0, dz);
        if (overlap(body) == null || leaning > 0 && climb(body, x, y, z, (float) Math.sqrt(dx * dx + dz * dz))) return;
        if (leaning > 0) body.position.set(x, y, z);
        else body.position.sub(dx, 0, dz);
    }

    private static Vector3f local(Vector3f v, float x, float z, float cos, float sin) {
        if (sin == 0) return v;
        float dx = v.x - x, dz = v.z - z;
        return new Vector3f(x + dx * cos - dz * sin, v.y, z + dx * sin + dz * cos);
    }

    /** What may be in the way of a ray, in order. */
    private List<Collider> along(Vector3f origin, Vector3f d, float maxDistance) {
        if (index.isEmpty()) return colliders;
        List<Collider> found = new ArrayList<>(colliders);
        boolean byX = Math.abs(d.x) >= Math.abs(d.z);
        float from = byX ? origin.x : origin.z, way = byX ? d.x : d.z, other = byX ? origin.z : origin.x, slope = way == 0 ? 0 : (byX ? d.z : d.x) / way;
        double end = way == 0 ? from : (double) from + (double) way * maxDistance;
        int first = Math.max(byX ? minX : minZ, (int) Math.floor((Math.min(from, end) - 0.1) / PLACE)), last = Math.min(byX ? maxX : maxZ, (int) Math.floor((Math.max(from, end) + 0.1) / PLACE));
        for (int i = first; i <= last; i++) {
            double a = Math.clamp((double) i * PLACE - 0.1, Math.min(from, end), Math.max(from, end)), b = Math.clamp((i + 1.0) * PLACE + 0.1, Math.min(from, end), Math.max(from, end));
            double at = other + (a - from) * slope, to = other + (b - from) * slope;
            int low = Math.max(byX ? minZ : minX, (int) Math.floor((Math.min(at, to) - 0.1) / PLACE)), high = Math.min(byX ? maxZ : maxX, (int) Math.floor((Math.max(at, to) + 0.1) / PLACE));
            for (int k = low; k <= high; k++) {
                List<Collider> here = index.get(byX ? LongMap.key(i, k) : LongMap.key(k, i));
                if (here != null) found.addAll(here);
            }
        }
        found.sort(java.util.Comparator.comparingInt(collider -> collider.order));
        for (int i = found.size() - 1; i > 0; i--) if (found.get(i) == found.get(i - 1)) found.set(i, null);
        found.removeIf(java.util.Objects::isNull);
        return found;
    }

    /** The first wall on the way, or null. */
    public Hit raycast(Vector3f origin, Vector3f direction, float maxDistance) {
        Vector3f d = new Vector3f(direction).normalize();
        Hit best = null;
        for (Collider collider : along(origin, d, maxDistance)) {
            if (!collider.enabled) continue;
            Box b = collider.box;
            // Looks at a turned box from its own sides.
            Lean lean = b.lean();
            float cos = (float) Math.cos(b.yaw()), sin = (float) Math.sin(b.yaw());
            Vector3f from = lean != null ? lean.local(origin, true) : local(origin, b.centerX(), b.centerZ(), cos, sin), way = lean != null ? lean.local(d, false) : local(d, 0, 0, cos, sin);
            float near = 0, far = best == null ? maxDistance : best.distance();
            int axis = -1;
            boolean miss = false;
            for (int i = 0; i < 3 && !miss; i++) {
                float o = from.get(i), v = way.get(i);
                float low = lean != null ? -lean.half(i) : i == 0 ? b.minX() : i == 1 ? b.minY() : b.minZ(), high = lean != null ? lean.half(i) : i == 0 ? b.maxX() : i == 1 ? b.maxY() : b.maxZ();
                if (Math.abs(v) < 1e-8f) {
                    miss = o < low || o > high;
                    continue;
                }
                float t0 = (low - o) / v, t1 = (high - o) / v;
                if (Math.min(t0, t1) > near) {
                    near = Math.min(t0, t1);
                    axis = i;
                }
                far = Math.min(far, Math.max(t0, t1));
                miss = near > far;
            }
            if (miss) continue;
            Vector3f normal = new Vector3f();
            if (axis >= 0) normal.setComponent(axis, -Math.signum(way.get(axis)));
            if (lean != null) normal = lean.world(normal);
            else if (b.yaw() != 0) normal.set(normal.x * cos + normal.z * sin, normal.y, normal.z * cos - normal.x * sin);
            best = new Hit(near, new Vector3f(d).mul(near).add(origin), normal, collider);
        }
        return best;
    }
}
