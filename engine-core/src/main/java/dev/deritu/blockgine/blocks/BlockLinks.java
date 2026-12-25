package dev.deritu.blockgine.blocks;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** The state of the blocks that depend on those around them, such as fences and the corners of stairs, when their name does not say it. The rules are those of Minecraft. */
public final class BlockLinks {
    /** The blocks around one, up to two places away along each axis. Null is nothing. */
    @FunctionalInterface
    public interface Around {
        Block at(int x, int y, int z);
    }

    /** Full ones that no fence holds on to. */
    private static final Pattern LOOSE = Pattern.compile(".*_leaves|barrier|(carved_)?pumpkin|jack_o_lantern|melon|(.*_)?shulker_box|.*cauldron|composter|hopper|scaffolding|piston_head");
    private static final Pattern POWER = Pattern.compile("redstone_(wire|torch|wall_torch|block)|repeater|comparator|lever|.*_(button|pressure_plate)|target|observer|daylight_detector|tripwire_hook|detector_rail");
    /** Such a small thing on a wall needs a post under it. */
    private static final Pattern RAISES = Pattern.compile("(soul_|redstone_|copper_)?torch|tripwire|.*_(sign|banner|pressure_plate)");
    /** An arm of a wall to the north, and its post. */
    private static final float[] ARM = {7 / 16f, 0, 0, 9 / 16f, 1, 9 / 16f}, MIDDLE = {7 / 16f, 0, 7 / 16f, 9 / 16f, 1, 9 / 16f};
    private static final List<String> SIX = List.of("north", "east", "south", "west", "up", "down");

    private BlockLinks() {}

    /** The block with the state that it has there. */
    public static Block of(Block block, Around around) {
        Map<String, String> more = switch (block.link) {
            case NONE -> null;
            case STAIRS -> block.state.containsKey("shape") ? null : Map.of("shape", corner(block, around));
            case TALL -> block.state.containsKey("half") ? null : tall(block, around);
            case SNOWY -> block.state.containsKey("snowy") || !snow(around.at(0, 1, 0)) ? null : Map.of("snowy", "true");
            case RAIL -> block.state.containsKey("shape") ? null : Map.of("shape", rail(around));
            case GATE -> {
                int side = block.facing();
                yield !block.state.containsKey("in_wall") && (is(beside(around, side + 1), Block.Link.WALL) || is(beside(around, side + 3), Block.Link.WALL)) ? Map.of("in_wall", "true") : null;
            }
            default -> block.state.keySet().stream().anyMatch(SIX::contains) ? null : sides(block, around);
        };
        return more == null ? block : block.with(more);
    }

    private static Block beside(Around around, int side) {
        return around.at(Block.X[side & 3], 0, Block.Z[side & 3]);
    }

    private static boolean is(Block block, Block.Link link) {
        return block != null && block.link == link;
    }

    private static boolean snow(Block block) {
        return block != null && (block.id.equals("snow") || block.id.equals("snow_block") || block.id.equals("powder_snow"));
    }

    /** Whether the block at one of the sides holds a fence. */
    private static boolean holds(Block block, Around around, int side) {
        if (block.full()) return !LOOSE.matcher(block.id).matches();
        if (block.link != Block.Link.STAIRS) return false;
        int back = block.facing(), wanted = side + 2 & 3, dx = Block.X[side], dz = Block.Z[side];
        if (back == wanted) return true;
        if ((back + wanted) % 2 == 0) return false;
        // At an inner corner a second side is whole.
        String shape = block.state.containsKey("shape") ? block.state("shape", "") : corner(block, (x, y, z) -> around.at(x + dx, y, z + dz));
        return shape.equals(wanted == (back + 3 & 3) ? "inner_left" : "inner_right");
    }

    private static Map<String, String> sides(Block block, Around around) {
        Map<String, String> more = new HashMap<>();
        boolean[] on = new boolean[4];
        for (int side = 0; side < 4; side++) {
            on[side] = joins(block, beside(around, side), around, side);
            more.put(Block.SIDES.get(side), Boolean.toString(on[side]));
        }
        switch (block.link) {
            case WALL -> wall(on, around, more);
            case WIRE -> {
                for (int side = 0; side < 4; side++) {
                    Block over = around.at(Block.X[side], 1, Block.Z[side]), roof = around.at(0, 1, 0), under = around.at(Block.X[side], -1, Block.Z[side]), next = beside(around, side);
                    boolean up = is(over, Block.Link.WIRE) && next != null && next.full() && (roof == null || !roof.full());
                    on[side] |= up || is(under, Block.Link.WIRE) && (next == null || !next.full());
                    more.put(Block.SIDES.get(side), up ? "up" : on[side] ? "side" : "none");
                }
                // One end alone goes on to the other side.
                int count = 0;
                for (boolean one : on) if (one) count++;
                if (count == 1) for (int side = 0; side < 4; side++) if (on[side]) more.put(Block.SIDES.get(side + 2 & 3), "side");
            }
            case MULTIFACE -> {
                more.put("up", Boolean.toString(full(around.at(0, 1, 0))));
                if (!block.id.equals("vine")) more.put("down", Boolean.toString(full(around.at(0, -1, 0))));
                // Alone in the air it would not be seen.
                if (!more.containsValue("true")) more.put(block.id.equals("vine") ? "north" : "down", "true");
            }
            case CHORUS -> {
                more.put("up", Boolean.toString(joins(block, around.at(0, 1, 0), around, 0)));
                Block under = around.at(0, -1, 0);
                more.put("down", Boolean.toString(joins(block, under, around, 0) || under != null && under.id.equals("end_stone")));
            }
            default -> { }
        }
        return more;
    }

    private static boolean full(Block block) {
        return block != null && block.full();
    }

    /** Whether something goes on toward the block at one of its sides. */
    private static boolean joins(Block block, Block next, Around around, int side) {
        if (next == null) return false;
        return switch (block.link) {
            case FENCE -> next.link == Block.Link.FENCE && block.id.equals("nether_brick_fence") == next.id.equals("nether_brick_fence") || across(next, side) || holds(next, around, side);
            case PANE -> next.link == Block.Link.PANE || next.link == Block.Link.WALL || holds(next, around, side);
            case WALL -> next.link == Block.Link.WALL || next.link == Block.Link.PANE || across(next, side) || holds(next, around, side);
            case WIRE -> POWER.matcher(next.id).matches();
            case MULTIFACE -> next.full();
            case CHORUS -> next.id.startsWith("chorus_");
            default -> false;
        };
    }

    /** A gate that closes the way of the fence. */
    private static boolean across(Block gate, int side) {
        return gate.link == Block.Link.GATE && (gate.facing() + side) % 2 == 1;
    }

    private static void wall(boolean[] on, Around around, Map<String, String> more) {
        Block over = around.at(0, 1, 0);
        float[][] foot = foot(over, around);
        boolean[] tall = new boolean[4];
        for (int side = 0; side < 4; side++) {
            tall[side] = on[side] && covers(foot, BlockShapes.turn(ARM, side));
            more.put(Block.SIDES.get(side), !on[side] ? "none" : tall[side] ? "tall" : "low");
        }
        boolean straight = on[0] == on[2] && on[1] == on[3] && (on[0] || on[1]), post = !straight;
        if (straight && is(over, Block.Link.WALL)) {
            Around higher = (x, y, z) -> around.at(x, y + 1, z);
            boolean[] up = new boolean[4];
            for (int side = 0; side < 4; side++) up[side] = joins(over, beside(higher, side), higher, side);
            post = over.state("up", Boolean.toString(up[0] != up[2] || up[1] != up[3] || !up[0] && !up[1])).equals("true");
        }
        if (straight && !(tall[0] && tall[2] || tall[1] && tall[3])) post |= over != null && RAISES.matcher(over.id).matches() || covers(foot, MIDDLE);
        more.put("up", Boolean.toString(post));
    }

    /** What touches the wall under a block. */
    private static float[][] foot(Block over, Around around) {
        if (over == null) return BlockShapes.NONE;
        Around higher = (x, y, z) -> around.at(x, y + 1, z);
        return switch (over.link) {
            case STAIRS -> over.state.containsKey("shape") ? over.boxes() : over.with(Map.of("shape", corner(over, higher))).boxes();
            case FENCE, PANE, WALL -> {
                if (over.state.keySet().stream().anyMatch(SIX::contains)) yield over.boxes();
                Map<String, String> sides = new HashMap<>();
                for (int side = 0; side < 4; side++) sides.put(Block.SIDES.get(side), Boolean.toString(joins(over, beside(higher, side), higher, side)));
                yield over.with(sides).boxes();
            }
            default -> over.boxes();
        };
    }

    private static boolean covers(float[][] foot, float[] part) {
        for (float[] box : foot) if (box[1] == 0 && box[0] <= part[0] && box[2] <= part[2] && box[3] >= part[3] && box[5] >= part[5]) return true;
        return false;
    }

    private static Map<String, String> tall(Block block, Around around) {
        Block under = around.at(0, -1, 0), over = around.at(0, 1, 0);
        // Three in a row are one and a half.
        boolean upper = under != null && under.id.equals(block.id) && !under.state("half", "lower").equals("upper"), door = block.id.endsWith("_door");
        Block other = upper ? under : over != null && over.id.equals(block.id) ? over : null;
        Map<String, String> more = new HashMap<>(Map.of("half", upper ? "upper" : "lower"));
        if (door && other != null) for (String property : List.of("facing", "hinge", "open")) {
            if (!block.state.containsKey(property) && other.state.containsKey(property)) more.put(property, other.state.get(property));
        }
        return more;
    }

    private static boolean stairs(Block block, Block like) {
        return is(block, Block.Link.STAIRS) && block.state("half", "bottom").equals(like.state("half", "bottom"));
    }

    private static String corner(Block block, Around around) {
        int side = block.facing();
        Block behind = beside(around, side);
        if (stairs(behind, block) && (behind.facing() + side) % 2 == 1 && free(block, around, behind.facing() + 2)) return behind.facing() == (side + 3 & 3) ? "outer_left" : "outer_right";
        Block front = beside(around, side + 2);
        if (stairs(front, block) && (front.facing() + side) % 2 == 1 && free(block, around, front.facing())) return front.facing() == (side + 3 & 3) ? "inner_left" : "inner_right";
        return "straight";
    }

    private static boolean free(Block block, Around around, int side) {
        Block other = beside(around, side);
        return !stairs(other, block) || other.facing() != block.facing();
    }

    private static String rail(Around around) {
        boolean[] on = new boolean[4];
        for (int side = 0; side < 4; side++) {
            Block next = beside(around, side), over = around.at(Block.X[side], 1, Block.Z[side]);
            boolean up = over != null && over.id.endsWith("rail");
            if (up && around.at(0, 1, 0) == null) return "ascending_" + Block.SIDES.get(side);
            on[side] = next != null && next.id.endsWith("rail");
        }
        if (on[0] || on[2]) {
            if (!on[1] && !on[3] || on[0] && on[2]) return "north_south";
            return (on[2] ? "south" : "north") + (on[1] ? "_east" : "_west");
        }
        return on[1] || on[3] ? "east_west" : "north_south";
    }
}
