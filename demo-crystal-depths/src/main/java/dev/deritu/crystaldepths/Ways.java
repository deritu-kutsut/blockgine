package dev.deritu.crystaldepths;

import dev.deritu.blockgine.core.LongMap;
import dev.deritu.blockgine.physics.Body;
import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.physics.PhysicsWorld;
import dev.deritu.blockgine.physics.Volume;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import org.joml.Vector3f;

/**
 * Finds the way on foot for bodies of one size. It knows nothing of what a level is made of: it takes steps with the real physics between
 * the cells of a grid, and remembers where each one ends. There is as much of it as was asked for in {@link #work}, so no level stops a tick.
 */
final class Ways {
    static final float CELL = 0.5f;
    /** Metres that a step may go down before it is a hole. */
    private static final float DROP = 3;
    /** Points of the grid that are remembered. A level larger than that is looked at again. */
    private static final int MOST = 100_000;
    private static final int[][] SIDES = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};
    /** Metres of the highest ladder. */
    private static final float MOST_CLIMB = 64;
    /** Points ahead that may be gone to in a straight line. */
    private static final int AHEAD = 8;

    /** Somewhere to stand on. */
    private static final class Node {
        final int x, z;
        final float y;
        final Node[] next = new Node[SIDES.length];
        /** From where a jump ends here, or null while nobody asked. */
        List<Node> leaps;
        /** The same for those with a {@link Gait}, with how they do it. */
        List<Hop> hops;
        int known;

        Node(int x, float y, int z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        Vector3f place() {
            return new Vector3f(x * CELL, y, z * CELL);
        }
    }

    /** What takes somebody from one place to another without walking: a jump, a fall from a ledge or a climb along a wall. {@code up} is how fast it begins. */
    static final class Hop {
        private final Node from, to;
        final float up;
        final boolean wall;

        private Hop(Node from, Node to, float up, boolean wall) {
            this.from = from;
            this.to = to;
            this.up = up;
            this.wall = wall;
        }

        Vector3f from() {
            return from.place();
        }

        Vector3f to() {
            return to.place();
        }
    }

    /** The points found since the last time that something solid changed. */
    private static final class Grid {
        final LongMap<List<Node>> nodes = new LongMap<>();
        /** Where each pad is, and where it throws to. */
        List<Node[]> thrown;
        int size;

        Node node(int x, float y, int z) {
            long key = LongMap.key(x, z);
            List<Node> here = nodes.get(key);
            if (here == null) nodes.put(key, here = new ArrayList<>(1));
            for (int i = 0; i < here.size(); i++) if (Math.abs(here.get(i).y - y) < 0.3f) return here.get(i);
            Node node = new Node(x, y, z);
            here.add(node);
            size++;
            return node;
        }
    }

    private final PhysicsWorld world;
    private final Body body;
    /** Whether pads are ways too. For those who know what they are doing. */
    boolean pads;
    /** How fast they jump, or 0 for those who do not. */
    float jump;
    /** The points of the grid that a jump may cross. */
    private static final int LEAP = 9;
    /** Metres that whoever jumps may be off the place where they should. */
    static final float NEARLY = 0.25f;
    private Grid grid = new Grid();
    private int left, given, looks;
    /** What those who come can do, or null for the hero and for whoever only walks. */
    final Gait gait;
    /** Steps that a way of an enemy counts for each hop: it goes around what is only a little further. And the steps back from a ledge that are tried. */
    private static final int HOP = 4, MOST_LEAP = 12;
    /** Metres of the highest wall that a spider climbs. */
    private static final float MOST_WALL = 12;

    Ways(PhysicsWorld world, float width, float height) {
        this(world, width, height, null);
    }

    Ways(PhysicsWorld world, Gait gait) {
        this(world, gait.width(), gait.height(), gait);
        gait.give(body);
        speed = gait.speed();
    }

    private Ways(PhysicsWorld world, float width, float height, Gait gait) {
        this.world = world;
        this.gait = gait;
        body = new Body(width, height);
        body.solid = false;
        body.dry = true;
    }

    /** How fast those who jump go through the air. */
    private float speed = PlayerMotion.SPEED;

    /** For heroes, that jump and fall as the rules of their game say. */
    void heroes(GameRules rules, Goal goal) {
        body.weight = rules.weight;
        speed = PlayerMotion.SPEED * Math.min(1, rules.speed);
        jump = goal == null ? 0 : PlayerMotion.jump(goal.jump(), rules.weight);
    }

    /** How many more steps may be tried from now on. */
    void work(int steps) {
        left = given = steps;
    }

    /** Whether it needed most of the last steps that it got. */
    boolean busy() {
        return left < given / 2;
    }

    /** Something solid is no longer where it was. */
    void forget() {
        grid = new Grid();
    }

    /** Moves the body from where it stands and lets it fall. False if it did not get there. */
    private boolean walk(Vector3f from, float x, float z) {
        if (steps(from, x, z)) return true;
        if (world.volumes().isEmpty()) return false;
        // Out of the water over its edge, or up a ladder.
        body.position.set(from);
        float surface = body.draught > 1 ? from.y : world.surface(body), up = surface > from.y ? surface + PhysicsWorld.OUT : from.y;
        while (ladder() && body.position.y < from.y + MOST_CLIMB) {
            up = body.position.y += CELL / 2;
            if (!world.free(body.box())) return false;
        }
        if (up <= from.y) return false;
        body.position.set(from.x, up, from.z);
        if (!world.free(body.box())) return false;
        // Whoever climbs does not fall on the way.
        body.gravity = false;
        try {
            return steps(new Vector3f(body.position), x, z);
        } finally {
            body.gravity = true;
        }
    }

    private boolean ladder() {
        return body.ladders && world.in(Volume.Kind.LADDER, body.box());
    }

    private boolean steps(Vector3f from, float x, float z) {
        left--;
        // As slow as an enemy, or it would fly over the holes.
        float seconds = Math.max(0.05f, (float) Math.hypot(x - from.x, z - from.z) / 3);
        body.position.set(from);
        body.velocity.set((x - from.x) / seconds, 0, (z - from.z) / seconds);
        world.move(body, seconds);
        if (Math.abs(body.position.x - x) > 0.02f || Math.abs(body.position.z - z) > 0.02f) return false;
        body.gravity = true;
        return settle();
    }

    /** Lets it fall to a floor, or to a water where it floats. Lava is not a place for anybody. */
    private boolean settle() {
        if (world.volumes().isEmpty()) return land();
        if (floats()) return true;
        boolean stands = land();
        // Down a ladder there is no hole.
        for (int i = 0; i < 20 && !stands && ladder(); i++) stands = land();
        if (avoids() && world.in(Volume.Kind.WATER, body.box())) return false;
        return !world.in(Volume.Kind.LAVA, body.box()) && (floats() || stands);
    }

    private boolean avoids() {
        return gait != null && gait.water() == Gait.Water.AVOIDS;
    }

    private boolean floats() {
        if (body.draught > 1 || avoids() || world.in(Volume.Kind.LAVA, body.box())) return false;
        float y = world.floating(body);
        if (Float.isNaN(y)) return false;
        body.position.y = y;
        return world.free(body.box());
    }

    private boolean land() {
        // Not only what it had under it a moment ago: the last bit of a step may have gone over the edge of a stair.
        if (body.onGround && !world.free(body.box().move(0, -0.02f, 0))) return true;
        body.velocity.set(0, -DROP / 0.1f, 0);
        world.move(body, 0.1f);
        return body.onGround;
    }

    /** Where a step to one side ends, or null when nobody gets there. */
    private Node next(Grid grid, Node from, int side) {
        if ((from.known & 1 << side) == 0) {
            from.known |= 1 << side;
            int x = from.x + SIDES[side][0], z = from.z + SIDES[side][1];
            if (walk(from.place(), x * CELL, z * CELL)) from.next[side] = grid.node(x, body.position.y, z);
        }
        return from.next[side];
    }

    /** The point of the grid next to somebody, or null when there is none. */
    private Node near(Grid grid, Vector3f p) {
        if (!p.isFinite() || Math.abs(p.x) > 1e6f || Math.abs(p.z) > 1e6f) return null;
        int x = Math.round(p.x / CELL), z = Math.round(p.z / CELL), otherX = p.x > x * CELL ? x + 1 : x - 1, otherZ = p.z > z * CELL ? z + 1 : z - 1;
        Node below = null;
        for (int i = 0; i < 4; i++) {
            left--;
            int cx = (i & 1) == 0 ? x : otherX, cz = (i & 2) == 0 ? z : otherZ;
            body.position.set(cx * CELL, p.y + 0.05f, cz * CELL);
            if (!world.free(body.box())) continue;
            body.onGround = false;
            if (!settle()) continue;
            Node node = grid.node(cx, body.position.y, cz);
            if (Math.abs(node.y - p.y) < 0.6f) return node;
            // Beside a ramp or a ledge the floor below is not where they are, unless there is nothing else.
            if (below == null) below = node;
        }
        return below;
    }

    /** Tries each pad once, with all that it does to somebody who only stands on it. */
    private List<Node[]> thrown(Grid grid) {
        if (grid.thrown != null) return grid.thrown;
        grid.thrown = new ArrayList<>();
        for (Volume pad : world.volumes()) {
            if (pad.kind != Volume.Kind.PAD || !pad.enabled) continue;
            Vector3f middle = new Vector3f(pad.box.centerX(), pad.box.minY() + 0.1f, pad.box.centerZ());
            Node from = near(grid, middle);
            if (from == null) continue;
            Body flying = new Body(body.width, body.height);
            flying.position.set(middle);
            boolean up = false;
            for (int i = 0; i < 300 && !(up && (flying.onGround || flying.wet || flying.burning)); i++) {
                world.move(flying, 1 / 30f);
                up |= flying.thrown;
            }
            Node to = up && !flying.burning ? near(grid, flying.position) : null;
            if (to != null && to != from) grid.thrown.add(new Node[] {from, to});
        }
        return grid.thrown;
    }

    /** The places at the other side of a gap, or under a ledge, from where a jump ends in one. */
    private List<Node> leaps(Grid grid, Node to) {
        if (to.leaps != null) return to.leaps;
        to.leaps = new ArrayList<>(2);
        float up = jump * jump / 2 / (-PhysicsWorld.GRAVITY * body.weight);
        for (int side = 0; side < SIDES.length; side++) {
            Node beside = next(grid, to, side);
            if (beside != null && next(grid, beside, (side + 2) % SIDES.length) == to) continue;
            for (int far = 1; far <= LEAP; far++) {
                int x = to.x + SIDES[side][0] * far, z = to.z + SIDES[side][1] * far;
                Node last = null;
                // The floors that may be there, from the highest.
                for (float high = to.y + DROP - 0.2f; high > to.y - up; high -= 1) {
                    left--;
                    body.position.set(x * CELL, high, z * CELL);
                    if (!world.free(body.box())) continue;
                    body.onGround = false;
                    if (!settle() || body.position.y < to.y - up) continue;
                    Node from = grid.node(x, body.position.y, z);
                    if (from == last || from == to) continue;
                    last = from;
                    if (leaps(from, to)) to.leaps.add(from);
                }
            }
        }
        return to.leaps;
    }

    /** Whether a jump gets there, also from a little further back. */
    private boolean leaps(Node from, Node to) {
        left -= 5;
        float side = Math.signum(to.x - from.x), ahead = Math.signum(to.z - from.z);
        body.position.set(from.x * CELL - side * NEARLY, from.y, from.z * CELL - ahead * NEARLY);
        if (!world.free(body.box())) body.position.set(from.x * CELL, from.y, from.z * CELL);
        body.velocity.set(0, jump, 0);
        for (int i = 0; i < 60; i++) {
            float x = to.x * CELL - body.position.x, z = to.z * CELL - body.position.z, step = speed / DepthsSession.TICK_RATE, pace = Math.min(1, step / Math.max(step, (float) Math.hypot(x, z)));
            body.velocity.x = x * pace * DepthsSession.TICK_RATE;
            body.velocity.z = z * pace * DepthsSession.TICK_RATE;
            world.move(body, 1f / DepthsSession.TICK_RATE);
            if (body.onGround) return Math.abs(body.position.y - to.y) < 0.3f && Math.hypot(to.x * CELL - body.position.x, to.z * CELL - body.position.z) < 2 * NEARLY;
            if (body.position.y < to.y - 1.5f * PhysicsWorld.STEP_HEIGHT && body.velocity.y < 0) return false;
        }
        return false;
    }

    /** What ends in a place for somebody with a {@link Gait}. The easiest way from each place: a fall before a jump, and a low jump before a high one. */
    private List<Hop> hops(Grid grid, Node to) {
        if (to.hops != null) return to.hops;
        to.hops = new ArrayList<>(2);
        boolean walls = gait.climbs() == Gait.Climbs.WALLS;
        float rise = Math.max(walls ? MOST_WALL : 0, gait.jump()), seconds = (gait.up(gait.jump()) + (float) Math.sqrt(2 * -PhysicsWorld.GRAVITY * (gait.jump() + gait.drop()))) / -PhysicsWorld.GRAVITY;
        int most = Math.clamp((int) Math.ceil(seconds * speed / CELL), 2, MOST_LEAP);
        for (int side = 0; side < SIDES.length; side++) {
            Node beside = next(grid, to, side);
            // From where one walks here nobody has to jump, but there may be a balcony over it.
            boolean above = beside != null && next(grid, beside, (side + 2) % SIDES.length) == to;
            if (above && !over(to.x * CELL, to.z * CELL, (to.x + SIDES[side][0] * most) * CELL, (to.z + SIDES[side][1] * most) * CELL, to.y)) continue;
            float done = Float.NaN;
            for (int far = 1; far <= most; far++) {
                int x = to.x + SIDES[side][0] * far, z = to.z + SIDES[side][1] * far;
                // Along a wall only whoever stands next to it goes up.
                float lowest = to.y - (walls && (far - 1) * CELL <= gait.width() + CELL ? rise : gait.jump()) - 0.1f;
                if (above) {
                    lowest = to.y + body.height;
                    if (!over(x * CELL, z * CELL, x * CELL, z * CELL, to.y)) continue;
                }
                Node last = null;
                // The floors that may be there, from the highest.
                for (float high = to.y + gait.drop() + 0.1f; high > lowest; high -= 1) {
                    look();
                    body.position.set(x * CELL, high, z * CELL);
                    if (!world.free(body.box())) continue;
                    left--;
                    body.onGround = false;
                    if (!settle() || body.position.y < lowest) continue;
                    Node from = grid.node(x, body.position.y, z);
                    // The next floor under it is at least as far down as somebody is tall.
                    high = Math.min(high, from.y - body.height + 0.5f);
                    if (from == last || from == to || from.y > to.y + gait.drop() + 0.1f) continue;
                    last = from;
                    // From further back on the same floor one walks to the edge first.
                    if (Math.abs(from.y - done) < 0.3f) continue;
                    Hop hop = hop(from, to, walls);
                    if (hop == null) continue;
                    to.hops.add(hop);
                    done = from.y;
                }
            }
        }
        return to.hops;
    }

    /** Whether there is anything to fall from over the places between two. */
    private boolean over(float x, float z, float endX, float endZ, float y) {
        if (gait.drop() <= body.height) return false;
        look();
        float half = body.width / 2;
        return !world.free(new Box(Math.min(x, endX) - half, y + body.height, Math.min(z, endZ) - half, Math.max(x, endX) + half, y + gait.drop(), Math.max(z, endZ) + half));
    }

    /** To look whether something is free costs much less than a step. */
    private void look() {
        if ((looks++ & 3) == 0) left--;
    }

    private Hop hop(Node from, Node to, boolean walls) {
        float higher = to.y - from.y;
        if (higher < -PhysicsWorld.STEP_HEIGHT) {
            Hop fall = new Hop(from, to, 0, false);
            if (goes(fall, null)) return fall;
        }
        if (gait.jump() > 0 && higher <= gait.jump()) {
            float low = Math.max(0.5f, higher + 0.3f);
            for (float metres : new float[] {low, (low + gait.jump()) / 2, gait.jump()}) {
                if (metres > gait.jump()) continue;
                Hop jump = new Hop(from, to, gait.up(metres), false);
                if (goes(jump, null)) return jump;
            }
        }
        if (!walls || higher <= PhysicsWorld.STEP_HEIGHT) return null;
        Hop climb = new Hop(from, to, 0, true);
        return goes(climb, null) ? climb : null;
    }

    /** One tick of who goes through the air to a place, for {@link #goes} and for {@link Strides} alike. */
    void steer(Body body, Vector3f to) {
        float x = to.x - body.position.x, z = to.z - body.position.z, step = speed / DepthsSession.TICK_RATE, pace = Math.min(1, step / Math.max(step, (float) Math.hypot(x, z)));
        body.velocity.x = x * pace * DepthsSession.TICK_RATE;
        body.velocity.z = z * pace * DepthsSession.TICK_RATE;
    }

    /** Whether somebody who is on its way with a hop has got there. */
    boolean arrived(Hop hop, Body body) {
        Vector3f p = body.position;
        return (body.onGround || body.swims) && Math.abs(p.y - hop.to.y) < 0.4f && Math.hypot(hop.to.x * CELL - p.x, hop.to.z * CELL - p.z) < NEARLY;
    }

    /** Whether a hop ends where it should with all that there is on the way, water, wind and pads too. From a place, or from its beginning and a little further back. */
    boolean goes(Hop hop, Vector3f at) {
        float side = Math.signum(hop.to.x - hop.from.x), ahead = Math.signum(hop.to.z - hop.from.z);
        Vector3f to = hop.to.place();
        if (at != null) body.position.set(at);
        else {
            body.position.set(hop.from.x * CELL - side * NEARLY, hop.from.y, hop.from.z * CELL - ahead * NEARLY);
            if (!world.free(body.box())) body.position.set(hop.from.x * CELL, hop.from.y, hop.from.z * CELL);
        }
        float begins = body.position.y;
        body.still();
        body.velocity.y = hop.up;
        body.dry = false;
        body.scales = hop.wall;
        try {
            for (int i = 0; i < (hop.wall ? 200 : 75); i++) {
                if (i % 4 == 0) left--;
                steer(body, to);
                world.move(body, 1f / DepthsSession.TICK_RATE);
                if (body.burning || body.thrown || avoids() && body.wet) return false;
                if (arrived(hop, body)) return true;
                float y = body.position.y;
                // On another floor than the one where it began or the one where it ends.
                if (body.onGround && Math.abs(y - hop.to.y) > 0.4f && (hop.up > 0 || Math.abs(y - begins) > 0.4f)) return false;
                if (y < Math.min(begins, hop.to.y) - 1) return false;
            }
            return false;
        } finally {
            body.dry = true;
            body.scales = false;
            body.still();
        }
    }

    /** One that did not go as it should is not tried again while the level is the same. */
    void forget(Hop hop) {
        if (hop.to.hops != null) hop.to.hops.remove(hop);
    }

    /** Whether somebody can go from one place to another without turning. */
    private boolean straight(Vector3f from, Vector3f to) {
        if (world.volumes().isEmpty()) return walk(from, to.x, to.z) && Math.abs(body.position.y - to.y) < 0.4f;
        // Bit by bit, or it would not see the lava on the way.
        Vector3f at = new Vector3f(from);
        int parts = Math.max(1, (int) Math.ceil(Math.hypot(to.x - from.x, to.z - from.z) / CELL));
        for (int i = 1; i <= parts; i++) {
            if (!walk(at, from.x + (to.x - from.x) * i / parts, from.z + (to.z - from.z) * i / parts)) return false;
            at.set(body.position);
        }
        return Math.abs(at.y - to.y) < 0.4f;
    }

    /** The way to something that moves, from everywhere around it. It is made again while the old one is still in use. */
    final class Trail {
        private final int most;
        private Node goal, coming;
        private Grid known, seen;
        private Map<Node, Node> ready = Map.of(), making;
        private Queue<Node> open;
        /** From where the way goes on with a jump. */
        private java.util.Set<Node> hops = java.util.Set.of(), hopping;
        /** Whether the last place that {@link #from} gave is where a jump has to end, which begins now. */
        boolean leaps;
        /** The hops of the way, and those that wait for their turn, by the steps that there are from their end to the goal. */
        private Map<Node, Hop> doing = Map.of(), planned;
        private Map<Integer, List<Hop>> later;
        private Queue<Node> after;
        private int far, count;
        /** The one that begins now, if the last look at the way said so, and whether that look was from the goal itself. */
        Hop hop;
        boolean there;
        /** Whether it goes on from that very place, and not from next to it. */
        boolean narrow;

        private Trail(int most) {
            this.most = most;
        }

        /** Goes on with the work. */
        void follow(Vector3f to) {
            if (making == null) {
                if (left <= 0) return;
                if (grid.size > MOST) forget();
                Node now = near(grid, to);
                // Null in the air, on its way over a hole.
                if (now == null || now == goal) return;
                coming = now;
                seen = grid;
                making = new IdentityHashMap<>();
                making.put(now, now);
                planned = new IdentityHashMap<>();
                later = new HashMap<>();
                after = new ArrayDeque<>();
                far = count = 0;
                hopping = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
                open = new ArrayDeque<>(List.of(now));
            }
            if (gait != null) {
                if (!spread()) return;
                doing = planned;
            } else while (left > 0 && !open.isEmpty() && making.size() < most) {
                Node node = open.remove();
                if (pads) for (Node[] pad : thrown(seen)) {
                    // Not to the centimetre: whoever flies chooses a little where they land.
                    if (making.containsKey(pad[0]) || Math.abs(pad[1].x - node.x) > 1 || Math.abs(pad[1].z - node.z) > 1 || Math.abs(pad[1].y - node.y) > 0.4f) continue;
                    making.put(pad[0], node);
                    open.add(pad[0]);
                }
                for (int side = 0; side < SIDES.length; side++) {
                    // What matters is who can come from there to here: nobody climbs what others jump down.
                    Node from = next(seen, node, side);
                    if (from != null && !making.containsKey(from) && next(seen, from, (side + 2) % SIDES.length) == node) {
                        making.put(from, node);
                        open.add(from);
                    }
                }
                if (jump > 0) for (Node from : leaps(seen, node)) {
                    if (making.containsKey(from)) continue;
                    making.put(from, node);
                    hopping.add(from);
                    open.add(from);
                }
            }
            if (gait == null && !open.isEmpty() && making.size() < most) return;
            ready = making;
            hops = hopping;
            known = seen;
            goal = coming;
            making = null;
        }

        /** The same for those who hop, which counts as some steps more. False while there is more to do. */
        private boolean spread() {
            while (left > 0 && making.size() < most) {
                if (open.isEmpty()) {
                    if (after.isEmpty() && later.isEmpty()) return true;
                    // Those of the next step further away.
                    Queue<Node> walked = after;
                    after = open;
                    open = walked;
                    List<Hop> hopped = later.remove(++far);
                    if (hopped != null) for (Hop each : hopped) if (making.putIfAbsent(each.from, each.to) == null) {
                        planned.put(each.from, each);
                        open.add(each.from);
                    }
                    continue;
                }
                // What is known already costs something too.
                if (++count % 8 == 0) left--;
                Node node = open.remove();
                for (int side = 0; side < SIDES.length; side++) {
                    Node from = next(seen, node, side);
                    if (from == null || making.containsKey(from) || next(seen, from, (side + 2) % SIDES.length) != node) continue;
                    making.put(from, node);
                    after.add(from);
                }
                for (Hop each : hops(seen, node)) if (!making.containsKey(each.from)) later.computeIfAbsent(far + HOP + Math.abs(each.from.x - node.x) + Math.abs(each.from.z - node.z), key -> new ArrayList<>()).add(each);
            }
            return making.size() >= most;
        }

        /** The way is made again though the goal is where it was. */
        void again() {
            goal = null;
        }

        /** Whether it got everywhere that there is, and did not give up before. */
        boolean whole() {
            return known != null && ready.size() < most;
        }

        /** Whether there was already a whole look at it. */
        boolean known() {
            return known != null;
        }

        /** The furthest point of the way that can be walked to directly, or null when there is no way. */
        Vector3f from(Vector3f at) {
            if (gait != null) return ahead(at);
            leaps = false;
            Node here = known == null ? null : near(known, at), next = here == null ? null : ready.get(here);
            if (next == null) return null;
            if (hops.contains(here)) {
                leaps = Math.hypot(at.x - here.x * CELL, at.z - here.z * CELL) < NEARLY && Math.abs(at.y - here.y) < 0.3f;
                return leaps ? next.place() : here.place();
            }
            // From between two points a corner may be in the way.
            Vector3f best = straight(at, next.place()) ? next.place() : here.place();
            for (int i = 1; i < AHEAD && ready.get(next) != next && !hops.contains(next); i++) {
                next = ready.get(next);
                if (!straight(at, next.place())) break;
                best = next.place();
            }
            return best;
        }

        /** The same for those with a {@link Gait}. */
        private Vector3f ahead(Vector3f at) {
            hop = null;
            there = narrow = false;
            Node here = known == null ? null : near(known, at), next = here == null ? null : ready.get(here);
            if (next == null) return null;
            if (next == here) {
                there = true;
                return here.place();
            }
            if (doing.containsKey(here)) {
                narrow = true;
                if (Math.hypot(at.x - here.x * CELL, at.z - here.z * CELL) < NEARLY && Math.abs(at.y - here.y) < 0.3f) hop = doing.get(here);
                return here.place();
            }
            narrow = !straight(at, next.place());
            Vector3f best = narrow ? here.place() : next.place();
            boolean corner = narrow;
            narrow |= doing.containsKey(next);
            for (int i = 1; !corner && i < AHEAD && ready.get(next) != next && !doing.containsKey(next); i++) {
                next = ready.get(next);
                if (!straight(at, next.place())) break;
                best = next.place();
                narrow = doing.containsKey(next);
            }
            return best;
        }
    }

    /** {@code most} is how many points it may look at. */
    Trail trail(int most) {
        return new Trail(most);
    }
}
