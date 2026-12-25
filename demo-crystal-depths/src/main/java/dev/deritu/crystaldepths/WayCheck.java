package dev.deritu.crystaldepths;

import dev.deritu.blockgine.blocks.GridSolids;
import dev.deritu.blockgine.editor.EditorHost.Problem;
import dev.deritu.blockgine.logic.Counter;
import dev.deritu.blockgine.logic.Cutscene;
import dev.deritu.blockgine.logic.Hazard;
import dev.deritu.blockgine.logic.LevelLogic;
import dev.deritu.blockgine.logic.Liquid;
import dev.deritu.blockgine.logic.Mover;
import dev.deritu.blockgine.logic.MovingPart;
import dev.deritu.blockgine.logic.Push;
import dev.deritu.blockgine.logic.Pushable;
import dev.deritu.blockgine.logic.PushedBox;
import dev.deritu.blockgine.logic.Relay;
import dev.deritu.blockgine.logic.Script;
import dev.deritu.blockgine.logic.Talker;
import dev.deritu.blockgine.logic.ServerComponent;
import dev.deritu.blockgine.logic.SignalUser;
import dev.deritu.blockgine.logic.Teleporter;
import dev.deritu.blockgine.logic.Timer;
import dev.deritu.blockgine.logic.Trigger;
import dev.deritu.blockgine.logic.Zone;
import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.physics.PhysicsWorld;
import dev.deritu.blockgine.physics.Volume;
import dev.deritu.blockgine.scene.BlockGrid;
import dev.deritu.blockgine.scene.BoxCollider;
import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.script.Builtin;
import dev.deritu.blockgine.script.Program;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import org.joml.Vector3f;

/**
 * Walks through a level without playing it, to find what the players cannot reach. It looks at the floor in small cells, with the
 * boxes and the numbers of the real physics, and always in favour of the players: they are a little thinner than they are, they
 * dodge over gaps, they never burn, and what moves, blows or throws them takes them anywhere on its way. So what it reaches may be out of reach, but what it does not
 * reach surely is, unless luck gave them a bow or a pearl of the End. Things only ever open here: what closes again was open once.
 * Boxes are pushed in the same way, wherever they might go. When everything is within reach it walks again without the water that is too far from any air.
 */
final class WayCheck {
    private static final String BLOCKED = "The players cannot reach it from where they start", UNBEATEN = "The players cannot fight it, so its room is never cleared",
            SOLID = "The players start inside something solid", VOID = "The players start with no floor below, and only fall",
            SCRIPTED = "A script moves things, and nobody knows where to: play the level to the end to know whether the players reach everything", BOXES = "Not everything is within reach without this box, and where it can be pushed to nobody knows: play the level to the end",
            NO_BOX = "Neither the players nor a box can get onto it", HELD = "No box can be pushed onto it, so it stays down only while a player stands on it",
            CORNERED = "Pushed into a corner, this box never gets to {0} again, and no signal takes it back: give it one in Reset",
            DIVE = "The only way here is under water for more than the {0} seconds that the air lasts, even if they swim and dodge without a rest: it takes their health", STRANDED = "With what it can do, this enemy never gets to where the players come into its room: look at how high it jumps, how far it drops, what it climbs and what it does in water",
            TOO_LARGE = "The level is too large to know whether the players reach everything: play it to the end";
    /** How much the steepest ramp to walk on rises in a metre, and a bit more. */
    private static final float STEEP = 1.05f;
    private static final int MAX_LINES = 20, MAX_WORK = 2_000_000, MAX_PLACES = 120_000, MAX_WET = 400_000;
    /** Levels with more square metres than this are seen in larger cells. */
    private static final float LARGE = 12_000, COARSE = 0.35f;
    /** Beyond this, floats are too coarse for the cells. */
    private static final float FAR = 20_000;
    private static final float WIDTH = PlayerMotion.body().width, HEIGHT = PlayerMotion.body().height, TINY = 0.005f;
    /** Metres per second of the fastest enemy that {@link Foe#checked} lets be. */
    private static final float FASTEST = 15;
    /** Zones answer from this much further, so that one inside a gate or a thin wall is never the alarm. */
    private static final float NEAR = 0.35f;
    /** Cells on each side of a chunk. */
    private static final int SIDE = 8;

    /** Given up: the level is too large to be sure of anything. */
    private static final class TooMuch extends RuntimeException {
        final String text;

        TooMuch() {
            this(TOO_LARGE);
        }

        TooMuch(String text) {
            super(null, null, false, false);
            this.text = text;
        }
    }

    /** Something with a mover. */
    private static final class Motion {
        final Mover mover;
        final Vector3f home;
        Motion parent;
        /** Whether its signal may go out, and whether it may come back afterwards. */
        boolean active, returns;
        /** How far it may go to each side, and whether it turns. Scripts add to it. */
        final Vector3f low, high;
        boolean turns, scripted;
        /** The part of that which is of scripts. */
        private final Vector3f least = new Vector3f(), most = new Vector3f();

        /** A script takes it that far from where its mover has it. */
        void shift(Vector3f by) {
            low.sub(least);
            high.sub(most);
            low.add(least.min(by));
            high.add(most.max(by));
        }

        Motion(Mover mover) {
            this.mover = mover;
            low = new Vector3f(mover.moveX, mover.moveY, mover.moveZ).min(new Vector3f());
            high = new Vector3f(mover.moveX, mover.moveY, mover.moveZ).max(new Vector3f());
            turns = mover.turn != 0;
            home = mover.entity().worldMatrix().getTranslation(new Vector3f());
        }
    }

    private static final class Solid {
        final Box box;
        final boolean follows;
        /** What carries it, or null. */
        final Motion carrier;
        /** One that opens, breaks or moves no longer blocks, but it can still be stood on. */
        boolean blocks = true;

        Solid(Box box, boolean follows, Motion carrier) {
            this.box = box;
            this.follows = follows;
            this.carrier = carrier;
        }
    }

    /** A place where something happens when the players get there. */
    private static final class Spot {
        /** Either a box or a circle. Most circles do not look at the height, as the rules do. */
        Box box;
        float x, z, radius, low = Float.NEGATIVE_INFINITY, high = Float.POSITIVE_INFINITY;
        float near = NEAR;
        boolean reached;
        /** The highest place of the players in it, and the one already used, for what carries them. */
        float best = Float.NEGATIVE_INFINITY, used = Float.NEGATIVE_INFINITY;
        boolean carries;
        /** What it is the place of, or null. */
        Medium medium;

        Spot(Box box) {
            this.box = box;
        }

        Spot(float x, float z, float radius) {
            this.x = x;
            this.z = z;
            // A radius from the file may be anything.
            this.radius = Float.isFinite(radius) ? Math.clamp(radius, 0, 100) : 100;
        }

        Box area() {
            return box != null ? box : new Box(x - radius, -FAR, z - radius, x + radius, FAR, z + radius);
        }
    }

    /**
     * What is over a point of the floor: from where to where the feet may be, and what can be stood on. Each top also has the highest
     * place of the same box, which is another one only when it is too steep to walk up, and whether it is part of a ramp.
     */
    private record Column(float[] low, float[] high, float[] tops, float[] whole, boolean[] leans) {}

    private static final class State {
        int run;
        /** One bit for each top already stood on. */
        final long[] seen = new long[SIDE * SIDE];
        /** The highest that somebody has been in each cell. */
        final float[] top = new float[SIDE * SIDE];
        boolean any;
    }

    private static final class Chunk {
        final int cx, cz;
        final List<Solid> solids = new ArrayList<>();
        final List<Spot> spots = new ArrayList<>();
        boolean ready;
        Column[] columns = new Column[SIDE * SIDE];
        /** Most cells of a chunk are the same, so they share it. By what blocks and what holds. */
        final Map<List<Long>, Column> shared = new HashMap<>();
        final State[] states = new State[2];
        final int[] airRun = new int[SIDE * SIDE];
        final int[][] air = new int[SIDE * SIDE][];

        Chunk(int cx, int cz) {
            this.cx = cx;
            this.cz = cz;
        }

        State state(int slot, int run) {
            State state = states[slot];
            if (state == null || state.run != run) {
                states[slot] = state = new State();
                state.run = run;
                Arrays.fill(state.top, Float.NEGATIVE_INFINITY);
            }
            return state;
        }
    }

    /** Cells with a number, without an object for each one. */
    private static final class Pile {
        Chunk[] chunks = new Chunk[16];
        int[] cells = new int[16], numbers = new int[16];
        int size;

        void add(Chunk chunk, int cell, int number) {
            if (size == chunks.length) {
                chunks = Arrays.copyOf(chunks, size * 2);
                cells = Arrays.copyOf(cells, size * 2);
                numbers = Arrays.copyOf(numbers, size * 2);
            }
            chunks[size] = chunk;
            cells[size] = cell;
            numbers[size++] = number;
        }
    }

    /** Water, lava, a wind, a pad or a ladder. In the first two and in the last one they go up and down as they want. */
    private final class Medium {
        final Volume.Kind kind;
        /** Null if it is made of blocks. */
        final Zone zone;
        final Motion carrier;
        final Vector3f push;
        final List<String> on;
        final Spot spot;
        /** How high they get out of it. */
        final float over;
        boolean active;
        /** Those who are in it, and one bit for each cell where they have been. */
        Leap leap;
        /** The cells from which they came into it. */
        final Pile entered = new Pile();
        final Map<Chunk, long[]> been = new IdentityHashMap<>();

        Medium(Volume.Kind kind, Box box, Zone zone, Motion carrier, Vector3f push, List<String> on) {
            this.kind = kind;
            this.zone = zone;
            this.carrier = carrier;
            this.push = push;
            this.on = on;
            spot = new Spot(box);
            spot.near = 0;
            spot.carries = true;
            spot.medium = this;
            over = (kind.liquid() ? PhysicsWorld.OUT : 0) + rise();
        }

        boolean swims() {
            return kind.liquid() || kind == Volume.Kind.LADDER;
        }

        /** How high its push takes somebody who leaves it. */
        float rise() {
            // Who weighs less than usual gets higher, and the enemies weigh the usual.
            return push.y > 0 ? push.y * push.y / 2 / Math.min(pull, -PhysicsWorld.GRAVITY) : 0;
        }

        /** Whether that cell is new. */
        boolean mark(Chunk chunk, int cell) {
            long[] cells = been.computeIfAbsent(chunk, key -> new long[1]);
            long before = cells[0];
            return (cells[0] |= 1L << cell) != before;
        }
    }

    /** Those who leave the floor from the same height, and where they are at first. */
    private static final class Leap {
        final float low, y;
        final Pile from = new Pile();
        /** Where they do not fall, or null. */
        Medium medium;
        /** Metres that they fly before they begin to fall, and how much faster than others they go. */
        float free, fast = 1;
        int done;
        float minX = Float.MAX_VALUE, minZ = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;

        Leap(float low, float y) {
            this.low = low;
            this.y = y;
        }
    }

    private static final class Fighter {
        final Entity entity;
        final Vector3f at;
        final int room;
        final List<String> on;
        final boolean golem;
        final float width, height;
        final Spot blow;
        List<String> sends = List.of();
        boolean beaten;

        Fighter(Entity entity, int room, List<String> on, boolean golem, float width, float height) {
            this.entity = entity;
            this.room = room;
            this.on = on;
            this.golem = golem;
            this.width = width;
            this.height = height;
            at = entity.worldMatrix().getTranslation(new Vector3f());
            blow = new Spot(at.x, at.z, CrystalDepthsGame.SPIN_RADIUS + width / 2);
        }
    }

    /** Where players are put, and how high they may be there. */
    private record Arrival(Box area, float[] highest) {}

    private record Zoned<T extends Zone>(T zone, Motion carrier, Spot spot) {}

    /** Something that the players should reach. The lower order goes first among those of a room. */
    private record Target(Entity entity, String text, int room, int order, BooleanSupplier reached, Runnable grant) {}

    /** Everybody who walks from some place: the players, or an enemy that looks for them. */
    private final class Walk {
        final int slot, run;
        final Pile stands = new Pile();
        final Map<Float, Leap> edges = new TreeMap<>();
        /** Jumps that did not begin at an edge: arrivals and rides. */
        final List<Leap> others = new ArrayList<>();
        boolean abyss, stood, met;
        /** How much wider than a player it is: a wide body stays on the edge for longer. */
        float wider;
        float maxX = Float.NEGATIVE_INFINITY;

        Walk(int slot, int run) {
            this.slot = slot;
            this.run = run;
        }

        void drain() {
            for (boolean more = true; more && !met; ) {
                while (stands.size > 0 && !met) {
                    int last = --stands.size;
                    walk(stands.chunks[last], stands.cells[last], stands.numbers[last]);
                }
                more = false;
                // From the highest: it reaches the most.
                for (Leap leap : List.copyOf(((TreeMap<Float, Leap>) edges).descendingMap().values())) {
                    if (leap.done == leap.from.size) continue;
                    fly(leap, leap.done);
                    more = true;
                }
                for (Leap leap : List.copyOf(others)) {
                    if (leap.done == leap.from.size) continue;
                    fly(leap, leap.done);
                    more = true;
                }
            }
        }

        void stand(Chunk chunk, int cell, int top) {
            State state = chunk.state(slot, run);
            if ((state.seen[cell] & 1L << top) != 0) return;
            state.seen[cell] |= 1L << top;
            stood = true;
            stands.add(chunk, cell, top);
        }

        private void walk(Chunk chunk, int cell, int top) {
            work(1);
            Column column = column(chunk, cell);
            float y = column.tops[top];
            boolean leans = column.leans[top];
            // The body is anywhere in the cell, and so the ramp under it is not always that high.
            touch(chunk, cell, leans ? y - 1.5f * size : y, y);
            if (jump > 0 && slot == 0) high(chunk, cell, y);
            if (slot == 0 && rooms.free() && Long.bitCount(visited) < rooms.count()) {
                work(1 + rooms.places().size() / 8);
                visited |= 1L << rooms.at(x(chunk, cell), y, z(chunk, cell));
            }
            boolean edge = false;
            for (int side = 0; side < 5; side++) {
                Chunk to = chunk;
                int x = (cell & SIDE - 1) + (side == 1 ? 1 : side == 2 ? -1 : 0), z = cell / SIDE + (side == 3 ? 1 : side == 4 ? -1 : 0);
                if (x < 0 || x == SIDE || z < 0 || z == SIDE) {
                    to = chunk(chunk.cx + Math.floorDiv(x, SIDE), chunk.cz + Math.floorDiv(z, SIDE));
                    x &= SIDE - 1;
                    z &= SIDE - 1;
                }
                int next = z * SIDE + x;
                Column there = column(to, next);
                for (int gap = 0; gap < there.low.length; gap++) {
                    if (there.low[gap] > y + step + TINY || there.high[gap] < y - TINY) continue;
                    boolean held = false;
                    for (int i = 0; i < there.tops.length; i++) {
                        float other = there.tops[i];
                        if (other < deep || other < there.low[gap] - TINY || other > Math.min(there.high[gap], y + step) + TINY || other > y + TINY && there.whole[i] > y + step + TINY) continue;
                        stand(to, next, i);
                        held |= other >= y - (leans ? size * STEEP : 0) - TINY;
                    }
                    edge |= !held && side > 0;
                }
            }
            if (!edge) return;
            // Every cell of a ramp has its own height: those that are almost the same go together, from the highest.
            float from = leans ? (float) Math.ceil(y * 8) / 8 : y;
            source(edges.computeIfAbsent(from, key -> new Leap(leans ? from - 0.125f : from, from)), chunk, cell);
        }

        void source(Leap leap, Chunk chunk, int cell) {
            float x = x(chunk, cell), z = z(chunk, cell);
            leap.from.add(chunk, cell, 0);
            leap.minX = Math.min(leap.minX, x);
            leap.maxX = Math.max(leap.maxX, x);
            leap.minZ = Math.min(leap.minZ, z);
            leap.maxZ = Math.max(leap.maxZ, z);
        }

        /** Through the air from a height. The number of a cell is the shortest way until there, and with it the height. */
        private void fly(Leap leap, int first) {
            int id = ++runs;
            List<Pile> byWay = new ArrayList<>();
            for (int i = first; i < leap.from.size; i++) {
                Chunk chunk = leap.from.chunks[i];
                int cell = leap.from.cells[i];
                Column column = column(chunk, cell);
                for (int gap = 0; gap < column.low.length; gap++) {
                    if (column.low[gap] <= leap.y + step + TINY && column.high[gap] >= leap.low - TINY) reach(id, byWay, chunk, cell, gap, column, 0);
                }
            }
            leap.done = leap.from.size;
            for (int way = 0; way < byWay.size() && !met; way++) {
                Pile now = byWay.get(way);
                for (int i = 0; now != null && i < now.size && !met; i++) {
                    Chunk chunk = now.chunks[i];
                    int cell = now.cells[i], gap = now.numbers[i];
                    if (chunk.air[cell][gap] < way) continue;
                    work(1);
                    Column column = column(chunk, cell);
                    float y = leap.y - drop(leap, way), low = column.low[gap], high = column.high[gap];
                    touch(chunk, cell, Math.max(low, deep), Math.max(low, Math.min(high, y)));
                    for (int top = 0; top < column.tops.length; top++) {
                        float other = column.tops[top];
                        if (other >= deep && other >= low - TINY && other <= Math.min(high, y + step) + TINY && (other <= y + TINY || column.whole[top] <= y + step + TINY)) stand(chunk, cell, top);
                    }
                    abyss |= low < deep;
                    if (y < deep) continue;
                    for (int side = 0; side < 9; side++) {
                        if (side == 4) continue;
                        int dx = side % 3 - 1, dz = side / 3 - 1, x = (cell & SIDE - 1) + dx, z = cell / SIDE + dz;
                        Chunk to = chunk;
                        if (x < 0 || x == SIDE || z < 0 || z == SIDE) {
                            int cx = chunk.cx + Math.floorDiv(x, SIDE), cz = chunk.cz + Math.floorDiv(z, SIDE);
                            // Out there is nothing.
                            if (cx < minCx || cx > maxCx || cz < minCz || cz > maxCz) continue;
                            to = chunk(cx, cz);
                            x &= SIDE - 1;
                            z &= SIDE - 1;
                        }
                        int next = z * SIDE + x;
                        boolean held = way == 0 && leap.medium != null && WayCheck.over(leap.medium.spot.box, x(to, next), z(to, next), holds);
                        if (held) leap.medium.mark(to, next);
                        int later = held ? 0 : way + (dx != 0 && dz != 0 ? 7 : 5);
                        Column there = column(to, next);
                        float then = leap.y - drop(leap, later);
                        for (int other = 0; other < there.low.length; other++) {
                            if (there.low[other] > then + step + TINY || there.high[other] < low - TINY || held && there.low[other] > high + step + TINY) continue;
                            // Under something low only once they have fallen enough.
                            int when = held || there.high[other] >= then ? later : Math.max(later, way(leap.y - there.high[other]));
                            reach(id, byWay, to, next, other, there, when);
                        }
                    }
                }
            }
        }

        private float drop(Leap leap, int way) {
            return drop(leap.free == 0 && leap.fast == 1 ? way : (int) (Math.max(0, way * unit() - leap.free) / leap.fast / unit()));
        }

        /** Enemies do not dodge, but one of the player may run faster than that, and push the others. */
        private float drop(int way) {
            if (slot == 0) return fallen(way);
            float seconds = Math.max(0, way * unit() - size * 1.5f - wider) / FASTEST;
            return -PhysicsWorld.GRAVITY / 2 * seconds * seconds;
        }

        private static void reach(int id, List<Pile> byWay, Chunk chunk, int cell, int gap, Column column, int way) {
            if (chunk.airRun[cell] != id) {
                chunk.airRun[cell] = id;
                chunk.air[cell] = new int[column.low.length];
                Arrays.fill(chunk.air[cell], Integer.MAX_VALUE);
            }
            if (chunk.air[cell][gap] <= way) return;
            chunk.air[cell][gap] = way;
            while (byWay.size() <= way) byWay.add(null);
            if (byWay.get(way) == null) byWay.set(way, new Pile());
            byWay.get(way).add(chunk, cell, gap);
        }

        /** What somebody touches at the top of a jump, as far up as there is room. It does not count as a place where they were. */
        private void high(Chunk chunk, int cell, float y) {
            Column column = column(chunk, cell);
            float x = x(chunk, cell), z = z(chunk, cell);
            for (int gap = 0; gap < column.low.length; gap++) {
                if (column.low[gap] > y + TINY || column.high[gap] < y - TINY) continue;
                for (Spot spot : chunk.spots) spot(spot, chunk, cell, x, z, y, Math.min(y + jump, column.high[gap]));
                for (Spot spot : wideSpots) spot(spot, chunk, cell, x, z, y, Math.min(y + jump, column.high[gap]));
            }
        }

        /** Somebody is in a cell, with the feet anywhere between two heights. */
        private void touch(Chunk chunk, int cell, float low, float high) {
            State state = chunk.state(slot, run);
            state.top[cell] = Math.max(state.top[cell], high);
            boolean fresh = !state.any;
            state.any = true;
            float x = x(chunk, cell), z = z(chunk, cell);
            maxX = Math.max(maxX, x + size);
            List<Spot> spots = chunk.spots;
            for (int i = 0; i < spots.size(); i++) spot(spots.get(i), chunk, cell, x, z, low, high);
            for (int i = 0; i < wideSpots.size(); i++) spot(wideSpots.get(i), chunk, cell, x, z, low, high);
            // An enemy only has to come close, or to fall.
            if (slot == 1) met |= abyss || low <= deep || fresh && playersNear(chunk, CrystalDepthsGame.SPIN_RADIUS + (WIDTH + wider) / 2);
        }

        private void spot(Spot spot, Chunk chunk, int cell, float x, float z, float low, float high) {
            if (slot == 1 ? !spot.carries : spot.medium != null ? false : spot.carries ? spot.best >= high : spot.reached) return;
            work(1);
            if (spot.box == null) {
                if (high + HEIGHT + 0.05f < spot.low || low - 0.05f > spot.high || Math.hypot(x - spot.x, z - spot.z) > spot.radius + size) return;
            } else {
                float wide = 2 * (holds + spot.near);
                if (high + HEIGHT + 0.05f < spot.box.minY() || low - 0.05f > spot.box.maxY() || !spot.box.over(Box.centered(x, 0, z, wide, 1, wide))) return;
            }
            // Nobody knows where something that moves takes an enemy.
            if (slot == 1) met |= spot.carries;
            else {
                spot.reached = true;
                // Over a pad nobody is thrown again.
                spot.best = Math.max(spot.best, spot.medium == null ? high : Math.min(high, spot.box.maxY()));
                if (spot.medium != null && spot.medium.mark(chunk, cell)) {
                    spot.medium.entered.add(chunk, cell, 0);
                    if (spot.medium.leap != null) source(spot.medium.leap, chunk, cell);
                }
            }
        }
    }

    private final Scene scene;
    private final Rooms rooms;
    private final List<Problem> problems = new ArrayList<>();
    private final Map<Long, Chunk> chunks = new HashMap<>();
    /** What covers so much that it is not worth writing in every chunk. */
    private final List<Solid> wideSolids = new ArrayList<>();
    private final List<Spot> wideSpots = new ArrayList<>();
    /** Metres of a cell, half of the body where it surely is, and half of it where it may be. */
    private float size, sure, holds;
    /** What they walk up: more in a level made of blocks. */
    private float step = PhysicsWorld.STEP_HEIGHT;
    /** Metres that they jump, which are in {@link #step} too, and the seconds until they are up there. */
    private float jump, rising;
    /** How fast the heroes of the game walk, how fast they come down, and whether they dodge, see {@link GameRules}. */
    private float walk = PlayerMotion.SPEED, pull = -PhysicsWorld.GRAVITY;
    private boolean dodges = true;
    /** Whether nobody attacks there. */
    private boolean peace;
    private int minCx = Integer.MAX_VALUE, minCz = Integer.MAX_VALUE, maxCx = Integer.MIN_VALUE, maxCz = Integer.MIN_VALUE;
    private int work, runs;
    private int most = MAX_WORK;
    private boolean coarse;
    /** What {@link #fallen} has worked out already. */
    private float[] falls = new float[0];

    private final List<Solid> solids = new ArrayList<>();
    private final Map<Entity, Motion> motions = new IdentityHashMap<>();
    private final Map<Solid, Spot> rides = new IdentityHashMap<>();
    private final List<Medium> media = new ArrayList<>();
    private final List<Shoved> boxes = new ArrayList<>();
    /** The heights at which somebody stood on one already, with the cells. */
    private final Map<Float, Set<Long>> aboard = new HashMap<>();
    /** Solid boxes that are not looked at here, because they go away. */
    private final List<Box> passing = new ArrayList<>();
    /** The triggers that some box may hold down. */
    private final Set<Zoned<Trigger>> pressed = Collections.newSetFromMap(new IdentityHashMap<>());
    /** How many more places of boxes are looked at. */
    private int places = MAX_PLACES, shoves;
    /** Whether it follows the boxes at all. */
    private boolean pushed = true;
    /** One that does nothing, to know what it is for, or null. */
    private Trigger withheld;
    /** Heights, from and to, where nobody gets to alive in each cell of a chunk, or null. */
    private Map<Long, float[][]> drowned;
    private final List<Arrival> arrivals = new ArrayList<>();
    private final Map<Integer, Solid> doors = new HashMap<>();
    private final List<Zoned<Trigger>> triggers = new ArrayList<>();
    private final List<Zoned<Teleporter>> teleporters = new ArrayList<>();
    private final List<Zoned<Checkpoint>> checkpoints = new ArrayList<>();
    private final List<Zoned<Hazard>> hazards = new ArrayList<>();
    private final Map<Pickup, Spot> items = new LinkedHashMap<>();
    private final List<Fighter> fighters = new ArrayList<>();
    private final List<Target> targets = new ArrayList<>();
    private final Set<String> signals = new HashSet<>();
    /** Relays, counters and timers whose signal has not gone out yet. */
    private final List<Component> waiting = new ArrayList<>();
    private final Set<Object> done = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Walk players = new Walk(0, 0);
    /** Whose way it looks for, from 1, or 0 where all begin at the start. */
    private int team;
    /** The mark where the players start, or null. */
    private Entity start;
    /** As in the rules: whoever is below falls. With areas, below the lowest of all the rooms. */
    private final float deep;
    /** Rooms whose door is open, and where whoever falls comes back. */
    private int opened, returned;
    /** The same with areas, where they have no order: one bit for each room where the players have been, that is empty, and where they come back. */
    private long visited, emptied, back;
    private boolean lastCleared, rode, plugins, changed, falling;
    /** Whether a script sends signals that nobody knows, and whether it hurts somebody. */
    private boolean unknown, wounds;
    /** How the enemies that scripts may hurt begin to be called, in small letters. */
    private final Set<String> hit = new HashSet<>();

    private WayCheck(Scene scene, Rooms rooms) {
        this.scene = scene;
        this.rooms = rooms;
        deep = rooms.floor() - Rooms.DEEP;
    }

    /** Every text that a problem may have, for the test of the translations. */
    static List<String> texts() {
        return List.of(BLOCKED, UNBEATEN, SOLID, VOID, TOO_LARGE, SCRIPTED, BOXES, NO_BOX, HELD, CORNERED, DIVE, STRANDED);
    }

    /** {@code told} are the problems that the level has already: what they explain is not said again. */
    static List<Problem> of(Scene scene, Rooms rooms, Collection<Problem> told) {
        return of(scene, rooms, told, List.of());
    }

    /** {@code given} are signals that something out of the level may send. */
    static List<Problem> of(Scene scene, Rooms rooms, Collection<Problem> told, List<String> given) {
        return of(scene, rooms, told, given, OwnFoes.USUAL);
    }

    /** {@code own} are the enemies of the game that those of the level may be. */
    static List<Problem> of(Scene scene, Rooms rooms, Collection<Problem> told, List<String> given, OwnFoes own) {
        List<Problem> all = new ArrayList<>();
        // Each team begins somewhere else, and has to get to what the others have.
        for (int team = Math.min(1, teams(scene)); team <= teams(scene); team++) more(all, of(scene, rooms, told, given, true, false, team));
        all.addAll(stranded(scene, rooms, told, own));
        return all;
    }

    /** Those that jump or climb and still never come. One that shoots may be meant to be out of reach. */
    private static List<Problem> stranded(Scene scene, Rooms rooms, Collection<Problem> told, OwnFoes own) {
        List<Problem> all = new ArrayList<>();
        FoeWays ways = new FoeWays(scene);
        if (scene.all(Goal.class).stream().anyMatch(goal -> goal.noFighting)) return all;
        for (Foe foe : scene.all(Foe.class)) {
            if (all.size() == MAX_LINES || told.stream().anyMatch(problem -> problem.entity() == foe.entity())) continue;
            GameFoe made = Foe.text(foe.kind).isBlank() ? null : own.find(foe.kind);
            if (made == null ? foe.shoots : made.moves.stream().noneMatch(attack -> attack.move().close())) continue;
            if (Boolean.FALSE.equals(comes(foe, rooms, made, ways))) all.add(new Problem(STRANDED, List.of(), false, foe.entity()));
        }
        return all;
    }

    /** Null for one that only walks, and when nobody knows. */
    private static Boolean comes(Foe foe, Rooms rooms, GameFoe made, FoeWays ways) {
        Gait gait = made == null ? Gait.of(foe.checked()) : Gait.of(made);
        Vector3f at = foe.entity().worldMatrix().getTranslation(new Vector3f());
        try {
            if (gait == null || !at.isFinite()) return null;
            int room = rooms.of(foe.entity());
            boolean sure = true;
            // One team that it gets to is enough.
            for (Vector3f from : begins(foe.entity().scene(), rooms, room)) {
                Boolean comes = ways.comes(gait, at, from);
                if (Boolean.TRUE.equals(comes)) return true;
                sure &= comes != null;
            }
            return sure ? false : null;
        } catch (IllegalArgumentException e) {
            // Numbers that the rules refuse, which is already told.
            return null;
        }
    }

    /** Where the players come into a room: its entrance, unless all the teams have a place somewhere else, and the places of the teams that are in it. */
    private static List<Vector3f> begins(Scene scene, Rooms rooms, int room) {
        List<Vector3f> all = new ArrayList<>();
        int teams = teams(scene);
        List<TeamPlace> places = scene.all(TeamPlace.class).stream().filter(place -> place.team >= 1 && place.team <= teams).toList();
        for (TeamPlace place : places) if (rooms.of(place.entity()) == room) all.add(CrystalDepthsGame.place(place.entity()));
        if (room > 0 || all.isEmpty() || places.stream().map(place -> place.team).distinct().count() < teams) all.add(rooms.entrance(room));
        return all;
    }

    private static int teams(Scene scene) {
        return Sides.of(scene).size();
    }

    private static void more(List<Problem> all, List<Problem> found) {
        for (Problem problem : found) if (all.stream().noneMatch(old -> old.entity() == problem.entity() && old.text().equals(problem.text()))) all.add(problem);
    }

    private static List<Problem> of(Scene scene, Rooms rooms, Collection<Problem> told, List<String> given, boolean pushed, boolean coarse, int team) {
        WayCheck check = new WayCheck(scene, rooms);
        check.pushed = pushed;
        check.team = team;
        check.coarse = coarse;
        check.signals.addAll(given);
        try {
            check.prepare(told);
            check.look();
            if (check.problems.isEmpty()) check.again(told, given);
        } catch (TooMuch e) {
            // Without following its boxes it may be small enough.
            if (pushed && !check.boxes.isEmpty() && e.text.equals(TOO_LARGE)) return of(scene, rooms, told, given, false, coarse, team);
            // In larger cells there are three times less of them.
            if (e.text.equals(TOO_LARGE) && check.size > 0 && check.size < COARSE) return of(scene, rooms, told, given, pushed, true, team);
            // What was found until here is still true.
            check.problems.add(new Problem(e.text, List.of(), false, null));
        } catch (IllegalArgumentException e) {
            // Numbers that the rules refuse, which is already told.
        }
        return check.problems;
    }

    /** The same, for the tests, however long it takes. It fails where the other one gives up. */
    static List<Problem> all(Scene scene, Rooms rooms) {
        List<Problem> all = new ArrayList<>();
        for (int team = Math.min(1, teams(scene)); team <= teams(scene); team++) more(all, all(scene, rooms, team));
        return all;
    }

    private static List<Problem> all(Scene scene, Rooms rooms, int team) {
        WayCheck check = new WayCheck(scene, rooms);
        check.team = team;
        check.most = Integer.MAX_VALUE;
        check.prepare(List.of());
        check.look();
        if (check.problems.isEmpty()) check.again(List.of(), List.of());
        check.problems.addAll(stranded(scene, rooms, List.of(), OwnFoes.USUAL));
        return check.problems;
    }

    /** The same walk, for the tests: whether it thinks that somebody may be there. Null if it gives up. */
    static WayCheck walked(Scene scene) {
        WayCheck check = new WayCheck(scene, Rooms.of(scene));
        try {
            check.prepare(List.of());
            check.settle();
            return check;
        } catch (TooMuch e) {
            return null;
        }
    }

    boolean been(float x, float y, float z) {
        int cx = chunkAt(x), cz = chunkAt(z);
        // It does not follow anybody out there, where nothing is.
        if (cx < minCx || cx > maxCx || cz < minCz || cz > maxCz) return true;
        Chunk chunk = chunks.get(key(cx, cz));
        return chunk != null && chunk.states[0] != null && y <= chunk.states[0].top[inChunk(new Vector3f(x, y, z))] + step + 0.01f;
    }

    /** The same for a box that stands somewhere. */
    boolean taken(Entity entity, float x, float y, float z) {
        for (Shoved box : boxes) {
            if (box.box.entity() != entity) continue;
            if (box.course.wild) return true;
            float near = size / 2 + 0.01f;
            for (Place at : box.course.places) if (Math.abs(at.x - x) <= near && Math.abs(at.z - z) <= near && y > at.low - 0.03f && y < at.y + 0.03f) return true;
        }
        return false;
    }

    /** For the tests: whether it gave up on a box. */
    boolean wild() {
        return lost() != null;
    }

    private void work(int more) {
        if ((work += more) > most) throw new TooMuch();
    }

    // ---- The floor ----

    private float x(Chunk chunk, int cell) {
        return (chunk.cx * SIDE + (cell & SIDE - 1)) * size;
    }

    private float z(Chunk chunk, int cell) {
        return (chunk.cz * SIDE + cell / SIDE) * size;
    }

    private static long key(int cx, int cz) {
        return (long) cx << 32 | cz & 0xffffffffL;
    }

    private Chunk chunk(int cx, int cz) {
        Chunk chunk = chunks.get(key(cx, cz));
        if (chunk == null) {
            work(8);
            chunks.put(key(cx, cz), chunk = new Chunk(cx, cz));
        }
        return chunk;
    }

    private int chunkAt(float at) {
        return Math.floorDiv(cell(at), SIDE);
    }

    /** The sides of a box as it is seen from above, also if it is turned. */
    private static Box around(Box box) {
        if (box.yaw() == 0) return box;
        float cos = Math.abs((float) Math.cos(box.yaw())), sin = Math.abs((float) Math.sin(box.yaw())), w = box.maxX() - box.minX(), d = box.maxZ() - box.minZ();
        float x = (cos * w + sin * d) / 2, z = (sin * w + cos * d) / 2;
        return new Box(box.centerX() - x, box.minY(), box.centerZ() - z, box.centerX() + x, box.maxY(), box.centerZ() + z);
    }

    /** Writes something in the chunks that it may touch, or in {@code wide} if they are too many. */
    private <T> void index(T what, Box box, float margin, Function<Chunk, List<T>> list, List<T> wide) {
        Box around = around(box);
        int x0 = chunkAt(around.minX() - margin), x1 = chunkAt(around.maxX() + margin), z0 = chunkAt(around.minZ() - margin), z1 = chunkAt(around.maxZ() + margin);
        widen(x0, z0, x1, z1);
        if ((long) (x1 - x0 + 1) * (z1 - z0 + 1) > 2000) {
            if (!wide.contains(what)) wide.add(what);
            return;
        }
        for (int cx = x0; cx <= x1; cx++) {
            for (int cz = z0; cz <= z1; cz++) {
                List<T> here = list.apply(chunk(cx, cz));
                if (!here.contains(what)) here.add(what);
            }
        }
    }

    /** The level reaches at least these chunks. */
    private void widen(int x0, int z0, int x1, int z1) {
        minCx = Math.min(minCx, x0 - 1);
        maxCx = Math.max(maxCx, x1 + 1);
        minCz = Math.min(minCz, z0 - 1);
        maxCz = Math.max(maxCz, z1 + 1);
    }

    private void index(Spot spot) {
        index(spot, spot.area(), holds + spot.near + size, chunk -> chunk.spots, wideSpots);
    }

    private static boolean over(Box box, float x, float z, float half) {
        if (box.yaw() == 0) return box.minX() < x + half && box.maxX() > x - half && box.minZ() < z + half && box.maxZ() > z - half && (box.lean() == null || box.top(x, z, half) > Float.NEGATIVE_INFINITY);
        return box.over(Box.centered(x, 0, z, half * 2, 1, half * 2));
    }

    private Column column(Chunk chunk, int cell) {
        if (chunk.columns[cell] != null) return chunk.columns[cell];
        Column column = built(chunk, cell);
        float[][] wet = drowned == null ? null : drowned.get(key(chunk.cx, chunk.cz));
        if (wet == null || wet[cell] == null) return column;
        float[] low = new float[column.low.length], high = new float[low.length];
        int gaps = 0;
        for (int gap = 0; gap < low.length; gap++) {
            boolean out = false;
            // What has not opened yet only makes them smaller.
            for (int i = 0; i < wet[cell].length; i += 2) out |= column.low[gap] >= wet[cell][i] - TINY && column.high[gap] <= wet[cell][i + 1] + TINY;
            if (out) continue;
            low[gaps] = column.low[gap];
            high[gaps++] = column.high[gap];
        }
        return chunk.columns[cell] = new Column(Arrays.copyOf(low, gaps), Arrays.copyOf(high, gaps), column.tops, column.whole, column.leans);
    }

    private Column built(Chunk chunk, int cell) {
        Column column;
        if (!chunk.ready) {
            chunk.ready = true;
            chunk.solids.addAll(wideSolids);
        }
        float x = x(chunk, cell), z = z(chunk, cell);
        int count = chunk.solids.size();
        work(1 + count / 8);
        long walls = 0, floors = 0;
        boolean ramps = false;
        List<Solid> walling = count > 64 ? new ArrayList<>() : null, holding = count > 64 ? new ArrayList<>() : null;
        for (int i = 0; i < count; i++) {
            Solid solid = chunk.solids.get(i);
            if (!over(solid.box, x, z, holds)) continue;
            boolean wall = solid.blocks && over(solid.box, x, z, sure);
            ramps |= solid.box.lean() != null;
            if (walling == null) {
                floors |= 1L << i;
                if (wall) walls |= 1L << i;
            } else {
                holding.add(solid);
                if (wall) walling.add(solid);
            }
        }
        if (walling != null) return chunk.columns[cell] = column(walling, holding, x, z);
        List<Long> key = List.of(walls, floors);
        // A ramp is not as high in one cell as in the next.
        column = ramps ? null : chunk.shared.get(key);
        if (column == null) {
            walling = new ArrayList<>();
            holding = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                if ((floors & 1L << i) != 0) holding.add(chunk.solids.get(i));
                if ((walls & 1L << i) != 0) walling.add(chunk.solids.get(i));
            }
            column = column(walling, holding, x, z);
            if (!ramps) chunk.shared.put(key, column);
        }
        return chunk.columns[cell] = column;
    }

    /** A box as it is in one cell. */
    private record Piece(float bottom, float top, float whole, boolean leans) {}

    private static Piece piece(Solid solid, float x, float z, float half) {
        Box box = solid.box;
        if (box.lean() == null) return new Piece(box.minY(), box.maxY(), box.maxY(), false);
        float top = box.top(x, z, half);
        return new Piece(box.bottom(x, z, half), top, box.walkable(x, z, half) ? top : box.maxY(), true);
    }

    private Column column(List<Solid> walls, List<Solid> floors, float x, float z) {
        Piece[] holding = new Piece[floors.size()];
        for (int i = 0; i < holding.length; i++) holding[i] = piece(floors.get(i), x, z, holds);
        Arrays.sort(holding, (a, b) -> a.top != b.top ? Float.compare(a.top, b.top) : Float.compare(a.whole, b.whole));
        float[] tops = new float[holding.length], whole = new float[holding.length];
        boolean[] leans = new boolean[holding.length];
        int different = 0;
        for (Piece each : holding) {
            if (different > 0 && each.top == tops[different - 1]) continue;
            tops[different] = each.top;
            whole[different] = each.whole;
            leans[different++] = each.leans;
        }
        // One bit for each. The tops never change, so the bits stay good when something opens.
        if (different > 64) throw new TooMuch();
        Piece[] walling = new Piece[walls.size()];
        for (int i = 0; i < walling.length; i++) walling[i] = piece(walls.get(i), x, z, sure);
        Arrays.sort(walling, (a, b) -> Float.compare(a.bottom, b.bottom));
        float[] low = new float[walling.length + 1], high = new float[walling.length + 1];
        int gaps = 0;
        float free = Float.NEGATIVE_INFINITY;
        for (Piece each : walling) {
            float until = each.bottom - HEIGHT;
            if (until >= free - TINY) {
                low[gaps] = free;
                high[gaps++] = until;
            }
            free = Math.max(free, each.top);
        }
        low[gaps] = free;
        high[gaps++] = Float.POSITIVE_INFINITY;
        return new Column(Arrays.copyOf(low, gaps), Arrays.copyOf(high, gaps), Arrays.copyOf(tops, different), Arrays.copyOf(whole, different), Arrays.copyOf(leans, different));
    }

    /** Metres of one unit of the way through the air: five cross a cell and seven its diagonal. That way round is up to 8% longer than the straight one. */
    private float unit() {
        return size * 0.924f / 5;
    }

    /** How far somebody has fallen at least after so much way through the air, with a dodge whenever there may be one. */
    private float fallen(int way) {
        if (way >= falls.length) {
            int from = falls.length;
            falls = Arrays.copyOf(falls, Math.max(way + 1, from * 2));
            for (int i = from; i < falls.length; i++) falls[i] = fall(i);
        }
        return falls[way];
    }

    private float fall(int way) {
        // The cells may hide this much between where somebody is and where it is written.
        float metres = Math.max(0, way * unit() - size * 1.5f);
        // One tick more than the dodge lasts, also with slow ticks.
        float dodge = dodges ? PlayerMotion.DODGE_SECONDS + 0.05f : 0, fast = dodge * PlayerMotion.DODGE_SPEED, each = fast + (PlayerMotion.DODGE_REST - dodge) * walk;
        float left = metres % each, seconds = (float) Math.floor(metres / each) * PlayerMotion.DODGE_REST + (left < fast ? left / PlayerMotion.DODGE_SPEED : dodge + (left - fast) / walk);
        // Whoever jumps falls from up there, and the metres until there count as a step.
        seconds = Math.max(0, seconds - rising);
        return pull / 2 * seconds * seconds;
    }

    /** The way of whoever only waits to fall so much. Without its dodges, which may still come. */
    private int way(float fall) {
        return fall <= 0 ? 0 : (int) (Math.sqrt(fall * 2 / pull) * walk / unit());
    }

    /** How far somebody gets before falling out of the level. */
    private float range(float y) {
        return (dodges ? PlayerMotion.DODGE_SPEED : walk) * (rising + (float) Math.sqrt(Math.max(0, y + step - deep) * 2 / pull)) + 2;
    }

    /** Something changed there: whoever is near looks again. */
    private void disturb(Box box) {
        Box around = around(box);
        float margin = holds + NEAR + 2 * size;
        int x0 = chunkAt(around.minX() - margin), x1 = chunkAt(around.maxX() + margin), z0 = chunkAt(around.minZ() - margin), z1 = chunkAt(around.maxZ() + margin);
        List<Chunk> near = new ArrayList<>();
        if ((long) (x1 - x0 + 1) * (z1 - z0 + 1) > chunks.size()) {
            for (Chunk chunk : chunks.values()) if (chunk.cx >= x0 && chunk.cx <= x1 && chunk.cz >= z0 && chunk.cz <= z1) near.add(chunk);
        } else {
            for (int cx = x0; cx <= x1; cx++) for (int cz = z0; cz <= z1; cz++) if (chunks.get(key(cx, cz)) instanceof Chunk chunk) near.add(chunk);
        }
        for (Chunk chunk : near) {
            work(SIDE);
            Arrays.fill(chunk.columns, null);
            chunk.shared.clear();
            State state = chunk.states[0];
            if (state == null) continue;
            for (int cell = 0; cell < SIDE * SIDE; cell++) for (long bits = state.seen[cell]; bits != 0; bits &= bits - 1) players.stands.add(chunk, cell, Long.numberOfTrailingZeros(bits));
        }
        List<Leap> leaps = new ArrayList<>(players.edges.values());
        leaps.addAll(players.others);
        for (Leap leap : leaps) {
            float dx = Math.max(0, Math.max(around.minX() - leap.maxX, leap.minX - around.maxX())), dz = Math.max(0, Math.max(around.minZ() - leap.maxZ, leap.minZ - around.maxZ()));
            if (Math.hypot(dx, dz) <= range(leap.y) * leap.fast) leap.done = 0;
        }
    }

    /** The players are anywhere over an area, between two heights. */
    private void appear(Box box, float margin, float low, float high) {
        Box around = around(box);
        Leap leap = new Leap(low, high);
        int x0 = cell(around.minX() - margin), x1 = cell(around.maxX() + margin), z0 = cell(around.minZ() - margin), z1 = cell(around.maxZ() + margin);
        // A teleporter may lead out of the level, and from there somebody may get back.
        widen(Math.floorDiv(x0, SIDE), Math.floorDiv(z0, SIDE), Math.floorDiv(x1, SIDE), Math.floorDiv(z1, SIDE));
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                work(1);
                players.source(leap, chunk(Math.floorDiv(x, SIDE), Math.floorDiv(z, SIDE)), Math.floorMod(z, SIDE) * SIDE + Math.floorMod(x, SIDE));
            }
        }
        if (leap.from.size > 0) players.others.add(leap);
    }

    private int cell(float at) {
        return Math.round(Math.clamp(at, -FAR, FAR) / size);
    }

    private int inChunk(Vector3f at) {
        return Math.floorMod(cell(at.z), SIDE) * SIDE + Math.floorMod(cell(at.x), SIDE);
    }

    /** Somebody is put in a place, as at the start. Returns how much the physics lifts whoever ends inside something. */
    private float arrive(Vector3f at) {
        if (!(Math.abs(at.x) < FAR && Math.abs(at.y) < FAR && Math.abs(at.z) < FAR)) throw new TooMuch();
        float y = at.y;
        // The same as PhysicsWorld: up to the top of whatever is there, until nothing is.
        for (Solid hit; (hit = inside(at.x, y, at.z, WIDTH, HEIGHT)) != null; y = above(hit, at, y, WIDTH)) work(10);
        appear(new Box(at.x, y, at.z, at.x, y, at.z), 0, y, y);
        if (y != at.y) appear(new Box(at.x, at.y, at.z, at.x, at.y, at.z), 0, at.y, at.y);
        arrivals.add(new Arrival(new Box(at.x, at.y, at.z, at.x, at.y, at.z), new float[] {y}));
        return y - at.y;
    }

    private static float above(Solid hit, Vector3f at, float y, float width) {
        return hit.box.lean() == null ? hit.box.maxY() : Math.max(hit.box.top(at.x, at.z, width / 2), y + 0.001f);
    }

    /** Whoever arrives where something that moves is at that moment ends on top of it. */
    private void lift() {
        for (Arrival arrival : arrivals) {
            Box area = arrival.area;
            float before = arrival.highest[0], y = before, half = WIDTH / 2;
            for (boolean more = true; more; ) {
                work(1 + solids.size() / 4);
                more = false;
                Box body = new Box(area.minX() - half, area.minY(), area.minZ() - half, area.maxX() + half, y + HEIGHT, area.maxZ() + half);
                for (Solid solid : solids) {
                    Spot ride = rides.get(solid);
                    // Without a ride it only counts in its own place, where it is solid from time to time.
                    Box box = ride == null ? solid.box : ride.box;
                    if (box.maxY() <= y || !box.overlaps(body)) continue;
                    y = box.maxY();
                    more = true;
                }
            }
            if (y <= before) continue;
            arrival.highest[0] = y;
            changed = true;
            appear(area, area.minX() == area.maxX() ? 0 : size, area.minY(), y);
        }
    }

    private Solid inside(float x, float y, float z, float width, float height) {
        Box body = Box.centered(x, y, z, width, height, width);
        for (Solid solid : solids) if (!moving(solid.carrier) && solid.box.overlaps(body)) return solid;
        return null;
    }

    /** Whether something surely holds an enemy that does not move. They fall asleep too. */
    private boolean lands(Fighter fighter) {
        work(1 + solids.size() / 8);
        Vector3f at = fighter.at;
        for (Solid solid : solids) if (solid.blocks && solid.box.maxY() >= deep && solid.box.minY() < at.y + fighter.height && over(solid.box, at.x, at.z, fighter.width / 2)
                && (solid.box.lean() == null || solid.box.walkable(at.x, at.z, fighter.width / 2) && solid.box.bottom(at.x, at.z, fighter.width / 2) < at.y + fighter.height)) return true;
        return false;
    }

    private boolean playersNear(Chunk chunk, float reach) {
        int far = (int) Math.ceil(reach / (size * SIDE));
        for (int dx = -far; dx <= far; dx++) {
            for (int dz = -far; dz <= far; dz++) {
                Chunk other = chunks.get(key(chunk.cx + dx, chunk.cz + dz));
                if (other != null && other.states[0] != null && other.states[0].any) return true;
            }
        }
        return false;
    }

    // ---- What moves ----

    private Motion carrier(Entity entity) {
        Entity carrier = entity == null ? null : MovingPart.carrier(entity);
        return carrier == null ? null : motions.get(carrier);
    }

    private static boolean moving(Motion motion) {
        for (Motion m = motion; m != null; m = m.parent) if (m.active) return true;
        return false;
    }

    /** Everywhere that a box may be, with what carries it. With {@code solid}, only where it stops somebody: one that lets through does it while it is away from its own place, but not while something else carries it. */
    private static Box swept(Box box, boolean follows, Motion carrier, boolean solid) {
        if (!moving(carrier)) return box;
        Box all = around(box);
        for (Motion m = carrier; m != null; m = m.parent) {
            if (!m.active || solid && m.mover.passable) continue;
            if (m.turns && (follows || m != carrier)) {
                float reach = (float) (Math.hypot(all.centerX() - m.home.x, all.centerZ() - m.home.z) + Math.hypot(all.maxX() - all.minX(), all.maxZ() - all.minZ()) / 2);
                all = new Box(m.home.x - reach, all.minY(), m.home.z - reach, m.home.x + reach, all.maxY(), m.home.z + reach);
            }
            all = new Box(all.minX() + m.low.x, all.minY() + m.low.y, all.minZ() + m.low.z, all.maxX() + m.high.x, all.maxY() + m.high.y, all.maxZ() + m.high.z);
        }
        return all;
    }

    /** A mover may go, or come back: what hangs from it no longer stops anybody. */
    private void moved(Motion motion) {
        for (Solid solid : solids) {
            if (!hangs(solid.carrier, motion)) continue;
            boolean carries = false;
            for (Motion m = solid.carrier; m != null; m = m.parent) carries |= m.active && !m.mover.passable;
            Box all = swept(solid.box, solid.follows, solid.carrier, true);
            solid.blocks = false;
            if (carries) {
                Spot ride = rides.computeIfAbsent(solid, key -> new Spot(all));
                ride.box = all;
                ride.near = 0;
                ride.carries = true;
                ride.used = ride.best = Float.NEGATIVE_INFINITY;
                index(ride);
            }
            disturb(all);
            disturb(solid.box);
        }
        for (List<? extends Zoned<?>> zones : List.of(triggers, teleporters, hazards, checkpoints)) {
            for (Zoned<?> zoned : zones) {
                if (!hangs(zoned.carrier, motion) || zoned.spot.reached) continue;
                zoned.spot.box = swept(zoned.zone.box(), zoned.zone.followTurn, zoned.carrier, false);
                index(zoned.spot);
                disturb(zoned.spot.box);
            }
        }
        for (Medium medium : media) {
            if (!hangs(medium.carrier, motion)) continue;
            medium.spot.box = swept(medium.zone.box(), medium.zone.followTurn, medium.carrier, false);
            medium.spot.used = medium.spot.best = Float.NEGATIVE_INFINITY;
            medium.been.clear();
            medium.entered.size = 0;
            players.others.remove(medium.leap);
            medium.leap = null;
            if (medium.active) begin(medium);
        }
        // What leads to something that moves now leads anywhere on its way.
        for (Zoned<Teleporter> teleporter : teleporters) if (teleporter.zone.target() instanceof Entity target && hangs(carrier(target), motion)) done.remove(teleporter);
    }

    private static boolean hangs(Motion carrier, Motion from) {
        for (Motion m = carrier; m != null; m = m.parent) if (m == from) return true;
        return false;
    }

    private void ride(Solid solid, Spot spot) {
        if (spot.best <= spot.used + TINY) return;
        rode = changed = true;
        float down = 0;
        boolean rises = false;
        for (Motion m = solid.carrier; m != null; m = m.parent) {
            if (!m.active || m.mover.passable) continue;
            down += m.low.y;
            rises |= m.high.y > 0 || m.low.y < 0 && (m.returns || m.mover.loop || m.scripted);
        }
        float lowest = solid.box.maxY() + down, highest = spot.box.maxY(), y = Math.min(spot.best, highest);
        // Whoever cannot get on it is only pushed. What goes down once lifts nobody.
        if (spot.best >= lowest - step) y = rises ? highest : Math.min(highest, spot.best + step);
        // What it gives counts as used, or one step after another would climb it.
        spot.used = Math.max(spot.best, y);
        appear(spot.box, holds, Math.min(lowest, y), y);
    }

    /** It is there from now on. */
    private void begin(Medium medium) {
        medium.active = changed = true;
        Box box = medium.spot.box;
        if (!Float.isFinite(medium.push.x + medium.push.y + medium.push.z + box.maxY())) throw new TooMuch();
        if (medium.swims()) {
            medium.leap = new Leap(box.minY(), box.maxY() + medium.over);
            medium.leap.medium = medium;
            reaches(medium.leap, box);
            players.others.add(medium.leap);
        }
        index(medium.spot);
        disturb(box);
    }

    /** A wind has them anywhere in it, up to where it lifts them, and a pad throws them that far. */
    private void blow(Medium medium) {
        Spot spot = medium.spot;
        if (medium.swims() || spot.best <= spot.used + TINY) return;
        spot.used = spot.best;
        changed = true;
        boolean pad = medium.kind == Volume.Kind.PAD;
        Leap leap = medium.leap = new Leap(spot.box.minY(), pad ? spot.best + medium.rise() : medium.push.y > 0 ? spot.box.maxY() + medium.over : spot.best);
        if (pad) {
            float push = (float) Math.hypot(medium.push.x, medium.push.z);
            leap.free = Math.max(0, medium.push.y) / Math.min(pull, -PhysicsWorld.GRAVITY) * (PlayerMotion.DODGE_SPEED + push);
            leap.fast = 1 + push / walk;
        } else leap.medium = medium;
        for (int i = 0; i < medium.entered.size; i++) players.source(leap, medium.entered.chunks[i], medium.entered.cells[i]);
        reaches(leap, spot.box);
        players.others.add(leap);
    }

    /** They may be anywhere in a box before they fall. */
    private static void reaches(Leap leap, Box box) {
        Box around = around(box);
        leap.minX = around.minX() - leap.free;
        leap.maxX = around.maxX() + leap.free;
        leap.minZ = around.minZ() - leap.free;
        leap.maxZ = around.maxZ() + leap.free;
    }

    // ---- The level ----

    private void prepare(Collection<Problem> told) {
        signals.addAll(Contest.signals(scene));
        GameRules rules = GameRules.of(scene);
        walk = PlayerMotion.SPEED * rules.speed;
        pull = -PhysicsWorld.GRAVITY * rules.weight;
        dodges = rules.dodge;
        peace = scene.all(Goal.class).stream().anyMatch(goal -> goal.noFighting);
        Set<Entity> blamed = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Problem problem : told) if (problem.entity() != null) blamed.add(problem.entity());
        for (Mover mover : scene.all(Mover.class)) motions.putIfAbsent(mover.entity(), new Motion(mover));
        for (Motion motion : motions.values()) motion.parent = carrier(motion.mover.entity().parent());
        for (Script script : scene.all(Script.class)) if (script.program() != null) read(script);

        // In the order of the real world, which decides who is lifted where.
        List<Solid> moving = new ArrayList<>(), placed = new ArrayList<>();
        for (BoxCollider collider : scene.all(BoxCollider.class)) {
            Entity entity = collider.entity();
            if (Level.goesAway(entity)) passing.add(collider.box());
            if (entity.get(Spawner.class) != null || Level.goesAway(entity) || Pushable.carrier(entity) != null) continue;
            Motion carrier = carrier(entity);
            (carrier == null ? solids : moving).add(new Solid(collider.box(), collider.turns(), carrier));
        }
        for (BlockGrid grid : scene.all(BlockGrid.class)) {
            step = GridSolids.STEP;
            for (Box box : GridSolids.of(grid)) {
                work(1);
                solids.add(new Solid(box, false, null));
            }
            for (Volume volume : GridSolids.volumes(grid)) media.add(new Medium(volume.kind, volume.box, null, null, volume.push, List.of()));
        }
        for (PushedBox box : PushedBox.of(scene, null)) {
            Box place = Box.centered(box.home.x, box.home.y, box.home.z, box.width, box.height, box.width);
            Solid solid = new Solid(place, false, null);
            // It goes out of the way, and it can be stood on.
            solid.blocks = false;
            solids.add(solid);
            boxes.add(new Shoved(box, solid, new Spot(place)));
        }
        for (Liquid liquid : scene.all(Liquid.class)) media.add(new Medium(liquid.lava ? Volume.Kind.LAVA : Volume.Kind.WATER, liquid.box(), liquid, carrier(liquid.entity()), new Vector3f(liquid.currentX, liquid.currentY, liquid.currentZ), SignalUser.names(liquid.on)));
        for (Push push : scene.all(Push.class)) {
            Vector3f to = new Vector3f(push.pushX, push.pushY, push.pushZ);
            if (push.followTurn) to.rotateY(Entity.yaw(push.entity().worldMatrix()));
            media.add(new Medium(push.pad ? Volume.Kind.PAD : Volume.Kind.WIND, push.box(), push, carrier(push.entity()), to, SignalUser.names(push.on)));
        }
        for (Spawner spawner : scene.all(Spawner.class)) {
            BoxCollider collider = spawner.entity().get(BoxCollider.class);
            if (collider == null) continue;
            Solid solid = new Solid(collider.box(), false, null);
            // One blow, from any side.
            if (spawner.kind.equals("barrel")) solid.blocks = false;
            if (spawner.kind.equals("door")) doors.put(rooms.door(spawner.entity(), 0), solid);
            placed.add(solid);
        }
        solids.addAll(placed);
        solids.addAll(moving);

        double area = 0;
        for (Solid solid : solids) area += (double) (solid.box.maxX() - solid.box.minX()) * (solid.box.maxZ() - solid.box.minZ());
        // Larger ones would let the body through the thinnest walls.
        size = coarse || area > LARGE ? COARSE : 0.2f;
        sure = (WIDTH - size) / 2;
        holds = (WIDTH + size) / 2;
        // A ramp may rise more than a step from one large cell to the next.
        if (solids.stream().anyMatch(solid -> solid.box.lean() != null)) step = Math.max(step, size * STEEP);
        for (Goal goal : scene.all(Goal.class)) jump = Math.max(jump, goal.jump());
        // One tick more, also with slow ticks.
        rising = jump > 0 ? PlayerMotion.jump(jump, pull / -PhysicsWorld.GRAVITY) / pull + 0.05f : 0;
        step += jump;
        for (Solid solid : solids) index(solid, solid.box, holds + size, chunk -> chunk.solids, wideSolids);

        for (Shoved box : boxes) index(box.spot);
        for (Medium medium : media) if (medium.on.isEmpty()) begin(medium);
        for (Trigger trigger : scene.all(Trigger.class)) triggers.add(zoned(trigger));
        for (Teleporter teleporter : scene.all(Teleporter.class)) teleporters.add(zoned(teleporter));
        for (Hazard hazard : scene.all(Hazard.class)) if (hazard.damage > 0) hazards.add(zoned(hazard));
        for (Pickup item : scene.all(Pickup.class)) {
            Spot spot = circle(item.entity(), 0, item.checked(Items.USUAL).radius);
            spot.low = item.entity().worldMatrix().m31() - spot.radius;
            spot.high = item.entity().worldMatrix().m31() + spot.radius;
            items.put(item, spot);
            target(blamed, item.entity(), 4, () -> spot.reached || !out(SignalUser.names(item.on)), () -> grant(spot, item.entity()));
        }
        for (Spawner spawner : scene.all(Spawner.class)) spawner(spawner, blamed);
        for (Talker talker : scene.all(Talker.class)) near(blamed, talker.entity());
        for (Checkpoint point : scene.all(Checkpoint.class)) {
            Zoned<Checkpoint> zoned = new Zoned<>(point, carrier(point.entity()), new Spot(point.place()));
            checkpoints.add(zoned);
            Spot spot = zoned.spot;
            index(spot);
            target(blamed, point.entity(), 2, () -> spot.reached, () -> grant(spot, point.entity()));
        }
        // Whoever comes from a place where nobody gets to may never be defeated.
        for (WavePlace place : scene.all(WavePlace.class)) if (carrier(place.entity()) == null) near(blamed, place.entity());
        for (Guarded guarded : scene.all(Guarded.class)) near(blamed, guarded.entity());
        if (team > 0) {
            Goal goal = scene.all(Goal.class).getFirst();
            for (TeamPlace place : scene.all(TeamPlace.class)) near(blamed, place.entity());
            if (goal.is(Goal.FLAGS)) for (TeamFlag flag : scene.all(TeamFlag.class)) near(blamed, flag.entity());
            if (goal.is(Goal.HOLD)) for (HoldPlace place : scene.all(HoldPlace.class)) {
                Spot spot = new Spot(place.place());
                index(spot);
                target(blamed, place.entity(), 2, () -> spot.reached, () -> grant(spot, place.entity()));
            }
        }
        for (Merchant merchant : scene.all(Merchant.class)) near(blamed, merchant.entity());
        for (Enchanter enchanter : scene.all(Enchanter.class)) near(blamed, enchanter.entity());
        for (Foe foe : scene.all(Foe.class)) {
            Foe real = foe.checked();
            Fighter fighter = new Fighter(foe.entity(), rooms.of(foe.entity()), SignalUser.names(foe.on), false, real.width, real.height);
            fighter.sends = SignalUser.names(foe.signal);
            fight(fighter, blamed);
        }
        Set<String> heard = new HashSet<>();
        for (Entity entity : scene.entities()) {
            heard.addAll(SignalUser.heardBy(entity));
            for (Component component : entity.components()) {
                if (component instanceof Relay || component instanceof Counter || component instanceof Timer || component instanceof Cutscene) waiting.add(component);
                plugins |= component instanceof ServerComponent;
            }
        }
        for (Zoned<Trigger> trigger : triggers) {
            List<String> sends = trigger.zone.sends();
            if (sends.stream().anyMatch(heard::contains)) {
                Entity entity = trigger.zone.entity();
                target(blamed, entity, 0, () -> trigger.spot.reached || pressed.contains(trigger), () -> grant(trigger.spot, entity));
            }
        }
        for (Script script : scene.all(Script.class)) signals.addAll(script.sends());
        // What it takes to hear some words nobody knows here.
        for (Talker talker : scene.all(Talker.class)) signals.addAll(talker.sends());
        for (Fighter fighter : fighters) fighter.blow.reached |= hit.stream().anyMatch(name -> fighter.entity.name.strip().toLowerCase(java.util.Locale.ROOT).startsWith(name));
        // Code of others may send whatever it wants.
        if (plugins || unknown) signals.addAll(heard);
        signals.add(LevelLogic.START);
        // A gate that already has its line counts as open, or everything behind it would have another.
        for (Motion motion : motions.values()) if (motion.scripted || blamed.contains(motion.mover.entity()) || SignalUser.names(motion.mover.on).isEmpty()) start(motion);

        for (Spawner spawner : scene.all(Spawner.class)) if (spawner.kind.equals("start")) start = spawner.entity();
        for (Motion motion : motions.values()) if (!motion.active && SignalUser.names(motion.mover.on).contains(LevelLogic.START)) start(motion);
        List<Entity> places = scene.all(TeamPlace.class).stream().filter(place -> team > 0 && place.team == team).map(TeamPlace::entity).toList();
        for (Entity place : places) {
            start = place;
            if (arrive(CrystalDepthsGame.place(place)) > step + TINY) problems.add(new Problem(SOLID, List.of(), false, place));
        }
        // Less than a step is only a floor that is a bit higher than the mark.
        if (places.isEmpty() && arrive(rooms.entrance(0)) > step + TINY) problems.add(new Problem(SOLID, List.of(), false, start));
    }

    /** What a script may do counts as done from the start, as always in favour of the players. */
    private void read(Script script) {
        Program program = script.program();
        if (program.movesUnknown()) throw new TooMuch(SCRIPTED);
        for (Program.Shift shift : program.shifts()) {
            Entity entity = script.named(shift.name());
            Motion motion = entity == null ? null : motions.get(entity);
            if (motion == null) continue;
            motion.scripted = true;
            if (shift.turns()) {
                motion.turns = true;
                continue;
            }
            Vector3f by = new Vector3f(shift.amounts().get(0).floatValue(), shift.amounts().get(1).floatValue(), shift.amounts().get(2).floatValue());
            motion.shift(by);
        }
        unknown |= program.sendsUnknown();
        if (!program.calls(Builtin.HURT)) return;
        wounds = true;
        // Every one of them, or those that it names. A name may be put together from its beginning.
        if (program.calls(Builtin.ENEMIES)) hit.add("");
        for (String name : program.texts()) if (!name.isBlank()) hit.add(name.strip().toLowerCase(java.util.Locale.ROOT));
    }

    private <T extends Zone> Zoned<T> zoned(T zone) {
        Zoned<T> zoned = new Zoned<>(zone, carrier(zone.entity()), new Spot(zone.box()));
        index(zoned.spot);
        return zoned;
    }

    private Spot circle(Entity entity, float offset, float radius) {
        Vector3f at = entity.worldMatrix().getTranslation(new Vector3f());
        Spot spot = new Spot(at.x + offset, at.z, radius);
        index(spot);
        return spot;
    }

    private void target(Set<Entity> blamed, Entity entity, int order, BooleanSupplier reached, Runnable grant) {
        if (!blamed.contains(entity)) targets.add(new Target(entity, BLOCKED, rooms.of(entity), order, reached, grant));
    }

    /** What is used from where a hand gets to it. */
    private void near(Set<Entity> blamed, Entity entity) {
        Spot spot = circle(entity, 0, CrystalDepthsGame.INTERACT_RANGE);
        target(blamed, entity, 3, () -> spot.reached, () -> grant(spot, entity));
    }

    private void spawner(Spawner spawner, Set<Entity> blamed) {
        Entity entity = spawner.entity();
        switch (spawner.kind) {
            case "start", "barrel" -> { }
            case "door" -> {
                int number = rooms.door(entity, 0);
                Solid door = doors.get(number);
                if (door == null) return;
                Spot spot = new Spot(door.box);
                index(spot);
                float x = entity.worldMatrix().m30();
                // With another way into the next room, nobody misses it.
                target(blamed, entity, 1, () -> spot.reached || (rooms.free() ? been(rooms.doors().get(number)) : players.maxX > x + 1), () -> grant(spot, entity));
            }
            case "altar" -> {
                // The crystal comes out in front, and over the altar if there is no floor.
                Spot front = rooms.free() ? circle(entity, 0, 2.5f + 1.2f) : circle(entity, -2.5f, 1.2f), over = circle(entity, 0, 1.2f);
                target(blamed, entity, 1, () -> front.reached || over.reached || wins(), () -> grant(front, entity));
            }
            case "chest", "shrine_might", "shrine_vigor", "shrine_spirit" -> near(blamed, entity);
            case "treasure" -> {
                // Its potion falls almost a metre further.
                Spot spot = circle(entity, 0, 2);
                target(blamed, entity, 4, () -> spot.reached || !out(spawner.hears()), () -> grant(spot, entity));
            }
            default -> {
                boolean golem = spawner.kind.equals("golem");
                fight(new Fighter(entity, rooms.of(entity), spawner.hears(), golem, golem ? 1.8f : 0.8f, golem ? 3 : 1.8f), blamed);
            }
        }
    }

    private void fight(Fighter fighter, Set<Entity> blamed) {
        fighters.add(fighter);
        index(fighter.blow);
        if (blamed.contains(fighter.entity)) {
            fighter.beaten = true;
            return;
        }
        // Where nobody fights it is only in the way.
        if (peace) return;
        // One that waits for a signal may come after its door opened, so it holds nobody.
        targets.add(new Target(fighter.entity, fighter.on.isEmpty() ? UNBEATEN : BLOCKED, fighter.room, 2, () -> fighter.beaten || !out(fighter.on), () -> {
            grant(fighter.blow, fighter.entity);
            fighter.beaten = true;
        }));
    }

    private boolean wins() {
        for (Goal goal : scene.all(Goal.class)) {
            if (goal.special()) return true;
            for (String name : SignalUser.names(goal.win)) if (signals.contains(name)) return true;
        }
        return false;
    }

    /** From now on it counts as reached, and what is behind the same wall too. */
    private void grant(Spot spot, Entity entity) {
        spot.reached = true;
        if (spot.box != null) {
            appear(spot.box, 0, spot.box.minY(), spot.box.minY());
            return;
        }
        // Around it, as it may be solid. Not in the whole circle, which goes through walls.
        float y = entity.worldMatrix().m31(), half = Math.min(spot.radius, 1.5f);
        appear(Box.centered(spot.x, y, spot.z, half * 2, 0, half * 2), 0, y, y);
    }

    /** Whether something that waits for any of these signals is there. */
    private boolean out(List<String> on) {
        if (on.isEmpty()) return true;
        for (String name : on) if (signals.contains(name)) return true;
        return false;
    }

    private void send(List<String> names) {
        changed |= signals.addAll(names);
    }

    private void start(Motion motion) {
        motion.active = changed = true;
        send(motion.mover.sends());
        moved(motion);
    }

    /** Walks as far as it goes, with everything that opens on the way. */
    private void settle() {
        do {
            changed = false;
            players.drain();
            work(1 + waiting.size() + motions.size() + triggers.size() + fighters.size());
            for (Zoned<Trigger> trigger : triggers) if ((trigger.spot.reached || pressed.contains(trigger)) && trigger.zone != withheld && done.add(trigger)) send(trigger.zone.sends());
            items.forEach((item, spot) -> {
                if (spot.reached && out(SignalUser.names(item.on)) && done.add(item)) send(item.sends());
            });
            waiting.removeIf(component -> {
                boolean goes = switch (component) {
                    case Relay relay -> !relay.hears().isEmpty() && signals.containsAll(relay.hears());
                    // How often something can be done nobody knows.
                    case Counter counter -> !SignalUser.names(counter.on).isEmpty() && out(SignalUser.names(counter.on));
                    case Timer timer -> out(SignalUser.names(timer.on));
                    case Cutscene shown -> LevelCheck.scenesCalled(scene) || !shown.hears().isEmpty() && out(shown.hears());
                    default -> false;
                };
                if (goes) send(((SignalUser) component).sends());
                return goes;
            });
            for (Motion motion : motions.values()) {
                if (!motion.active && out(SignalUser.names(motion.mover.on))) start(motion);
                if (motion.active && !motion.returns && !SignalUser.names(motion.mover.off).isEmpty() && out(SignalUser.names(motion.mover.off))) {
                    motion.returns = changed = true;
                    moved(motion);
                }
            }
            for (int i = 0; i < media.size(); i++) {
                if (!media.get(i).active && out(media.get(i).on)) begin(media.get(i));
                blow(media.get(i));
            }
            rides.forEach(this::ride);
            lift();
            for (Zoned<Teleporter> teleporter : teleporters) {
                if (!teleporter.spot.reached || teleporter.zone.forTeam() != 0 && teleporter.zone.forTeam() != team || !out(SignalUser.names(teleporter.zone.on)) || !(teleporter.zone.target() instanceof Entity target) || !done.add(teleporter)) continue;
                changed = true;
                Vector3f at = target.worldMatrix().getTranslation(new Vector3f());
                arrive(at);
                Motion carrier = carrier(target);
                if (moving(carrier)) {
                    Box all = swept(new Box(at.x, at.y, at.z, at.x, at.y, at.z), true, carrier, false);
                    appear(all, size, all.minY(), all.maxY());
                    arrivals.add(new Arrival(all, new float[] {all.maxY()}));
                }
            }
            progress();
            // The slowest, so only when nothing else is left.
            if (!changed) changed = comeBack() || beat() || shove();
        } while (changed);
    }

    /** Doors and enemies. */
    private void progress() {
        for (Fighter fighter : fighters) if (!fighter.beaten && fighter.blow.reached && out(fighter.on)) beaten(fighter);
        if (rooms.free()) {
            empty();
            return;
        }
        while (opened < rooms.last() && players.maxX >= rooms.west(opened) && cleared(opened)) {
            Solid door = doors.get(opened);
            if (door != null) {
                door.blocks = false;
                disturb(door.box);
            }
            send(List.of(CrystalDepthsGame.clearedSignal(opened++)));
            changed = true;
        }
        if (opened == rooms.last() && !lastCleared && cleared(opened)) {
            lastCleared = changed = true;
            send(List.of(CrystalDepthsGame.clearedSignal(opened)));
        }
    }

    /** With areas: a room without enemies opens all its doors once somebody is in it. */
    private void empty() {
        for (int room = 0; room < rooms.count(); room++) {
            if (!Progress.has(visited, room) || Progress.has(emptied, room) || !cleared(room)) continue;
            emptied |= 1L << room;
            changed = true;
            for (int i = 0; i < rooms.doors().size(); i++) {
                Solid door = doors.get(i);
                if (door == null || !door.blocks || !rooms.doors().get(i).joins(room)) continue;
                door.blocks = false;
                disturb(door.box);
            }
            send(List.of(CrystalDepthsGame.clearedSignal(room)));
        }
    }

    private boolean been(Rooms.Door door) {
        return Progress.has(visited, door.ahead()) && Progress.has(visited, door.behind());
    }

    /** Whether somebody was where the enemies of a room see them. */
    private boolean entered(int room) {
        return rooms.free() ? Progress.has(visited, room) : players.maxX >= rooms.west(room);
    }

    /** Whoever falls comes back behind the last open door. */
    private boolean comeBack() {
        falling |= !players.stood && !rode && !plugins && teleporters.stream().noneMatch(teleporter -> teleporter.spot.reached);
        boolean falls = plugins || wounds || players.abyss || fighters.stream().anyMatch(fighter -> out(fighter.on) && entered(fighter.room)) || hazards.stream().anyMatch(hazard -> hazard.spot.reached) || media.stream().anyMatch(medium -> medium.kind == Volume.Kind.LAVA && medium.spot.reached);
        if (rooms.free()) {
            long next = falls ? visited & ~back & ~1L : 0;
            back |= next;
            for (int room = 1; room < rooms.count(); room++) if (Progress.has(next, room)) arrive(rooms.entrance(room));
            return next != 0;
        }
        boolean any = falls && returned < opened;
        while (falls && returned < opened) arrive(rooms.entrance(++returned));
        return any;
    }

    private boolean cleared(int room) {
        if (!peace) for (Fighter fighter : fighters) if (fighter.room == room && fighter.on.isEmpty() && !fighter.beaten) return false;
        return true;
    }

    private void beaten(Fighter fighter) {
        fighter.beaten = changed = true;
        send(fighter.sends);
        // All the others fall with it.
        if (fighter.golem) for (Fighter other : fighters) if (!other.beaten && out(other.on)) beaten(other);
    }

    /** Enemies that the players cannot get to, but that come to them or fall. */
    private boolean beat() {
        boolean any = false;
        Set<Fighter> lost = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Fighter fighter : fighters) {
            if (fighter.beaten || lost.contains(fighter) || !out(fighter.on)) continue;
            Vector3f at = fighter.at;
            if (!(Math.abs(at.x) < FAR && Math.abs(at.y) < FAR && Math.abs(at.z) < FAR)) throw new TooMuch();
            // They sleep until somebody comes into their room, unless another one pushes them. One that waited for a signal comes awake, but does not walk either.
            boolean still = !entered(fighter.room), free = !lands(fighter);
            for (Fighter other : fighters) {
                float both = (fighter.width + other.width) / 2;
                if (other == fighter || !out(other.on)) continue;
                still &= Math.hypot(at.x - other.at.x, at.z - other.at.z) > both;
                // One so much wider pushes it over a wall at once.
                free |= !still && other.width > 3 * fighter.width;
            }
            // The cells are for a body like that of a player: whoever is smaller may get out through holes that they do not have.
            free |= !still && (fighter.width < WIDTH || fighter.height < HEIGHT);
            if (still && !free) continue;
            Walk walk = new Walk(1, ++runs);
            walk.wider = Math.max(0, fighter.width - WIDTH);
            if (!free) {
                float y = at.y;
                for (Solid hit; (hit = inside(at.x, y, at.z, fighter.width, fighter.height)) != null; y = above(hit, at, y, fighter.width)) work(10);
                Leap leap = new Leap(Math.min(at.y, y), y);
                walk.source(leap, chunk(chunkAt(at.x), chunkAt(at.z)), inChunk(at));
                walk.others.add(leap);
                walk.drain();
            }
            if (free || walk.met) {
                beaten(fighter);
                any = true;
                continue;
            }
            // Whoever is in the same place does not get out either.
            for (Fighter other : fighters) {
                Chunk chunk = chunks.get(key(chunkAt(other.at.x), chunkAt(other.at.z)));
                State state = chunk == null ? null : chunk.states[1];
                if (state != null && state.run == walk.run && other.width <= fighter.width && state.top[inChunk(other.at)] >= other.at.y) lost.add(other);
            }
        }
        return any;
    }

    private void look() {
        settle();
        if (falling) {
            // With an empty first room they come back behind its door, and the level goes on.
            problems.add(new Problem(VOID, List.of(), !players.stood, start));
            if (!players.stood) return;
        }
        // One line for each thing that blocks: with it out of the way, what was behind is no news.
        for (int line = 0; line < MAX_LINES; line++) {
            Target first = null;
            for (Target target : targets) {
                if (target.reached.getAsBoolean()) continue;
                if (first == null || target.room < first.room || target.room == first.room && target.order < first.order) first = target;
            }
            if (first == null) return;
            if (lost() instanceof Shoved box) {
                problems.add(new Problem(BOXES, List.of(), false, box.box.entity()));
                return;
            }
            boolean plate = first.entity.get(Trigger.class) instanceof Trigger trigger && !trigger.use && !boxes.isEmpty();
            problems.add(new Problem(plate && first.text.equals(BLOCKED) ? NO_BOX : first.text, List.of(), false, first.entity));
            targets.remove(first);
            first.grant.run();
            settle();
        }
    }

    // ---- Boxes that are pushed ----

    /**
     * Where a box may go, always in its favour: a bit narrower than it is where it has to fit, a bit wider where something may hold it or be
     * touched by it, and pushed by anybody who was once at that side of it.
     */
    private final class Shoved {
        final Pushable box;
        final Solid solid;
        final Spot spot;
        final Vector3f home;
        final float width, height;
        /** Where it may be, or null before the players get to it. */
        Course course;

        Shoved(PushedBox box, Solid solid, Spot spot) {
            this.box = box.box;
            this.solid = solid;
            this.spot = spot;
            home = box.home;
            width = box.width;
            height = box.height;
        }
    }

    /** Where a box may stand, or be at any height from {@code low} on because something carries it. */
    private static final class Place {
        final int ix, iz;
        final float x, y, z, low;
        /** Where it may go from there, and what takes it along there. */
        final List<Place> next = new ArrayList<>();
        final List<Object> taken = new ArrayList<>();
        boolean stood;

        Place(int ix, int iz, float x, float y, float z, float low) {
            this.ix = ix;
            this.iz = iz;
            this.x = x;
            this.y = y;
            this.z = z;
            this.low = low;
        }
    }

    /** What became of a box that came over a point of the floor at a height. */
    private record Fall(float y, float top, List<Place> ends, List<Object> taken) {}

    private final class Course {
        final Shoved box;
        final Vector3f from;
        final float half, step;
        final List<Place> places = new ArrayList<>();
        final Set<Zoned<Trigger>> holds = Collections.newSetFromMap(new IdentityHashMap<>());
        /** The places over each point of the floor. */
        private final Map<Long, List<Place>> seen = new HashMap<>();
        private final Map<Long, List<Fall>> falls = new HashMap<>();
        /** Everywhere that something takes it. */
        private final Map<Object, List<Place>> took = new IdentityHashMap<>();
        /** Something takes it nobody knows where. */
        boolean wild;

        Course(Shoved box, Vector3f from) {
            this.box = box;
            this.from = from;
            half = box.width / 2;
            step = Math.max(WayCheck.this.step - jump, PhysicsWorld.STEP_HEIGHT);
            // Out of something solid it comes who knows where.
            wild = plugins || !fits(here(from.x, from.z, half), from.x, from.y + 0.05f, from.z, narrow());
            settle(null, 0, 0, from.y, from.y + step);
            boolean still = !(box.box.speed > 0);
            for (int i = 0; i < places.size() && !wild && !still; i++) {
                Place at = places.get(i);
                for (int side = 0; side < 4 && !wild; side++) {
                    int dx = side == 0 ? 1 : side == 1 ? -1 : 0, dz = side == 2 ? 1 : side == 3 ? -1 : 0;
                    if (!pushed(at, dx, dz)) continue;
                    if (at.low == at.y) settle(at, at.ix + dx, at.iz + dz, at.y, at.y + step);
                    else drift(at, at.ix + dx, at.iz + dz, at.low, at.y);
                }
            }
        }

        /** Whether somebody was once at the other side of it, at a height from which a body pushes. */
        private boolean pushed(Place at, int dx, int dz) {
            float away = half + WIDTH / 2, x = at.x - dx * away, z = at.z - dz * away, near = size + TINY, wide = away + near;
            int x0 = cell(x - (dx != 0 ? near : wide)), x1 = cell(x + (dx != 0 ? near : wide)), z0 = cell(z - (dz != 0 ? near : wide)), z1 = cell(z + (dz != 0 ? near : wide));
            return anybody(x0, x1, z0, z1, at.low - HEIGHT * 0.6f - TINY, at.y + box.height);
        }

        private float narrow() {
            return Math.max(TINY, half - size / 2 - TINY);
        }

        /** It comes over a point of the floor at a height, and may have to go up until another one. It ends on what is there. */
        private void settle(Place before, int ix, int iz, float y, float top) {
            List<Fall> known = falls.computeIfAbsent((long) ix << 32 | iz & 0xffffffffL, key -> new ArrayList<>(1));
            Fall fall = null;
            for (Fall each : known) if (each.y == y && each.top == top) fall = each;
            if (fall == null) {
                known.add(fall = new Fall(y, top, new ArrayList<>(2), new ArrayList<>(0)));
                fall(fall, ix, iz);
            }
            if (before == null) return;
            before.next.addAll(fall.ends);
            before.taken.addAll(fall.taken);
        }

        private void fall(Fall fall, int ix, int iz) {
            float y = fall.y, top = fall.top;
            List<Place> ends = fall.ends;
            float x = from.x + ix * size, z = from.z + iz * size, narrow = narrow(), wide = half + size / 2 + TINY;
            if (--WayCheck.this.places < 0 || Math.abs(x) > FAR || Math.abs(z) > FAR) wild = true;
            if (wild) return;
            float floor = Float.NEGATIVE_INFINITY;
            List<Solid> here = here(x, z, wide + 2 * size);
            for (Solid each : here) {
                if (each == box.solid) continue;
                Box b = each.box;
                // Along what is turned it slides, and a ramp takes it up.
                wild |= b.lean() != null ? b.minY() < top + box.height && b.maxY() > y - LOST_FALL : b.yaw() != 0 && b.maxY() > top + TINY && b.minY() < y + box.height;
                if (each.blocks && b.maxY() <= y + TINY && WayCheck.over(b, x, z, narrow)) floor = Math.max(floor, b.maxY());
            }
            if (wild) return;
            float lowest = floor == Float.NEGATIVE_INFINITY ? y - LOST_FALL : y;
            for (Solid each : here) {
                float end = each.box.maxY();
                if (each == box.solid || end > top + TINY || end < floor - TINY || ends.stream().anyMatch(place -> place.y == end) || !WayCheck.over(each.box, x, z, wide) || !fits(here, x, end, z, narrow)) continue;
                ends.add(rest(ix, iz, x, end, z, end));
                lowest = Math.min(lowest, end);
            }
            // On its way down it touches what is there too, also where it has nowhere to stay.
            if (!ends.isEmpty() || floor == Float.NEGATIVE_INFINITY && fits(here, x, y, z, narrow)) pass(fall, new Box(x - wide, lowest, z - wide, x + wide, Math.max(y, top) + box.height, z + wide));
        }

        private boolean fits(List<Solid> here, float x, float y, float z, float narrow) {
            for (Solid each : here) if (each.blocks && each != box.solid && each.box.lean() == null && each.box.minY() < y + box.height - TINY && each.box.maxY() > y + TINY && WayCheck.over(each.box, x, z, narrow)) return false;
            return true;
        }

        private Place rest(int ix, int iz, float x, float y, float z, float low) {
            List<Place> here = seen.computeIfAbsent((long) ix << 32 | iz & 0xffffffffL, key -> new ArrayList<>(1));
            Place found = null;
            for (Place each : here) if (each.y == y && each.low == low) found = each;
            if (found == null) {
                here.add(found = new Place(ix, iz, x, y, z, low));
                places.add(found);
            }
            return found;
        }

        /** What it touches there: triggers, and what takes it along. */
        private void pass(Fall fall, Box body) {
            for (Zoned<Trigger> trigger : triggers) if (!trigger.zone.use && !holds.contains(trigger) && grown(trigger.spot.box, 0.05f).overlaps(body)) holds.add(trigger);
            for (Medium medium : media) {
                if (!medium.active || medium.kind == Volume.Kind.LADDER || !medium.spot.box.overlaps(body)) continue;
                if (medium.kind.liquid()) carried(fall, medium, medium.spot.box);
                else wild = true;
            }
            for (Solid each : solids) {
                if (!moving(each.carrier)) continue;
                Box all = swept(each.box, each.follows, each.carrier, false);
                if (grown(all, 0.1f).overlaps(body)) carried(fall, each, all);
            }
        }

        /** Something has it anywhere on its way, and leaves it wherever there is a floor. */
        private void carried(Fall fall, Object what, Box area) {
            fall.taken.add(what);
            for (Place end : fall.ends) end.taken.add(what);
            if (took.containsKey(what)) return;
            Place all = new Place(0, 0, 0, 0, 0, 0);
            took.put(what, all.next);
            Box around = grown(around(area), box.width + 0.5f);
            if (!Float.isFinite(around.maxX() - around.minX() + around.maxZ() - around.minZ() + around.maxY() - around.minY())) wild = true;
            int x0 = (int) Math.floor((around.minX() - from.x) / size), x1 = (int) Math.ceil((around.maxX() - from.x) / size), z0 = (int) Math.floor((around.minZ() - from.z) / size), z1 = (int) Math.ceil((around.maxZ() - from.z) / size);
            if (wild || (long) (x1 - x0 + 1) * (z1 - z0 + 1) > WayCheck.this.places) {
                wild = true;
                return;
            }
            for (Zoned<Trigger> trigger : triggers) if (!trigger.zone.use && new Box(around.minX(), around.minY() - box.height, around.minZ(), around.maxX(), around.maxY() + box.height, around.maxZ()).overlaps(trigger.spot.box)) holds.add(trigger);
            for (int ix = x0; ix <= x1; ix++) for (int iz = z0; iz <= z1 && !wild; iz++) {
                float x = from.x + ix * size, z = from.z + iz * size, low = area.minY() - box.height, high = area.maxY() + step;
                drift(all, ix, iz, low, high);
                boolean out = false;
                for (Solid each : here(x, z, half)) out |= each.blocks && each != box.solid && each.box.lean() == null && each.box.minY() <= low && each.box.maxY() >= high && WayCheck.over(each.box, x, z, narrow());
                if (!out) all.next.add(rest(ix, iz, x, high, z, low));
            }
        }

        /** It is over a point of the floor at any height between two, and falls from there. */
        private void drift(Place before, int ix, int iz, float low, float high) {
            float x = from.x + ix * size, z = from.z + iz * size;
            // From every floor in between, so that none under another one is left out.
            settle(before, ix, iz, high, high);
            for (Solid each : here(x, z, half + size)) if (each != box.solid && each.box.maxY() >= low && each.box.maxY() < high) settle(before, ix, iz, each.box.maxY(), each.box.maxY());
        }

        /** Marks where somebody who gets onto it may be taken on it. */
        private void ride() {
            float reach = half + holds() + size;
            ArrayDeque<Place> open = new ArrayDeque<>();
            for (Place at : places) if (!at.stood && anybody(cell(at.x - reach), cell(at.x + reach), cell(at.z - reach), cell(at.z + reach), at.low + box.height - WayCheck.this.step - TINY, Float.POSITIVE_INFINITY)) add(open, at);
            Set<Object> done = Collections.newSetFromMap(new IdentityHashMap<>());
            while (!open.isEmpty()) {
                Place at = open.poll();
                for (Place next : at.next) add(open, next);
                for (Object what : at.taken) if (done.add(what)) for (Place next : took.get(what)) add(open, next);
            }
        }

        private static void add(ArrayDeque<Place> open, Place place) {
            if (place.stood) return;
            place.stood = true;
            open.add(place);
        }
    }

    private float holds() {
        return holds;
    }

    /** Metres that a box may fall before it comes back, and a bit more. */
    private static final float LOST_FALL = 62;

    private static Box grown(Box box, float by) {
        Box around = around(box);
        return new Box(around.minX() - by, around.minY() - by, around.minZ() - by, around.maxX() + by, around.maxY() + by, around.maxZ() + by);
    }

    /** What is near a point of the floor. Some may come twice. */
    private List<Solid> here(float x, float z, float half) {
        List<Solid> here = new ArrayList<>();
        for (int cx = chunkAt(x - half); cx <= chunkAt(x + half); cx++) {
            for (int cz = chunkAt(z - half); cz <= chunkAt(z + half); cz++) {
                Chunk chunk = chunks.get(key(cx, cz));
                if (chunk == null) continue;
                for (int i = 0; i < chunk.solids.size(); i++) if (over(chunk.solids.get(i).box, x, z, half) && !here.contains(chunk.solids.get(i))) here.add(chunk.solids.get(i));
            }
        }
        for (Solid solid : wideSolids) if (over(solid.box, x, z, half) && !here.contains(solid)) here.add(solid);
        return here;
    }

    /** Whether somebody may have been in any of these cells between two heights. It only knows the highest that they were. */
    private boolean anybody(int x0, int x1, int z0, int z1, float from, float to) {
        Chunk chunk = null;
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                int cx = Math.floorDiv(x, SIDE), cz = Math.floorDiv(z, SIDE);
                if (chunk == null || chunk.cx != cx || chunk.cz != cz) chunk = chunks.get(key(cx, cz));
                int cell = Math.floorMod(z, SIDE) * SIDE + Math.floorMod(x, SIDE);
                if (chunk == null || chunk.states[0] == null || !(chunk.states[0].top[cell] >= from)) continue;
                Column column = column(chunk, cell);
                for (int gap = 0; gap < column.low.length; gap++) if (column.high[gap] >= from && column.low[gap] <= to && chunk.states[0].top[cell] >= column.low[gap] - TINY) return true;
            }
        }
        return false;
    }

    /** Pushes every box as far as it goes. Whether that opened anything, or took somebody somewhere. */
    private boolean shove() {
        boolean more = false;
        // The boxes have a limit of their own: a level is not too large because of them.
        int before = work;
        places = MAX_PLACES;
        shoves++;
        for (Shoved box : boxes) {
            // One that nobody gets to may still fall on something, or be carried.
            if (box.course != null && box.course.wild) continue;
            box.course = new Course(box, box.home);
            box.course.wild |= shoves > 30 || !pushed;
            for (Zoned<Trigger> trigger : box.course.holds) more |= pressed.add(trigger);
        }
        // One on top of another goes along with it.
        for (Shoved box : boxes) for (Shoved other : boxes) if (box != other && box.course != null && other.course != null && stacks(box, other)) box.course.wild = other.course.wild = true;
        for (Shoved box : boxes) if (box.course != null && !box.course.wild) more |= mounted(box);
        work = before;
        changed |= more;
        return more;
    }

    private static boolean stacks(Shoved box, Shoved under) {
        float highest = Float.NEGATIVE_INFINITY, lowest = Float.POSITIVE_INFINITY;
        for (Place place : box.course.places) highest = Math.max(highest, place.y);
        for (Place place : under.course.places) lowest = Math.min(lowest, place.y);
        return highest >= lowest + under.height - PhysicsWorld.STEP_HEIGHT - TINY && box.home.distance(under.home) < 2000;
    }

    /** Somebody who gets onto it may be taken on it as far as it goes from there. */
    private boolean mounted(Shoved box) {
        float reach = box.width / 2 + holds + size;
        box.course.ride();
        Map<Float, Leap> leaps = new HashMap<>();
        for (Place at : box.course.places) {
            if (!at.stood) continue;
            float y = at.y + box.height;
            Set<Long> stood = aboard.computeIfAbsent(y, key -> new HashSet<>());
            for (int x = cell(at.x - reach); x <= cell(at.x + reach); x++) {
                for (int z = cell(at.z - reach); z <= cell(at.z + reach); z++) {
                    if (!stood.add(key(x, z))) continue;
                    work(1);
                    int cx = Math.floorDiv(x, SIDE), cz = Math.floorDiv(z, SIDE);
                    widen(cx, cz, cx, cz);
                    players.source(leaps.computeIfAbsent(y, key -> new Leap(y, y)), chunk(cx, cz), Math.floorMod(z, SIDE) * SIDE + Math.floorMod(x, SIDE));
                }
            }
        }
        players.others.addAll(leaps.values());
        return !leaps.isEmpty();
    }

    /** A box that nobody knows where it may go, or null. */
    private Shoved lost() {
        for (Shoved box : boxes) if (box.course != null && box.course.wild) return box;
        return null;
    }

    // ---- What is only worth looking at when everything is within reach ----

    private void again(Collection<Problem> told, List<String> given) {
        if (falling) return;
        try {
            plates(told, given);
            work = 0;
            dive(told, given);
        } catch (TooMuch e) {
            // The level itself was not too large. What was found until here is still true.
        }
    }

    /** The same level where something is not as it is. Null if it is too large, or if something in it may be anywhere. */
    private WayCheck other(Collection<Problem> told, List<String> given, java.util.function.Consumer<WayCheck> change) {
        WayCheck other = new WayCheck(scene, rooms);
        other.signals.addAll(given);
        other.most = most;
        other.pushed = pushed;
        other.team = team;
        other.coarse = coarse;
        change.accept(other);
        try {
            other.prepare(told);
            other.problems.clear();
            return other;
        } catch (TooMuch e) {
            return null;
        }
    }

    /** Whether something would be out of reach if a trigger did nothing. */
    private boolean needed(Trigger trigger, Collection<Problem> told, List<String> given) {
        WayCheck without = other(told, given, check -> check.withheld = trigger);
        if (without == null) return false;
        try {
            without.settle();
        } catch (TooMuch e) {
            return false;
        }
        return without.lost() == null && without.targets.stream().anyMatch(target -> !target.reached.getAsBoolean());
    }

    /** The triggers that need a box, and the boxes that they need. */
    private void plates(Collection<Problem> told, List<String> given) {
        if (boxes.stream().noneMatch(box -> box.spot.reached) || lost() != null || plugins || unknown) return;
        int looked = 0;
        for (Zoned<Trigger> plate : triggers) {
            boolean held = lets(plate.zone);
            if (plate.zone.use || plate.spot.reached && !held || !plate.spot.reached && !pressed.contains(plate)) continue;
            if (++looked > 8) return;
            List<Shoved> for_ = boxes.stream().filter(box -> box.course != null && box.course.holds.contains(plate)).toList();
            if (for_.size() > 1 || !needed(plate.zone, told, given)) continue;
            if (for_.isEmpty()) {
                problems.add(new Problem(HELD, List.of(), false, plate.zone.entity()));
                continue;
            }
            Shoved box = for_.getFirst();
            if (SignalUser.names(box.box.reset).isEmpty() && problems.stream().noneMatch(problem -> problem.entity() == box.box.entity()) && cornered(box, plate)) {
                problems.add(new Problem(CORNERED, List.of(plate.zone.entity().name), false, box.box.entity()));
            }
        }
    }

    /** Whether something goes back as soon as nobody holds a trigger. */
    private boolean lets(Trigger trigger) {
        List<String> down = SignalUser.names(trigger.signal), up = SignalUser.names(trigger.leave);
        return motions.keySet().stream().map(entity -> motions.get(entity).mover).anyMatch(mover -> SignalUser.names(mover.on).stream().anyMatch(down::contains) && SignalUser.names(mover.off).stream().anyMatch(up::contains));
    }

    /** Whether two straight pushes over a flat floor, with room for who pushes, surely leave a box where it never gets to the trigger again. Here everything counts against it. */
    private boolean cornered(Shoved box, Zoned<Trigger> plate) {
        for (int first = 0; first < 4; first++) {
            int dx = first == 0 ? 1 : first == 1 ? -1 : 0, dz = first == 2 ? 1 : first == 3 ? -1 : 0;
            Vector3f wall = slid(box, box.home, dx, dz, 0, 0, plate);
            if (wall == null) continue;
            for (int turn = -1; turn <= 1; turn += 2) {
                Vector3f corner = slid(box, wall, dz * turn, dx * turn, dx, dz, plate);
                if (corner == null) continue;
                Course course = new Course(box, corner);
                if (!course.wild && !course.places.isEmpty() && !course.holds.contains(plate)) return true;
            }
        }
        return false;
    }

    /** Where a box stops when it is pushed one way, or null if it is not sure to get there. {@code wallX} and {@code wallZ} say at which side it has a wall already. */
    private Vector3f slid(Shoved box, Vector3f from, int dx, int dz, int wallX, int wallZ, Zoned<Trigger> plate) {
        float half = box.width / 2, y = from.y, far = 60;
        Box ahead = path(from, half, half, dx, dz, half, far, y + 0.01f, y + box.height);
        for (Solid solid : solids) {
            Box b = solid.box;
            if (solid == box.solid || !b.overlaps(ahead)) continue;
            if (b.yaw() != 0 || b.lean() != null) return null;
            // It would go up on it.
            if (b.maxY() - y <= Math.max(step, PhysicsWorld.STEP_HEIGHT) + TINY) return null;
            far = Math.min(far, dx > 0 ? b.minX() - from.x - half : dx < 0 ? from.x - half - b.maxX() : dz > 0 ? b.minZ() - from.z - half : from.z - half - b.maxZ());
        }
        // The first push has to be one, or it is where it began.
        if (far >= 60 || far < -0.01f) return null;
        far = Math.max(0, far - 0.002f);
        // Who pushes goes behind it, all along, and comes there around the side without the wall.
        float behind = half + WIDTH + 0.05f, side = Math.max(half, WIDTH / 2 + 0.05f);
        Box walk = path(from, side, side, dx, dz, behind, far - half, y + 0.01f, y + HEIGHT);
        if (wallX != 0 || wallZ != 0) {
            // Up to its side with the wall, and until behind the other one.
            float minX = walk.minX(), maxX = walk.maxX(), minZ = walk.minZ(), maxZ = walk.maxZ();
            if (wallX > 0) { maxX = from.x + half; minX = from.x - behind; }
            if (wallX < 0) { minX = from.x - half; maxX = from.x + behind; }
            if (wallZ > 0) { maxZ = from.z + half; minZ = from.z - behind; }
            if (wallZ < 0) { minZ = from.z - half; maxZ = from.z + behind; }
            walk = new Box(minX, walk.minY(), minZ, maxX, walk.maxY(), maxZ);
        }
        Box body = path(from, half - 0.01f, half - 0.01f, dx, dz, half, far + half, y + 0.01f, y + box.height);
        for (Box room : List.of(walk, body)) {
            if (!clear(box, room, plate)) return null;
            for (float x = room.minX(); ; x += 0.2f) {
                for (float z = room.minZ(); ; z += 0.2f) {
                    if (!floor(Math.min(x, room.maxX()), y, Math.min(z, room.maxZ()))) return null;
                    if (z >= room.maxZ()) break;
                }
                if (x >= room.maxX()) break;
            }
        }
        float x = from.x - dx * (half + WIDTH / 2), z = from.z - dz * (half + WIDTH / 2);
        if (!anybody(cell(x), cell(x), cell(z), cell(z), y - TINY, y + HEIGHT)) return null;
        return new Vector3f(from.x + dx * far, y, from.z + dz * far);
    }

    /** From some metres behind a place to some ahead of it. */
    private static Box path(Vector3f from, float halfX, float halfZ, int dx, int dz, float back, float ahead, float low, float high) {
        return dx != 0 ? new Box(from.x - (dx > 0 ? back : ahead), low, from.z - halfZ, from.x + (dx > 0 ? ahead : back), high, from.z + halfZ)
                : new Box(from.x - halfX, low, from.z - (dz > 0 ? back : ahead), from.x + halfX, high, from.z + (dz > 0 ? ahead : back));
    }

    private boolean floor(float x, float y, float z) {
        for (Solid solid : here(x, z, TINY)) if (solid.carrier == null && solid.box.lean() == null && Math.abs(solid.box.maxY() - y) < 0.02f && over(solid.box, x, z, TINY)) return true;
        return false;
    }

    /** Whether nothing at all is ever there, nor anybody. */
    private boolean clear(Shoved box, Box room, Zoned<Trigger> plate) {
        if (plate.spot.box.overlaps(room)) return false;
        for (Solid solid : solids) if (solid != box.solid && (solid.box.overlaps(room) || solid.carrier != null && swept(solid.box, solid.follows, solid.carrier, false).overlaps(room))) return false;
        for (Box each : passing) if (each.overlaps(room)) return false;
        for (Medium medium : media) if (medium.spot.box.overlaps(room)) return false;
        Box near = grown(room, 1);
        for (Entity entity : scene.entities()) {
            if (entity.get(Spawner.class) == null && entity.get(Talker.class) == null && entity.get(Merchant.class) == null && entity.get(Enchanter.class) == null && entity.get(Foe.class) == null) continue;
            Vector3f at = entity.worldMatrix().getTranslation(new Vector3f());
            if (near.overlaps(at.x, at.y, at.z, at.x, at.y + 0.1f, at.z)) return false;
        }
        return true;
    }

    // ---- Air ----

    /** A cell under water, and which of its gaps. */
    private record Wet(Chunk chunk, int cell, int gap, float low, float high) {}

    /**
     * Metres that nobody swims without air, one after the other: with a dodge whenever there is one, and what the water itself takes them along. Heroes
     * that are faster than the usual one may.
     */
    private float breath(List<Medium> waters) {
        float current = 0;
        for (Medium water : waters) current = Math.max(current, (float) Math.hypot(water.push.x, water.push.z));
        float dodge = dodges ? PlayerMotion.DODGE_SECONDS + 0.05f : 0, each = dodge * PlayerMotion.DODGE_SPEED + (PlayerMotion.DODGE_REST - dodge) * walk;
        return CrystalDepthsGame.AIR * (each / PlayerMotion.DODGE_REST * PhysicsWorld.IN_WATER + current) + 4;
    }

    /**
     * Whoever dives comes up again, so no place on the way of a dive is further than half a breath from some air. It walks again without the water that is,
     * though what is no further than a whole one still counts as touched.
     */
    private void dive(Collection<Problem> told, List<String> given) {
        if (plugins || lost() != null || !scene.all(Script.class).isEmpty()) return;
        List<Medium> waters = new ArrayList<>();
        // What comes and goes is not in the way for ever.
        for (Medium medium : media) if (medium.kind == Volume.Kind.WATER && medium.active && medium.carrier == null && (medium.zone == null || medium.on.isEmpty() && SignalUser.names(((Liquid) medium.zone).off).isEmpty())) waters.add(medium);
        if (waters.isEmpty()) return;
        float breath = breath(waters);
        Box all = around(waters.getFirst().spot.box);
        for (Medium water : waters) {
            Box b = around(water.spot.box);
            all = new Box(Math.min(all.minX(), b.minX()), 0, Math.min(all.minZ(), b.minZ()), Math.max(all.maxX(), b.maxX()), 1, Math.max(all.maxZ(), b.maxZ()));
        }
        // Most water is far too small.
        if (Math.hypot(all.maxX() - all.minX(), all.maxZ() - all.minZ()) < breath / 2) return;

        Map<Long, Wet[]> wet = new HashMap<>();
        List<Wet> every = new ArrayList<>();
        Set<Long> looked = new HashSet<>();
        for (Medium water : waters) {
            Box b = around(water.spot.box);
            if ((double) (b.maxX() - b.minX()) * (b.maxZ() - b.minZ()) / size / size > MAX_WET) return;
            for (int x = cell(b.minX()); x <= cell(b.maxX()); x++) {
                for (int z = cell(b.minZ()); z <= cell(b.maxZ()); z++) {
                    if (!looked.add(key(x, z))) continue;
                    if (looked.size() > MAX_WET || (long) looked.size() * waters.size() > 10 * MAX_WET) return;
                    Chunk chunk = chunks.get(key(Math.floorDiv(x, SIDE), Math.floorDiv(z, SIDE)));
                    if (chunk == null) continue;
                    int cell = Math.floorMod(z, SIDE) * SIDE + Math.floorMod(x, SIDE);
                    Column column = column(chunk, cell);
                    Wet[] here = new Wet[column.low.length];
                    boolean any = false;
                    for (int gap = 0; gap < here.length; gap++) {
                        if (!airless(waters, x(chunk, cell), z(chunk, cell), column.low[gap] + CrystalDepthsGame.EYES, column.high[gap] + CrystalDepthsGame.EYES)) continue;
                        every.add(here[gap] = new Wet(chunk, cell, gap, column.low[gap], column.high[gap]));
                        any = true;
                    }
                    if (any) wet.put(key(x, z), here);
                }
            }
        }
        // What puts people in the water, or takes them through it faster than they swim, leaves them all their air.
        List<Box> fresh = new ArrayList<>();
        for (Arrival arrival : arrivals) fresh.add(grown(arrival.area, WIDTH));
        for (Spot ride : rides.values()) fresh.add(grown(ride.box, WIDTH));
        for (Medium medium : media) if (!medium.swims()) fresh.add(grown(medium.spot.box, WIDTH + (medium.leap == null ? 0 : medium.leap.free) + 3));
        Map<Wet, Integer> ways = new IdentityHashMap<>();
        List<List<Wet>> byWay = new ArrayList<>();
        for (Wet each : every) {
            float x = x(each.chunk, each.cell), z = z(each.chunk, each.cell);
            boolean air = false;
            for (Box box : fresh) air |= box.overlaps(x - size, each.low, z - size, x + size, each.high + HEIGHT, z + size);
            for (int side = 0; side < 9 && !air; side++) {
                int nx = cell(x) + side % 3 - 1, nz = cell(z) + side / 3 - 1;
                Chunk chunk = chunks.get(key(Math.floorDiv(nx, SIDE), Math.floorDiv(nz, SIDE)));
                if (side == 4 || chunk == null) continue;
                Column column = column(chunk, Math.floorMod(nz, SIDE) * SIDE + Math.floorMod(nx, SIDE));
                Wet[] there = wet.get(key(nx, nz));
                for (int gap = 0; gap < column.low.length; gap++) air |= (there == null || there[gap] == null) && column.low[gap] <= each.high + step && column.high[gap] >= each.low - step;
            }
            if (air) next(ways, byWay, each, 0);
        }
        for (int way = 0; way < byWay.size(); way++) {
            List<Wet> now = byWay.get(way);
            for (int i = 0; now != null && i < now.size(); i++) {
                Wet each = now.get(i);
                if (ways.get(each) < way) continue;
                int x = cell(x(each.chunk, each.cell)), z = cell(z(each.chunk, each.cell));
                for (int side = 0; side < 9; side++) {
                    if (side == 4 || !(wet.get(key(x + side % 3 - 1, z + side / 3 - 1)) instanceof Wet[] there)) continue;
                    for (Wet to : there) if (to != null && to.low <= each.high + step && to.high >= each.low - step) next(ways, byWay, to, way + (side % 2 == 0 ? 7 : 5));
                }
            }
        }
        Map<Long, float[][]> far = new HashMap<>();
        List<Wet> touched = new ArrayList<>();
        for (Wet each : every) {
            Integer way = ways.get(each);
            float metres = way == null ? Float.POSITIVE_INFINITY : way * unit() - 2 * size;
            if (metres <= breath / 2) continue;
            float[][] cells = far.computeIfAbsent(key(each.chunk.cx, each.chunk.cz), key -> new float[SIDE * SIDE][]);
            float[] before = cells[each.cell] == null ? new float[0] : cells[each.cell], now = Arrays.copyOf(before, before.length + 2);
            now[before.length] = each.low;
            now[before.length + 1] = each.high;
            cells[each.cell] = now;
            if (metres <= breath) touched.add(each);
        }
        if (far.isEmpty()) return;
        WayCheck other = other(told, given, check -> check.drowned = far);
        if (other == null) return;
        try {
            for (Wet each : touched) {
                float top = Float.NEGATIVE_INFINITY;
                for (Medium water : waters) if (over(water.spot.box, x(each.chunk, each.cell), z(each.chunk, each.cell), size)) top = Math.max(top, water.spot.box.maxY());
                other.players.touch(other.chunk(each.chunk.cx, each.chunk.cz), each.cell, Math.max(each.low, deep), Math.min(each.high, top));
            }
            other.look();
        } catch (TooMuch e) {
            // What it found until here is still true.
        }
        for (Problem problem : other.problems) {
            // Behind a box that may be anywhere nothing is sure.
            if (problem.text().equals(BOXES) || problem.entity() == null) return;
            problems.add(new Problem(DIVE, List.of(Math.round(CrystalDepthsGame.AIR)), false, problem.entity()));
        }
    }

    private static void next(Map<Wet, Integer> ways, List<List<Wet>> byWay, Wet to, int way) {
        Integer before = ways.get(to);
        if (before != null && before <= way) return;
        ways.put(to, way);
        while (byWay.size() <= way) byWay.add(null);
        if (byWay.get(way) == null) byWay.set(way, new ArrayList<>());
        byWay.get(way).add(to);
    }

    /** Whether there is water at every height between two, in the whole of a cell. */
    private boolean airless(List<Medium> waters, float x, float z, float low, float high) {
        for (int corner = 0; corner < 5; corner++) {
            float px = corner == 4 ? x : x + (corner % 2 - 0.5f) * size, pz = corner == 4 ? z : z + (corner / 2 - 0.5f) * size, until = low;
            for (boolean more = true; more && until < high; ) {
                more = false;
                for (Medium water : waters) {
                    Box b = water.spot.box;
                    if (b.minY() > until + TINY || b.maxY() <= until + TINY || !over(b, px, pz, TINY)) continue;
                    until = b.maxY();
                    more = true;
                }
            }
            if (until < high) return false;
        }
        return true;
    }
}
