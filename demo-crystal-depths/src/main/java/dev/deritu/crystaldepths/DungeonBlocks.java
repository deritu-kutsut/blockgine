package dev.deritu.crystaldepths;

import static dev.deritu.crystaldepths.DungeonPlan.at;

import dev.deritu.crystaldepths.DungeonPlan.Room;
import dev.deritu.crystaldepths.DungeonPlan.Side;
import dev.deritu.crystaldepths.DungeonPlan.Strip;
import dev.deritu.crystaldepths.DungeonPlan.Use;
import dev.deritu.blockgine.scene.BlockGrid;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Builds a {@link DungeonPlan} with the blocks of a {@link Theme}: floors, stairs, pools, walls with rock behind, columns and what decorates
 * them. Nothing has a ceiling and no wall is so high that it hides the floor behind it from the camera, which looks from the south.
 */
final class DungeonBlocks {
    /** Where a lamp burns, in cells and metres. */
    record Lamp(int room, float x, float y, float z) {}

    /** How many cells of rock there are behind a wall, and how far a floor may hide behind one. */
    private static final int ROCK = 3, HIDDEN = 12;
    private static final int[][] AROUND = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};

    private final DungeonPlan plan;
    private final Theme theme;
    private final BlockGrid grid;
    private final Random random;
    private final int salt;
    final byte[] edges;
    final List<Lamp> lamps = new ArrayList<>();
    /** The top of each wall, or a very low number. */
    private final short[] tops = new short[DungeonPlan.SIZE * DungeonPlan.SIZE];

    DungeonBlocks(DungeonPlan plan, Theme theme, BlockGrid grid, Random random) {
        this.plan = plan;
        this.theme = theme;
        this.grid = grid;
        this.random = random;
        salt = random.nextInt(1 << 20);
        java.util.Arrays.fill(tops, Short.MIN_VALUE);
        byte[] before = plan.edges();
        for (Room room : plan.rooms) sink(room, before);
        edges = plan.edges();
        for (Room room : plan.rooms) {
            if (room.use == Use.BOSS || (room.use == Use.FIGHT || room.use == Use.CAPTAIN) && random.nextInt(3) > 0) plan.columns(room, edges, theme == Theme.THE_END || room.use == Use.BOSS ? 2 : 1);
        }
        floors();
        walls();
        plan.columns.forEach(this::column);
        for (Room room : plan.rooms) {
            lamps(room);
            decorate(room);
        }
        for (DungeonPlan.Vault vault : plan.vaults) {
            Strip s = vault.inside();
            lamp(plan.rooms.get(vault.room()), s.x1(), s.z0(), theme.lantern);
        }
    }

    // ---- Tools ----

    private void put(int x, int y, int z, String block) {
        grid.set(x - DungeonPlan.SIZE / 2, y, z - DungeonPlan.SIZE / 2, block == null ? null : "minecraft:" + block);
    }

    private boolean empty(int x, int y, int z) {
        return grid.get(x - DungeonPlan.SIZE / 2, y, z - DungeonPlan.SIZE / 2) == null;
    }

    private int floor(int x, int z) {
        return plan.level[at(x, z)];
    }

    private byte kind(int x, int z) {
        return plan.kind[at(x, z)];
    }

    /** From 0 to 1, always the same for a place. */
    private float luck(int x, int y, int z) {
        int h = x * 0x1f1f1f1f ^ y * 0x5bd1e995 ^ z * 0x27d4eb2d ^ salt * 0x165667b1;
        h = (h ^ h >>> 15) * 0x2c1b3c6d;
        h = (h ^ h >>> 12) * 0x297a2d39;
        return ((h ^ h >>> 15) & 0xffffff) / (float) 0x1000000;
    }

    /** Patches some blocks wide with ragged edges. */
    private String pick(Theme.Mix mix, int x, int y, int z) {
        float wide = 5, px = x / wide, py = y / wide, pz = z / wide, sum = 0;
        int x0 = (int) Math.floor(px), y0 = (int) Math.floor(py), z0 = (int) Math.floor(pz);
        for (int i = 0; i < 8; i++) {
            int ix = x0 + (i & 1), iy = y0 + (i >> 1 & 1), iz = z0 + (i >> 2);
            sum += luck(ix, iy, iz) * (1 - Math.abs(px - ix)) * (1 - Math.abs(py - iy)) * (1 - Math.abs(pz - iz));
        }
        // The middle values come out more often than the others.
        float even = Math.clamp((sum - 0.5f) * 1.7f + 0.5f, 0, 1);
        return mix.pick(Math.clamp(even * 0.75f + luck(x, y, z) * 0.25f, 0, 0.999f));
    }

    private boolean built() {
        return !theme.cave;
    }

    // ---- Floors ----

    private void sink(Room room, byte[] before) {
        if (room.use == Use.START || room.use == Use.REST || room.use == Use.SIDE || room.use == Use.MARKET) return;
        byte what = theme.fluid != null ? DungeonPlan.POOL : DungeonPlan.HOLE;
        int most = room.use == Use.BOSS ? 2 : 3;
        if (random.nextInt(4) > 0) plan.sink(room, what, before, 1 + random.nextInt(most));
    }

    private void floors() {
        for (int z = 1; z < DungeonPlan.SIZE - 1; z++) for (int x = 1; x < DungeonPlan.SIZE - 1; x++) {
            byte kind = kind(x, z);
            if (kind == DungeonPlan.NONE || kind == DungeonPlan.HOLE) continue;
            int y = floor(x, z), low = y - 3;
            for (int[] side : AROUND) if (kind(x + side[0], z + side[1]) == DungeonPlan.HOLE) low = y - 6 - (int) (luck(x, 0, z) * 4);
            for (int i = low; i < y - 1; i++) put(x, i, z, pick(theme.rock, x, i, z));
            switch (kind) {
                case DungeonPlan.POOL -> {
                    put(x, y - 1, z, theme.fluid);
                    if (theme.fluid.equals("water") && luck(x, 3, z) < 0.3f) put(x, y - 2, z, theme == Theme.OCEAN_MONUMENT ? "sand" : "clay");
                }
                case DungeonPlan.STAIRS -> {
                    put(x, y - 1, z, pick(theme.floor, x, y - 1, z));
                    put(x, y, z, theme.stairs + "[facing=" + Side.values()[plan.climb[at(x, z)]].facing() + "]");
                }
                default -> put(x, y - 1, z, tile(x, y, z));
            }
        }
    }

    private String tile(int x, int y, int z) {
        int edge = edges[at(x, z)];
        boolean bank = false;
        for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) bank |= kind(x + dx, z + dz) == DungeonPlan.POOL || kind(x + dx, z + dz) == DungeonPlan.HOLE;
        if (bank || edge == 1) return pick(theme.border, x, y, z);
        if (theme.trim != null && built()) {
            Room room = plan.rooms.get(plan.owner[at(x, z)] - 1);
            if (room.inside.has(x, z) && room.use != Use.SIDE) {
                int left = Math.abs(2 * x + 1 - 2 * room.inside.midX()), up = Math.abs(2 * z + 1 - 2 * room.inside.midZ()), far = Math.max(left, up);
                // A square around the middle of the room, with its corners cut.
                if (far == 7 && left + up < 13 || left + up == 10 && far < 9 && far > 4) return pick(theme.trim, x, y, z);
                if (edge == 3 && luck(x, 5, z) < 0.92f) return pick(theme.trim, x, y, z);
            }
        }
        return pick(theme.floor, x, y, z);
    }

    // ---- Walls ----

    private void walls() {
        int size = DungeonPlan.SIZE;
        for (int z = HIDDEN; z < size - HIDDEN; z++) for (int x = HIDDEN; x < size - HIDDEN; x++) {
            if (kind(x, z) != DungeonPlan.NONE) continue;
            int near = ROCK + 1, base = Integer.MIN_VALUE, lowest = Integer.MAX_VALUE, room = 0;
            for (int dz = -ROCK; dz <= ROCK; dz++) for (int dx = -ROCK; dx <= ROCK; dx++) {
                if (kind(x + dx, z + dz) == DungeonPlan.NONE) continue;
                int far = Math.max(Math.abs(dx), Math.abs(dz)), y = floor(x + dx, z + dz);
                if (far < near) {
                    near = far;
                    base = Integer.MIN_VALUE;
                }
                if (far == near && y > base) {
                    base = y;
                    room = plan.owner[at(x + dx, z + dz)] - 1;
                }
                lowest = Math.min(lowest, y);
            }
            if (near > ROCK) continue;
            boolean hall = hall(x, z);
            int high = hall ? 3 : plan.rooms.get(room).use == Use.BOSS ? 7 : plan.rooms.get(room).use == Use.SIDE ? 4 : 5;
            // Caves end in rough edges, and what someone built lost some blocks.
            high += theme.cave ? Math.round((luck(x / 2, 7, z / 2) + luck(x, 8, z)) * 1.4f) - 1 : 0;
            if (near > 1) high += Math.round(luck(x, 9, z) * 2.4f) - near;
            int top = Math.max(base + (near == 1 ? 1 : 0), Math.min(base + high, seen(x, z)));
            if (built() && near == 1 && top > base + 3 && luck(x, 10, z) < 0.07f) top--;
            tops[at(x, z)] = (short) top;
            int low = lowest - 3 - (int) (luck(x, 11, z) * 3) - (near == 1 ? 1 : 0);
            for (int y = low; y < top; y++) put(x, y, z, near == 1 && y >= base - 1 ? face(x, y, z, base, top) : pick(y == top - 1 ? theme.crown : theme.rock, x, y, z));
        }
    }

    private boolean hall(int x, int z) {
        for (Strip hall : plan.halls) if (x >= hall.x0() - 2 && x <= hall.x1() + 2 && z >= hall.z0() - 2 && z <= hall.z1() + 2) return true;
        return false;
    }

    /** How high something may be without hiding the floor behind it. */
    private int seen(int x, int z) {
        int most = Integer.MAX_VALUE;
        for (int k = 1; k < HIDDEN; k++) {
            if (kind(x, z - k) != DungeonPlan.NONE) most = Math.min(most, floor(x, z - k) + (int) (1.33f * (k - 0.5f) + 0.35f));
        }
        return most;
    }

    private String face(int x, int y, int z, int base, int top) {
        if (y == top - 1) return pick(theme.crown, x, y, z);
        if (y < base) return pick(theme.rock, x, y, z);
        if (y == base && built()) return pick(theme.border, x, y, z);
        if (theme.band != null && y == base + 3 && top > base + 4) return pick(theme.band, x, y, z);
        return pick(theme.wall, x, y, z);
    }

    private void column(int[] column) {
        int x = column[0], z = column[1], wide = column[2], y = floor(x, z);
        boolean broken = random.nextInt(4) == 0;
        int high = broken ? 2 + random.nextInt(2) : 4;
        for (int dz = 0; dz < wide; dz++) for (int dx = 0; dx < wide; dx++) for (int i = 0; i < high; i++) {
            if (broken && i == high - 1 && luck(x + dx, i, z + dz) < 0.4f) continue;
            put(x + dx, y + i, z + dz, theme.pillar.get(i == 0 ? 0 : i == 3 ? 2 : 1));
        }
        if (broken || wide > 1 || theme.cave) return;
        // A capital that is wider than its column.
        String half = theme.stairs + "[half=top,facing=";
        put(x, y + 3, z + 1, half + "north]");
        put(x + 1, y + 3, z, half + "west]");
        put(x - 1, y + 3, z, half + "east]");
        put(x, y + 3, z - 1, half + "south]");
    }

    // ---- Lamps ----

    /** Torches on the walls that are seen, and lanterns on the lower ones. */
    private void lamps(Room room) {
        Strip s = room.inside;
        int count = 0, apart = room.use == Use.BOSS ? 9 : 7;
        for (int x = s.x0() + 1; x <= s.x1(); x++) {
            if (Math.floorMod(x - s.midX(), apart) != apart / 2) continue;
            for (int z = s.z0(); z < s.midZ(); z++) {
                if (kind(x, z) == DungeonPlan.NONE) continue;
                if (count < 3 && kind(x, z) == DungeonPlan.FLOOR && kind(x, z - 1) == DungeonPlan.NONE && !door(x, z, 2) && torch(room, x, z)) count++;
                break;
            }
        }
        // The side of the camera has none, so its corners get a lantern each.
        for (int x : new int[] {s.x0(), s.x1()}) {
            for (int step = 0; step < 4; step++) {
                int cx = x == s.x0() ? x + step : x - step, cz = s.z1() - step;
                if (kind(cx, cz) != DungeonPlan.FLOOR || plan.taken[at(cx, cz)] || plan.path[at(cx, cz)]) continue;
                lamp(room, cx, cz, theme.lantern);
                break;
            }
        }
    }

    private boolean torch(Room room, int x, int z) {
        int y = floor(x, z) + 2;
        if (tops[at(x, z - 1)] <= y) return false;
        if (theme.torch == null) {
            // Set in the wall, as in a monument.
            put(x, y, z - 1, theme.lantern);
            put(x, y - 1, z - 1, theme.lantern);
        } else put(x, y, z, theme.torch + "[facing=south]");
        lamps.add(new Lamp(room.index, x + 0.5f, y + 0.6f, z + 0.4f));
        return true;
    }

    /** One that stands on something. */
    private void lamp(Room room, int x, int z, String light) {
        int y = floor(x, z);
        put(x, y, z, switch (theme) {
            case LUSH_CAVES -> "oak_fence";
            case ICE_CAVES -> "packed_ice_brick_wall";
            case DESERT_TEMPLE -> "sandstone_wall";
            case OCEAN_MONUMENT -> "prismarine_wall";
            case NETHER_FORTRESS -> "nether_brick_wall";
            case BASTION -> "polished_blackstone_brick_wall";
            case ANCIENT_CITY -> "polished_deepslate_wall";
            case THE_END -> "end_stone_brick_wall";
        });
        put(x, y + 1, z, light);
        plan.taken[at(x, z)] = true;
        lamps.add(new Lamp(room.index, x + 0.5f, y + 1.5f, z + 0.5f));
    }

    private boolean door(int x, int z, int near) {
        for (int dz = -near; dz <= near; dz++) for (int dx = -near; dx <= near; dx++) for (Strip hall : plan.halls) if (hall.has(x + dx, z + dz)) return true;
        return false;
    }

    // ---- Decoration ----

    private void decorate(Room room) {
        Strip s = room.inside;
        for (int z = s.z0(); z <= s.z1(); z++) for (int x = s.x0(); x <= s.x1(); x++) {
            if (plan.owner[at(x, z)] != room.index + 1) continue;
            int cell = at(x, z), y = floor(x, z);
            if (kind(x, z) == DungeonPlan.POOL) {
                pool(x, y, z);
                continue;
            }
            if (kind(x, z) != DungeonPlan.FLOOR || !empty(x, y, z) || hall(x, z)) continue;
            boolean north = kind(x, z - 1) == DungeonPlan.NONE && tops[at(x, z - 1)] >= y + 4;
            if (north) back(x, y, z);
            if (!empty(x, y, z)) continue;
            // Small things on the ground, more of them next to the walls.
            float luck = luck(x, 20, z);
            int edge = edges[cell];
            if (edge == 1 && !plan.taken[cell] && !plan.path[cell] && luck < 0.13f) heap(x, y, z);
            else if (luck > (edge < 3 ? 0.76f : 0.95f)) small(x, y, z, luck(x, 21, z), plan.path[cell]);
        }
        if (room.use != Use.START && room.use != Use.REST && room.use != Use.MARKET) for (int i = 0; i < 2 + random.nextInt(2); i++) piece(room);
    }

    /** On the wall behind a floor, which is the one that is seen best. */
    private void back(int x, int y, int z) {
        float luck = luck(x / 2, 30, z), own = luck(x, 31, z);
        int top = tops[at(x, z - 1)];
        switch (theme) {
            case LUSH_CAVES -> {
                if (luck < 0.4f) vines(x, top - 1, z, 1 + (int) (own * 4));
                else if (own < 0.35f) put(x, y + 1 + (int) (luck(x, 32, z) * 2), z, "glow_lichen[down=false,north=true]");
            }
            case ICE_CAVES -> {
                if (own < 0.4f && empty(x, top - 1, z)) {
                    put(x, top - 1, z, "packed_ice");
                    put(x, top - 2, z, "icicle[thickness=tip,vertical_direction=down]");
                }
            }
            case DESERT_TEMPLE -> {
                if (Math.floorMod(x, 5) == 2 && empty(x, y + 2, z)) for (int i = 1; i < 4 && y + i < top - 1; i++) put(x, y + i, z - 1, i == 2 ? "blue_terracotta" : "orange_terracotta");
            }
            case OCEAN_MONUMENT -> {
                if (own < 0.12f) put(x, y + 2, z, "tube_coral_wall_fan[facing=south,waterlogged=false]");
            }
            case NETHER_FORTRESS -> {
                if (Math.floorMod(x, 4) == 1) for (int i = 1; i < 4 && y + i < top - 1; i++) put(x, y + i, z - 1, "nether_brick_fence");
            }
            case BASTION -> {
                if (own < 0.14f && empty(x, top - 2, z)) for (int i = top - 1; i > y + 2; i--) put(x, i, z, i == y + 3 ? "lantern[hanging=true]" : "iron_chain");
            }
            case ANCIENT_CITY -> {
                if (Math.floorMod(x, 6) == 0) for (int i = 0; i < top - y; i++) put(x, y + i, z - 1, i == 0 || i == top - y - 1 ? "reinforced_deepslate" : "polished_basalt");
                else if (own < 0.3f) put(x, y + (int) (luck(x, 32, z) * 3), z, "sculk_vein[north=true,down=false]");
            }
            case THE_END -> {
                if (Math.floorMod(x, 5) == 3) for (int i = 0; i < top - y - 1; i++) put(x, y + i, z - 1, "purpur_pillar");
            }
        }
    }

    private void vines(int x, int top, int z, int length) {
        if (!empty(x, top, z)) return;
        put(x, top, z, "moss_block");
        for (int i = 1; i <= length && empty(x, top - i, z); i++) {
            put(x, top - i, z, (i == length ? "cave_vines" : "cave_vines_plant") + "[berries=" + (luck(x, i, z) < 0.4f) + "]");
        }
    }

    private void pool(int x, int y, int z) {
        float luck = luck(x, 22, z);
        if (theme == Theme.LUSH_CAVES && luck < 0.14f) put(x, y, z, "lily_pad");
        if (theme == Theme.OCEAN_MONUMENT && luck < 0.35f) put(x, y - 1, z, luck < 0.12f ? "seagrass" : luck < 0.2f ? "tube_coral[waterlogged=true]" : luck < 0.27f ? "brain_coral[waterlogged=true]" : "fire_coral[waterlogged=true]");
    }

    /** Something at the foot of a wall that nobody walks through. */
    private void heap(int x, int y, int z) {
        int which = (int) (luck(x, 23, z) * 4);
        String block = switch (theme) {
            case LUSH_CAVES -> List.of("mossy_cobblestone", "azalea", "flowering_azalea", "stone").get(which);
            case ICE_CAVES -> List.of("snow_block", "packed_ice", "snow[layers=6]", "blue_ice").get(which);
            case DESERT_TEMPLE -> List.of("sand", "decorated_pot", "sand", "suspicious_sand").get(which);
            case OCEAN_MONUMENT -> List.of("prismarine", "wet_sponge", "brain_coral_block", "tube_coral_block").get(which);
            case NETHER_FORTRESS -> List.of("netherrack", "nether_brick_wall", "bone_block", "soul_sand").get(which);
            case BASTION -> List.of("blackstone", "basalt", "gilded_blackstone", "polished_blackstone_brick_wall").get(which);
            case ANCIENT_CITY -> List.of("sculk", "cobbled_deepslate", "skeleton_skull", "sculk_catalyst").get(which);
            case THE_END -> List.of("end_stone", "end_stone_brick_wall", "purpur_block", "end_stone").get(which);
        };
        put(x, y, z, block);
        plan.taken[at(x, z)] = true;
    }

    /** Something low that everybody walks through. */
    private void small(int x, int y, int z, float luck, boolean way) {
        int which = (int) (luck * 6);
        String block = switch (theme) {
            case LUSH_CAVES -> List.of("moss_carpet", "short_grass", "fern", "pink_petals[flower_amount=3]", "brown_mushroom", "short_grass").get(which);
            case ICE_CAVES -> List.of("snow[layers=1]", "snow[layers=1]", "snow[layers=1]", "snow[layers=2]", "snow[layers=1]", "ice_crystal").get(way ? 0 : which);
            case DESERT_TEMPLE -> List.of("dead_bush", "short_dry_grass", "tall_dry_grass", "short_dry_grass", "dead_bush", "short_dry_grass").get(which);
            case OCEAN_MONUMENT -> List.of("dead_tube_coral_fan[waterlogged=false]", "tube_coral_fan[waterlogged=false]", "sea_pickle[pickles=2,waterlogged=false]", "fire_coral_fan[waterlogged=false]", "", "").get(which);
            case NETHER_FORTRESS -> List.of("", "", "", "red_mushroom", "brown_mushroom", "").get(which);
            case BASTION -> List.of("", "", "crimson_fungus", "", "", "").get(which);
            case ANCIENT_CITY -> List.of("gray_carpet", "candle[candles=3,lit=true]", "sculk_vein[down=true]", "gray_carpet", "light_gray_carpet", "").get(which);
            case THE_END -> "";
        };
        boolean soil = theme != Theme.LUSH_CAVES || which == 0 || grid.get(x - DungeonPlan.SIZE / 2, y - 1, z - DungeonPlan.SIZE / 2).matches("minecraft:(moss_block|rooted_dirt|coarse_dirt)");
        if (!block.isEmpty() && soil) put(x, y, z, block);
    }

    /** Something larger that people remember a room by, where there is place for it. */
    private void piece(Room room) {
        int[] spot = plan.spot(room, edges, 2, true, null, 0);
        if (spot == null) return;
        int x = spot[0], z = spot[1], y = floor(x, z), which = random.nextInt(3);
        switch (theme) {
            case LUSH_CAVES -> {
                if (which == 0) {
                    put(x, y, z, "big_dripleaf_stem[facing=south]");
                    put(x, y + 1, z, "big_dripleaf[facing=south]");
                    put(x - 1, y, z, "big_dripleaf[facing=west]");
                } else if (which == 1) {
                    // What is left of a mine.
                    for (int i = 0; i < 3; i++) put(x - 1, y + i, z, "oak_fence");
                    for (int i = 0; i < 3; i++) put(x + 1, y + i, z, "oak_fence");
                    for (int i = -1; i < 2; i++) put(x + i, y + 3, z, "oak_planks");
                    put(x, y + 2, z, "lantern[hanging=true]");
                    put(x, y, z, "rail[shape=north_south]");
                    put(x, y, z + 1, "rail[shape=north_south]");
                } else heap(x, z, y, List.of("mossy_cobblestone", "stone", "andesite"));
            }
            case ICE_CAVES -> {
                if (which < 2) spike(x, y, z, which == 0 ? "packed_ice" : "blue_ice");
                else {
                    put(x, y, z, "powder_snow_cauldron[level=3]");
                    put(x + 1, y, z, "barrel[facing=up]");
                    put(x + 1, y + 1, z, "snow[layers=2]");
                }
            }
            case DESERT_TEMPLE -> {
                if (which == 0) for (int i = 0; i < 4; i++) put(x, y + i, z, i == 3 ? "gold_block" : i == 0 ? "chiseled_sandstone" : "cut_sandstone");
                else if (which == 1) heap(x, z, y, List.of("sand", "sand", "suspicious_sand"));
                else {
                    put(x, y, z, "decorated_pot[facing=south]");
                    put(x - 1, y, z, "decorated_pot[facing=west]");
                    put(x + 1, y, z, "cactus");
                }
            }
            case OCEAN_MONUMENT -> {
                String[] corals = {"tube", "brain", "bubble", "fire", "horn"};
                String coral = corals[random.nextInt(corals.length)];
                heap(x, z, y, List.of(coral + "_coral_block", corals[random.nextInt(corals.length)] + "_coral_block"));
                put(x, y + 2, z, coral + "_coral_fan[waterlogged=false]");
            }
            case NETHER_FORTRESS -> {
                if (which == 0) for (int dz = -1; dz < 2; dz++) for (int dx = -1; dx < 2; dx++) {
                    put(x + dx, y - 1, z + dz, "soul_sand");
                    put(x + dx, y, z + dz, "nether_wart[age=" + random.nextInt(4) + "]");
                } else if (which == 1) {
                    put(x, y, z, "chiseled_nether_bricks");
                    put(x, y + 1, z, "wither_skeleton_skull[rotation=0]");
                } else {
                    put(x, y, z, "nether_brick_wall");
                    put(x, y + 1, z, "nether_brick_wall");
                    put(x, y + 2, z, "glowstone");
                }
            }
            case BASTION -> {
                if (which == 0) heap(x, z, y, List.of("gold_block", "gilded_blackstone", "raw_gold_block"));
                else if (which == 1) for (int i = 0; i < 4; i++) put(x, y + i, z, i == 3 ? "piglin_head[rotation=0]" : "polished_basalt");
                else heap(x, z, y, List.of("magma_block", "blackstone", "basalt"));
            }
            case ANCIENT_CITY -> {
                if (which == 0) {
                    for (int dz = -1; dz < 2; dz++) for (int dx = -1; dx < 2; dx++) put(x + dx, y - 1, z + dz, "sculk");
                    put(x, y, z, "sculk_shrieker");
                    put(x + 1, y, z + 1, "sculk_sensor");
                } else if (which == 1) {
                    put(x, y, z, "soul_sand");
                    put(x, y + 1, z, "soul_fire");
                    for (Side side : Side.values()) put(x + side.dx, y, z + side.dz, "deepslate_tile_stairs[facing=" + side.back().facing() + "]");
                } else {
                    for (int i = 0; i < 3; i++) put(x, y + i, z, i == 2 ? "skeleton_skull" : "polished_deepslate_wall");
                    put(x + 1, y, z, "candle[candles=4,lit=true]");
                }
            }
            case THE_END -> {
                if (which < 2) {
                    int high = 2 + random.nextInt(2);
                    put(x, y - 1, z, "end_stone");
                    for (int i = 0; i < high; i++) put(x, y + i, z, "chorus_plant");
                    put(x, y + high, z, "chorus_flower");
                    put(x + 1, y + high - 1, z, "chorus_plant");
                    put(x + 1, y + high, z, "chorus_flower[age=5]");
                } else {
                    for (int i = 0; i < 3; i++) put(x, y + i, z, i == 1 ? "crying_obsidian" : "obsidian");
                    put(x, y + 3, z, "end_rod");
                }
            }
        }
    }

    /** Some blocks that lie one on another. */
    private void heap(int x, int z, int y, List<String> blocks) {
        for (int dz = -1; dz < 2; dz++) for (int dx = -1; dx < 2; dx++) {
            int high = dx == 0 && dz == 0 ? 2 : dx == 0 || dz == 0 ? random.nextInt(2) : random.nextInt(4) == 0 ? 1 : 0;
            for (int i = 0; i < high; i++) put(x + dx, y + i, z + dz, blocks.get(random.nextInt(blocks.size())));
        }
    }

    private void spike(int x, int y, int z, String block) {
        int high = 3 + random.nextInt(2);
        for (int i = 0; i < high; i++) put(x, y + i, z, block);
        for (Side side : Side.values()) for (int i = random.nextInt(3) - 1; i >= 0; i--) put(x + side.dx, y + i, z + side.dz, block);
    }
}
