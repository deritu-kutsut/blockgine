package dev.deritu.crystaldepths;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Queue;
import java.util.Random;

/**
 * Where the rooms of a dungeon are and how they are joined, in cells of one metre and without its look: a way from the start to the boss, side
 * rooms, small vaults behind bars, pools, holes and columns. The same random numbers always give the same plan.
 */
final class DungeonPlan {
    static final int SIZE = 512;
    /** Where the first room begins, far enough from the edges for the longest way. */
    private static final int START = SIZE / 2;
    /** Cells that every corridor is wide: the two of the door in the middle and one at each side of it. */
    static final int LANES = 4;
    /** Between two rooms, or the wall of one would hide the other from the camera. */
    private static final int APART = 4, BEHIND = 6;
    private static final int LOWEST = -4, HIGHEST = 8;

    /** What a cell is. A pool has its floor a little lower and can be waded, and a hole has none. */
    static final byte NONE = 0, FLOOR = 1, STAIRS = 2, POOL = 3, HOLE = 4;
    static final int BRIDGE = 5;

    enum Side {
        EAST(1, 0), NORTH(0, -1), WEST(-1, 0), SOUTH(0, 1);

        final int dx, dz;

        Side(int dx, int dz) {
            this.dx = dx;
            this.dz = dz;
        }

        /** Where something with this turn looks, as in the rules. */
        float yaw() {
            return (float) Math.atan2(dx, dz);
        }

        Side back() {
            return values()[(ordinal() + 2) % 4];
        }

        /** The name that Minecraft gives it. */
        String facing() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    enum Shape { BOX, CUT, CROSS, ROUND, CAVE }

    /** A market is a quiet side room with a villager and an enchanting table. */
    enum Use { START, FIGHT, CAPTAIN, SIDE, MARKET, REST, BOSS }

    /** Cells from {@code x0, z0} to {@code x1, z1}, both inside, that belong to a room. */
    record Strip(int room, int x0, int z0, int x1, int z1) {
        boolean has(int x, int z) {
            return x >= x0 && x <= x1 && z >= z0 && z <= z1;
        }

        int midX() {
            return (x0 + x1 + 1) / 2;
        }

        int midZ() {
            return (z0 + z1 + 1) / 2;
        }
    }

    /** {@code x, z} is the corner between its two cells, and {@code way} goes from the room {@code from} to the room {@code to}. */
    record Door(int from, int to, float x, float z, int y, Side way) {}

    /** A small place behind bars, next to a room. The bars are in the cells of its mouth next to the room. */
    /** With a {@code bridge} there is a hole in its mouth, {@link #BRIDGE} cells long, instead of bars. */
    record Vault(int room, Strip inside, float x, float z, Side way, boolean bridge) {}

    static final class Room {
        final int index;
        final Use use;
        final Strip inside;
        final int y;
        final Shape shape;
        /** Where one comes in, or null in the first one. */
        Door in;
        final List<Door> out = new ArrayList<>();

        Room(int index, Use use, Strip inside, int y, Shape shape) {
            this.index = index;
            this.use = use;
            this.inside = inside;
            this.y = y;
            this.shape = shape;
        }
    }

    final byte[] kind = new byte[SIZE * SIZE];
    /** The height of the floor. On stairs, that of the lower side. */
    final byte[] level = new byte[SIZE * SIZE];
    /** The room of each cell and one more, or 0. */
    final byte[] owner = new byte[SIZE * SIZE];
    /** Cells where nothing solid may be: the ways between the doors. */
    final boolean[] path = new boolean[SIZE * SIZE];
    /** Those with something on them. */
    final boolean[] taken = new boolean[SIZE * SIZE];
    /** The way up of each stair. */
    final byte[] climb = new byte[SIZE * SIZE];
    final List<Room> rooms = new ArrayList<>();
    /** Corridors, for the areas of the rooms. */
    final List<Strip> halls = new ArrayList<>();
    final List<Vault> vaults = new ArrayList<>();
    /** Columns by their lowest corner, and how many cells wide they are. */
    final List<int[]> columns = new ArrayList<>();
    /** The corner of cells where the altar stands, with nothing around it. */
    int altarX, altarZ;
    private final Random random;
    private final boolean caves;

    /** {@code main} are the rooms from the start to the boss, and {@code sides} those that nobody has to visit. {@code market} is the room from which one hangs, or 0. {@code caves}: nobody built it. */
    private DungeonPlan(Random random, int main, int sides, int market, boolean caves) {
        this.random = random;
        this.caves = caves;
        if (!rooms(main, sides, market)) return;
        for (Room room : rooms) ways(room);
        altar(rooms.getLast());
        vaults(2 + random.nextInt(2));
    }

    /** One where everything had its place. */
    static DungeonPlan make(Random random, int main, int sides, int market, boolean caves) {
        while (true) {
            DungeonPlan plan = new DungeonPlan(new Random(random.nextLong()), main, sides, market, caves);
            if (plan.rooms.size() == main + sides + (market > 0 ? 1 : 0) && plan.vaults.size() >= 2) return plan;
        }
    }

    static int at(int x, int z) {
        return z * SIZE + x;
    }

    Room last() {
        return rooms.getLast();
    }

    int between(int least, int most) {
        return least + random.nextInt(most - least + 1);
    }

    // ---- Rooms ----

    private boolean rooms(int main, int sides, int market) {
        // The side rooms come after the one that they hang from, and the boss is always the last.
        int[] hang = new int[main];
        for (int i = 0; i < sides; i++) hang[1 + random.nextInt(main - 3)]++;
        int captain = main - 3;
        int width = between(13, 16), depth = between(11, 13);
        Room room = put(Use.START, new Strip(0, START, START, START + width - 1, START + depth - 1), 0, shape(Use.START));
        for (int i = 1; i < main; i++) {
            Use use = i == main - 1 ? Use.BOSS : i == main - 2 ? Use.REST : i == captain ? Use.CAPTAIN : Use.FIGHT;
            Room from = room;
            room = next(from, use);
            if (room == null) return false;
            for (int k = 0; k < hang[i]; k++) if (next(room, Use.SIDE) == null) return false;
            if (i == market && next(room, Use.MARKET) == null) return false;
        }
        return true;
    }

    private Shape shape(Use use) {
        if (caves) return random.nextInt(4) == 0 ? Shape.ROUND : Shape.CAVE;
        if (use == Use.BOSS) return random.nextBoolean() ? Shape.CUT : Shape.BOX;
        return use == Use.SIDE || use == Use.MARKET ? Shape.BOX : Shape.values()[random.nextInt(Shape.values().length - 1)];
    }

    /** Puts a room next to another, with its corridor and its door. Null when there is no place. */
    private Room next(Room from, Use use) {
        for (int attempt = 0; attempt < 60; attempt++) {
            int luck = random.nextInt(10);
            // The camera looks to the north, where more is seen of what comes.
            Side way = luck < 4 ? Side.EAST : luck < 7 ? Side.NORTH : luck < 9 ? Side.SOUTH : Side.WEST;
            if (from.in != null && way == from.in.way.back() || from.out.stream().anyMatch(door -> door.way == way)) continue;
            int width = switch (use) {
                case BOSS -> between(27, 31);
                case SIDE -> between(10, 12);
                case MARKET -> between(12, 14);
                case REST -> between(15, 18);
                default -> between(16, 24);
            }, depth = switch (use) {
                case BOSS -> between(21, 24);
                case SIDE -> between(8, 10);
                case MARKET -> between(10, 11);
                case REST -> between(11, 13);
                default -> between(13, 18);
            };
            // What is behind the camera side has to be lower, or it would hide the rest.
            int rise = random.nextInt(3) == 0 ? 0 : between(1, 3);
            if (way == Side.SOUTH || way != Side.NORTH && random.nextBoolean()) rise = -rise;
            int y = from.y + rise, length = between(6, 9) + Math.abs(rise);
            if (y < LOWEST || y > HIGHEST) continue;
            Strip a = from.inside;
            boolean along = way.dx != 0;
            int size = along ? depth : width, low = along ? a.z0 : a.x0, high = along ? a.z1 : a.x1;
            // The first of the lanes, away from the corners of both rooms.
            int lane = between(low + 2, high - 1 - LANES), start = lane - between(2, size - LANES - 2);
            int x0 = along ? way.dx > 0 ? a.x1 + 1 + length : a.x0 - length - width : start;
            int z0 = along ? start : way.dz > 0 ? a.z1 + 1 + length : a.z0 - length - depth;
            Strip inside = new Strip(rooms.size(), x0, z0, x0 + width - 1, z0 + depth - 1);
            Strip hall = along ? new Strip(0, way.dx > 0 ? a.x1 + 1 : a.x0 - length, lane, way.dx > 0 ? a.x1 + length : a.x0 - 1, lane + LANES - 1)
                    : new Strip(0, lane, way.dz > 0 ? a.z1 + 1 : a.z0 - length, lane + LANES - 1, way.dz > 0 ? a.z1 + length : a.z0 - 1);
            if (!free(inside, from.index) || !free(hall, from.index)) continue;
            Room room = put(use, inside, y, shape(use));
            // To the north the door is in the wall that is seen from the south, the one of the room before.
            boolean near = way == Side.NORTH;
            hall(from, room, hall, way, near);
            int step = near ? 0 : length - 1;
            int cx = along ? way.dx > 0 ? hall.x0 + step : hall.x1 - step : lane + 1, cz = along ? lane + 1 : way.dz > 0 ? hall.z0 + step : hall.z1 - step;
            Door door = new Door(from.index, room.index, along ? cx + 0.5f : cx + 1, along ? cz + 1 : cz + 0.5f, near ? from.y : y, way);
            from.out.add(door);
            room.in = door;
            return room;
        }
        return null;
    }

    /** Whether nothing is so near that one would hide the other. {@code except} is the room that it hangs from. */
    private boolean free(Strip strip, int except) {
        int margin = 24;
        if (strip.x0 < margin || strip.z0 < margin || strip.x1 >= SIZE - margin || strip.z1 >= SIZE - margin) return false;
        for (int z = strip.z0 - BEHIND; z <= strip.z1 + BEHIND; z++) {
            for (int x = strip.x0 - APART; x <= strip.x1 + APART; x++) {
                int there = owner[at(x, z)] - 1;
                if (there >= 0 && (there != except || strip.has(x, z))) return false;
            }
        }
        return true;
    }

    private Room put(Use use, Strip inside, int y, Shape shape) {
        Room room = new Room(rooms.size(), use, inside, y, shape);
        rooms.add(room);
        float[] bumps = new float[24];
        for (int i = 0; i < bumps.length; i++) bumps[i] = random.nextFloat();
        for (int z = inside.z0; z <= inside.z1; z++) for (int x = inside.x0; x <= inside.x1; x++) if (within(room, x, z, bumps)) floor(room.index, x, z, y);
        return room;
    }

    private void floor(int room, int x, int z, int y) {
        kind[at(x, z)] = FLOOR;
        level[at(x, z)] = (byte) y;
        owner[at(x, z)] = (byte) (room + 1);
    }

    private static boolean within(Room room, int x, int z, float[] bumps) {
        Strip s = room.inside;
        int width = s.x1 - s.x0 + 1, depth = s.z1 - s.z0 + 1, left = Math.min(x - s.x0, s.x1 - x), up = Math.min(z - s.z0, s.z1 - z);
        // From the middle, 1 at the edge.
        double px = (x + 0.5 - s.x0) / width * 2 - 1, pz = (z + 0.5 - s.z0) / depth * 2 - 1;
        return switch (room.shape) {
            case BOX -> true;
            case CUT -> left + up >= Math.min(width, depth) / 5;
            case CROSS -> left >= width / 5 || up >= depth / 5;
            case ROUND -> Math.pow(Math.abs(px), 3) + Math.pow(Math.abs(pz), 3) <= 1.02;
            case CAVE -> {
                double turn = (Math.atan2(pz, px) / Math.PI / 2 + 0.5) * bumps.length;
                int i = (int) turn % bumps.length;
                double bump = bumps[i] + (bumps[(i + 1) % bumps.length] - bumps[i]) * (turn - Math.floor(turn));
                yield Math.pow(Math.pow(Math.abs(px), 3.4) + Math.pow(Math.abs(pz), 3.4), 1 / 3.4) <= 0.82 + 0.2 * bump;
            }
        };
    }

    /** The corridor belongs to the room on its side of the door. */
    private void hall(Room from, Room to, Strip hall, Side way, boolean near) {
        int length = way.dx != 0 ? hall.x1 - hall.x0 + 1 : hall.z1 - hall.z0 + 1, rise = to.y - from.y, first = (length - Math.abs(rise)) / 2 + (near ? 1 : 0);
        int whose = near ? to.index : from.index;
        for (int step = 0; step < length; step++) {
            int done = Math.clamp(step - first, 0, Math.abs(rise)), y = from.y + Integer.signum(rise) * done;
            boolean stairs = rise != 0 && step >= first && step < first + Math.abs(rise);
            for (int lane = 0; lane < LANES; lane++) {
                int x = way.dx != 0 ? way.dx > 0 ? hall.x0 + step : hall.x1 - step : hall.x0 + lane, z = way.dz != 0 ? way.dz > 0 ? hall.z0 + step : hall.z1 - step : hall.z0 + lane;
                floor(whose, x, z, rise < 0 && stairs ? y - 1 : y);
                path[at(x, z)] = true;
                if (!stairs) continue;
                kind[at(x, z)] = STAIRS;
                climb[at(x, z)] = (byte) (rise > 0 ? way : way.back()).ordinal();
            }
        }
        halls.add(new Strip(whose, hall.x0, hall.z0, hall.x1, hall.z1));
        // Until the middle of each room, whatever its shape is.
        for (int lane = 0; lane < LANES; lane++) {
            int x = way.dx > 0 ? hall.x0 : way.dx < 0 ? hall.x1 : hall.x0 + lane, z = way.dz > 0 ? hall.z0 : way.dz < 0 ? hall.z1 : hall.z0 + lane;
            open(from, x - way.dx, z - way.dz, way.back());
            open(to, x + way.dx * length, z + way.dz * length, way);
        }
    }

    private void open(Room room, int x, int z, Side way) {
        for (; room.inside.has(x, z) && kind[at(x, z)] == NONE; x += way.dx, z += way.dz) floor(room.index, x, z, room.y);
    }

    // ---- What is in them ----

    /** Keeps free the ways from the door to the middle and from there to the others. */
    private void ways(Room room) {
        int x = room.inside.midX(), z = room.inside.midZ();
        List<Door> doors = new ArrayList<>(room.out);
        if (room.in != null) doors.add(room.in);
        for (Door door : doors) keep(room, (int) door.x, (int) door.z, x, z, 2);
        keep(room, x, z, x, z, 3);
    }

    /** A line of cells and those around it: first across the wall where it begins. */
    /** As far from the door as there is floor all around it: walls may be anywhere in the box of a room. */
    private void altar(Room room) {
        Side way = room.in.way;
        Strip s = room.inside;
        for (int around = 4; ; around--) {
            for (int back = around; back < (way.dx != 0 ? s.x1 - s.x0 : s.z1 - s.z0); back++) {
                int x = way.dx > 0 ? s.x1 + 1 - back : way.dx < 0 ? s.x0 + back : s.midX(), z = way.dz > 0 ? s.z1 + 1 - back : way.dz < 0 ? s.z0 + back : s.midZ();
                boolean floor = true;
                for (int dz = -around; dz < around; dz++) for (int dx = -around; dx < around; dx++) floor &= owner[at(x + dx, z + dz)] == room.index + 1 && kind[at(x + dx, z + dz)] == FLOOR;
                if (!floor && around > 0) continue;
                altarX = x;
                altarZ = z;
                keep(room, x, z, s.midX(), s.midZ(), 2);
                for (int dz = -around; dz < around; dz++) for (int dx = -around; dx < around; dx++) path[at(x + dx, z + dz)] = taken[at(x + dx, z + dz)] = true;
                return;
            }
        }
    }

    private void keep(Room room, int x0, int z0, int x1, int z1, int wide) {
        int steps = Math.max(1, Math.max(Math.abs(x1 - x0), Math.abs(z1 - z0)));
        for (int i = 0; i <= steps; i++) {
            int x = Math.round(x0 + (x1 - x0) * (float) i / steps), z = Math.round(z0 + (z1 - z0) * (float) i / steps);
            for (int dz = -wide; dz < wide; dz++) for (int dx = -wide; dx < wide; dx++) if (owner[at(x + dx, z + dz)] == room.index + 1) path[at(x + dx, z + dz)] = true;
        }
    }

    private void vaults(int most) {
        List<Room> fights = new ArrayList<>(rooms.stream().filter(room -> room.use == Use.FIGHT || room.use == Use.CAPTAIN).toList());
        java.util.Collections.shuffle(fights, random);
        for (Room room : fights) if (vaults.size() < most) vault(room);
    }

    private void vault(Room room) {
        boolean bridge = vaults.size() == 1;
        for (int attempt = 0; attempt < 30; attempt++) {
            Side way = Side.values()[random.nextInt(3)];
            boolean along = way.dx != 0;
            Strip a = room.inside;
            int width = between(5, 7), depth = between(4, 5), lane = along ? between(a.z0 + 2, a.z1 - 3) : between(a.x0 + 2, a.x1 - 3), mouth = bridge ? BRIDGE : 3;
            // Around the mouth, which is two cells wide.
            int start = lane - between(1, (along ? depth : width) - 3);
            int x0 = along ? way.dx > 0 ? a.x1 + 1 + mouth : a.x0 - mouth - width : start, z0 = along ? start : a.z0 - mouth - depth;
            Strip inside = new Strip(room.index, x0, z0, x0 + width - 1, z0 + depth - 1);
            Strip hall = along ? new Strip(room.index, way.dx > 0 ? a.x1 + 1 : a.x0 - mouth, lane, way.dx > 0 ? a.x1 + mouth : a.x0 - 1, lane + 1)
                    : new Strip(room.index, lane, a.z0 - mouth, lane + 1, a.z0 - 1);
            if (!free(inside, room.index) || beside(hall)) continue;
            for (Strip strip : List.of(inside, hall)) for (int z = strip.z0; z <= strip.z1; z++) for (int x = strip.x0; x <= strip.x1; x++) floor(room.index, x, z, room.y);
            for (int z = hall.z0; bridge && z <= hall.z1; z++) for (int x = hall.x0; x <= hall.x1; x++) kind[at(x, z)] = HOLE;
            for (int i = 0; i < 2; i++) {
                open(room, along ? way.dx > 0 ? a.x1 : a.x0 : lane + i, along ? lane + i : a.z0, way.back());
            }
            float x = along ? (way.dx > 0 ? hall.x0 : hall.x1) + 0.5f : lane + 1, z = along ? lane + 1 : hall.z1 + 0.5f;
            halls.add(hall);
            vaults.add(new Vault(room.index, inside, x, z, way, bridge));
            keep(room, (int) x, (int) z, room.inside.midX(), room.inside.midZ(), 1);
            return;
        }
    }

    /** Whether a mouth would open into something else than the wall of its room. */
    private boolean beside(Strip hall) {
        for (int z = hall.z0 - 3; z <= hall.z1 + 3; z++) for (int x = hall.x0 - 3; x <= hall.x1 + 3; x++) if (owner[at(x, z)] != 0 && owner[at(x, z)] != hall.room + 1) return true;
        for (int z = hall.z0 - 2; z <= hall.z1 + 2; z++) for (int x = hall.x0 - 2; x <= hall.x1 + 2; x++) for (Strip other : halls) if (other.has(x, z)) return true;
        return false;
    }

    /** How far each floor is from the closest wall or hole, up to 9. 1 is next to it. */
    byte[] edges() {
        byte[] far = new byte[SIZE * SIZE];
        Queue<Integer> next = new ArrayDeque<>();
        for (int z = 1; z < SIZE - 1; z++) for (int x = 1; x < SIZE - 1; x++) {
            if (kind[at(x, z)] == NONE) continue;
            for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) if (kind[at(x + dx, z + dz)] == NONE) far[at(x, z)] = 1;
            if (far[at(x, z)] == 1) next.add(at(x, z));
        }
        while (!next.isEmpty()) {
            int cell = next.remove();
            if (far[cell] == 9) continue;
            for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
                int other = cell + dz * SIZE + dx;
                if (kind[other] == NONE || far[other] != 0) continue;
                far[other] = (byte) (far[cell] + 1);
                next.add(other);
            }
        }
        return far;
    }

    /** Pools or holes in a room, away from the ways and from the walls. */
    void sink(Room room, byte what, byte[] edges, int count) {
        for (int i = 0; i < count; i++) {
            int x = between(room.inside.x0 + 3, room.inside.x1 - 3), z = between(room.inside.z0 + 3, room.inside.z1 - 3);
            double wide = between(2, 4) + 0.4, deep = between(2, 3) + 0.4;
            List<Integer> cells = new ArrayList<>();
            for (int dz = -4; dz <= 4; dz++) for (int dx = -5; dx <= 5; dx++) {
                int cell = at(x + dx, z + dz);
                double bump = what == POOL ? 0.25 * Math.sin(dx * 1.7 + dz * 2.3 + x) : 0;
                boolean in = what == HOLE ? Math.abs(dx) <= wide - 0.4 && Math.abs(dz) <= deep - 0.4 : dx * dx / (wide * wide) + dz * dz / (deep * deep) + bump <= 1;
                if (in && kind[cell] == FLOOR && owner[cell] == room.index + 1 && !path[cell] && !taken[cell] && edges[cell] > 2) cells.add(cell);
            }
            if (cells.size() < 6) continue;
            for (int cell : cells) {
                kind[cell] = what;
                taken[cell] = true;
            }
        }
    }

    /** Columns at the same distance from the middle, where they leave the ways free. */
    void columns(Room room, byte[] edges, int wide) {
        Strip s = room.inside;
        // A boss needs all of the middle.
        int apart = between(5, 7), row = room.use == Use.BOSS ? between(6, 7) : between(3, 4);
        for (int z : new int[] {s.midZ() - row - wide, s.midZ() + row}) {
            for (int dx = apart / 2; dx < s.x1 - s.x0; dx += apart) for (int x : new int[] {s.midX() - dx - wide, s.midX() + dx}) column(x, z, wide, room, edges);
        }
    }

    private void column(int x, int z, int wide, Room room, byte[] edges) {
        for (int dz = 0; dz < wide; dz++) for (int dx = 0; dx < wide; dx++) {
            int cell = at(x + dx, z + dz);
            if (!room.inside.has(x + dx, z + dz) || path[cell] || taken[cell] || kind[cell] != FLOOR || edges[cell] < 3) return;
        }
        for (int dz = -1; dz <= wide; dz++) for (int dx = -1; dx <= wide; dx++) taken[at(x + dx, z + dz)] = true;
        columns.add(new int[] {x, z, wide});
    }

    /** A free cell of a room at least so far from its walls and from {@code away} where it is given, or null. It is taken afterwards, with those around it. What is solid never stands in the way. */
    int[] spot(Room room, byte[] edges, int edge, boolean solid, float[] away, float far) {
        for (int attempt = 0; attempt < 80; attempt++) {
            int x = between(room.inside.x0, room.inside.x1), z = between(room.inside.z0, room.inside.z1);
            if (away != null && Math.hypot(x + 0.5 - away[0], z + 0.5 - away[1]) < far) continue;
            if (!clear(x, z, room, edges, edge, solid)) continue;
            for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) taken[at(x + dx, z + dz)] = true;
            return new int[] {x, z};
        }
        return null;
    }

    /** Whether it is a floor of that room, with nothing of the plan on it. */
    boolean floor(int x, int z, Room room) {
        int cell = at(x, z);
        return kind[cell] == FLOOR && owner[cell] == room.index + 1 && !taken[cell];
    }

    private boolean clear(int x, int z, Room room, byte[] edges, int edge, boolean solid) {
        for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
            int cell = at(x + dx, z + dz);
            if (kind[cell] != FLOOR || owner[cell] != room.index + 1 || taken[cell] || solid && path[cell]) return false;
        }
        return edges[at(x, z)] >= edge;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof DungeonPlan other && Arrays.equals(kind, other.kind) && Arrays.equals(level, other.level) && Arrays.equals(owner, other.owner);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(kind);
    }
}
