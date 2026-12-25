package dev.deritu.blockgine.blocks;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.regex.Pattern;

/** Which state a block gets when somebody places it, much as Minecraft does: stairs go up away from who builds, and trunks lie along the side that was touched. */
public final class BlockPlace {
    /** A block next to the place that was chosen, or in it. */
    public record Part(int x, int y, int z, String name) {}

    /** What is around the place, by its distance. */
    public interface Around {
        String at(int x, int y, int z);
    }

    private static final Pattern REPLACED = Pattern.compile("(short_|tall_)?(dry_)?grass|(large_)?fern|(dead_)?bush|(tall_)?seagrass|vine|glow_lichen|leaf_litter|snow|fire|soul_fire|water|lava");
    /** These look the same way as who places them. */
    private static final Pattern AHEAD = Pattern.compile(".*_(stairs|door|bed|fence_gate)");
    /** And these away from the side that they were put on. */
    private static final Pattern OUT = Pattern.compile("ladder|.*wall_(torch|sign|banner|skull|head|fan)|.*rod|.*amethyst.*|.*shulker_box|tripwire_hook");

    private BlockPlace() {}

    /** Whether another block may take its place, as with grass and water. */
    public static boolean replaced(String name) {
        return name == null || REPLACED.matcher(Block.of(name).id).matches();
    }

    /**
     * What to put for a block of the inventory. {@code has} gives the properties of a block, or null when there is no such one. {@code outX}, {@code outY}
     * and {@code outZ} are the direction of the side that was touched, {@code high} says that it was in its upper half, and {@code look} is
     * where who places it looks to: 0 north, 1 east, 2 south and 3 west.
     */
    public static List<Part> parts(String name, Function<String, Map<String, Set<String>>> has, int outX, int outY, int outZ, boolean high, int look, Around around) {
        if (name.indexOf('[') >= 0) return List.of(new Part(0, 0, 0, name));
        String id = Block.of(name).id;
        int side = outX > 0 ? 1 : outX < 0 ? 3 : outZ > 0 ? 2 : 0;
        if (outY == 0) {
            String wall = id.endsWith("_hanging_sign") ? id.replace("_hanging_sign", "_wall_hanging_sign") : id.replaceFirst("(torch|sign|banner|skull|head|fan)$", "wall_$1");
            if (!wall.equals(id) && has.apply(wall) != null) id = wall;
        }
        Map<String, Set<String>> properties = has.apply(id);
        if (properties == null) properties = Map.of();
        Set<String> facing = properties.getOrDefault("facing", Set.of()), half = properties.getOrDefault("half", Set.of());
        Map<String, String> state = new TreeMap<>();
        boolean top = outY < 0 || outY == 0 && high;
        if (!facing.isEmpty()) {
            boolean trapdoor = id.endsWith("trapdoor"), onWall = properties.containsKey("face") && outY == 0;
            int to = AHEAD.matcher(id).matches() && !trapdoor || properties.containsKey("face") && outY != 0 ? look : outY == 0 && (trapdoor || onWall || OUT.matcher(id).matches()) ? side : look + 2 & 3;
            String said = Block.SIDES.get(to);
            if (id.equals("hopper")) said = outY != 0 ? "down" : Block.SIDES.get(side + 2 & 3);
            else if (facing.contains("up")) said = outY > 0 ? "up" : outY < 0 ? "down" : Block.SIDES.get(side);
            if (facing.contains(said)) state.put("facing", said);
        }
        if (properties.containsKey("face")) state.put("face", outY > 0 ? "floor" : outY < 0 ? "ceiling" : "wall");
        if (properties.containsKey("axis")) {
            String axis = outY != 0 ? "y" : outX != 0 ? "x" : "z";
            state.put("axis", properties.get("axis").contains(axis) ? axis : look % 2 == 0 ? "x" : "z");
        }
        if (half.contains("top")) state.put("half", top ? "top" : "bottom");
        if (id.endsWith("_slab")) state.put("type", top ? "top" : "bottom");
        if (properties.containsKey("hanging") && outY < 0) state.put("hanging", "true");
        // The usual rails find their way by themselves.
        if (id.endsWith("_rail")) state.put("shape", look % 2 == 0 ? "north_south" : "east_west");
        List<Part> parts = new ArrayList<>();
        if (Block.TALL.matcher(id).matches()) {
            if (properties.containsKey("hinge")) {
                String left = around.at(Block.X[look + 3 & 3], 0, Block.Z[look + 3 & 3]);
                boolean pair = left != null && Block.of(left).id.equals(id) && !Block.of(left).state("hinge", "left").equals("right");
                state.put("hinge", pair ? "right" : "left");
            }
            state.put("half", "lower");
            parts.add(new Part(0, 0, 0, Block.name(id, state)));
            state.put("half", "upper");
            parts.add(new Part(0, 1, 0, Block.name(id, state)));
        } else if (id.endsWith("_bed")) {
            state.put("facing", Block.SIDES.get(look));
            state.put("part", "foot");
            parts.add(new Part(0, 0, 0, Block.name(id, state)));
            state.put("part", "head");
            parts.add(new Part(Block.X[look], 0, Block.Z[look], Block.name(id, state)));
        } else parts.add(new Part(0, 0, 0, Block.name(id, state)));
        return parts;
    }

    /** Where the other half of a door, a bed or a tall plant is, or null. */
    public static int[] partner(String name) {
        Block block = Block.of(name);
        if (Block.TALL.matcher(block.id).matches() && block.state.containsKey("half")) return new int[] {0, block.state("half", "lower").equals("upper") ? -1 : 1, 0};
        if (!block.id.endsWith("_bed") || !block.state.containsKey("part")) return null;
        int way = block.state("part", "foot").equals("head") ? -1 : 1;
        return new int[] {Block.X[block.facing()] * way, 0, Block.Z[block.facing()] * way};
    }

    /** Another block in the place of one, which keeps what both have: stairs go on looking to the same side. */
    public static String instead(String old, String name, Function<String, Map<String, Set<String>>> has) {
        Map<String, Set<String>> properties = name.indexOf('[') >= 0 ? null : has.apply(Block.of(name).id);
        if (properties == null) return name;
        Map<String, String> state = new TreeMap<>(Block.of(old).state);
        state.entrySet().removeIf(entry -> !properties.getOrDefault(entry.getKey(), Set.of()).contains(entry.getValue()));
        return Block.name(Block.of(name).id, state);
    }
}
