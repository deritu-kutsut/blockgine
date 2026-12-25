package dev.deritu.blockgine.blocks;

import dev.deritu.blockgine.scene.BlockGrid;
import org.joml.Vector3f;

/** Which block of a grid is under the pointer. */
public final class GridRay {
    /** A block, the side of it that is touched, with the direction that it looks to, and where from 0 to 1 inside the place of the block. */
    public record Hit(int x, int y, int z, int outX, int outY, int outZ, Vector3f at, float distance) {}

    /** Around what is not solid, such as a flower. */
    private static final float[][] SMALL = {{0.15f, 0, 0.15f, 0.85f, 0.8f, 0.85f}}, FLAT = {{0, 0, 0, 1, 0.1f, 1}};
    private Object family;
    private Block[] blocks = {null};

    private Block block(BlockGrid.Frozen grid, int x, int y, int z) {
        int number = grid.number(x, y, z);
        if (number == 0) return null;
        if (family != grid.family()) blocks = new Block[] {null};
        family = grid.family();
        if (blocks.length <= number) {
            int known = blocks.length;
            blocks = java.util.Arrays.copyOf(blocks, grid.names().size());
            for (int i = known; i < blocks.length; i++) blocks[i] = Block.of(grid.names().get(i));
        }
        return blocks[number];
    }

    /** {@code origin} is seen from the grid, and {@code way} has length 1. Null when there is nothing. Liquids only count with {@code wet}. */
    public Hit cast(BlockGrid.Frozen grid, Vector3f origin, Vector3f way, float reach, boolean wet) {
        int[] at = new int[3], step = new int[3];
        float[] next = new float[3], each = new float[3];
        for (int i = 0; i < 3; i++) {
            at[i] = (int) Math.floor(origin.get(i));
            step[i] = way.get(i) < 0 ? -1 : 1;
            each[i] = Math.abs(way.get(i)) < 1e-7f ? Float.POSITIVE_INFINITY : 1 / Math.abs(way.get(i));
            next[i] = each[i] == Float.POSITIVE_INFINITY ? each[i] : (way.get(i) < 0 ? origin.get(i) - at[i] : at[i] + 1 - origin.get(i)) * each[i];
        }
        for (float gone = 0; gone <= reach; ) {
            Block block = block(grid, at[0], at[1], at[2]);
            if (block != null && (wet || !block.id.equals("water") && !block.id.equals("lava"))) {
                Hit hit = hit(BlockLinks.of(block, (x, y, z) -> block(grid, at[0] + x, at[1] + y, at[2] + z)), at, origin, way);
                if (hit != null && hit.distance <= reach) return hit;
            }
            int axis = next[0] <= next[1] && next[0] <= next[2] ? 0 : next[1] <= next[2] ? 1 : 2;
            gone = next[axis];
            next[axis] += each[axis];
            at[axis] += step[axis];
        }
        return null;
    }

    private static Hit hit(Block block, int[] at, Vector3f origin, Vector3f way) {
        float[][] boxes = block.boxes().length > 0 ? block.boxes() : block.id.matches(".*(rail|carpet|pressure_plate)|redstone_wire|snow|leaf_litter|pink_petals|wildflowers|lily_pad") ? FLAT
                : block.id.equals("water") || block.id.equals("lava") ? BlockShapes.FULL : SMALL;
        Hit best = null;
        for (float[] box : boxes) {
            float near = 0, far = Float.POSITIVE_INFINITY;
            int side = -1;
            boolean misses = false;
            for (int i = 0; i < 3; i++) {
                float o = origin.get(i) - at[i], d = way.get(i);
                if (Math.abs(d) < 1e-7f) {
                    misses |= o < box[i] || o > box[i + 3];
                    continue;
                }
                float a = (box[i] - o) / d, b = (box[i + 3] - o) / d;
                if (Math.min(a, b) > near) {
                    near = Math.min(a, b);
                    side = i;
                }
                far = Math.min(far, Math.max(a, b));
            }
            // From the inside there is no side to touch.
            if (misses || near > far || side < 0 || best != null && near >= best.distance) continue;
            int out = way.get(side) < 0 ? 1 : -1;
            best = new Hit(at[0], at[1], at[2], side == 0 ? out : 0, side == 1 ? out : 0, side == 2 ? out : 0, new Vector3f(way).mul(near).add(origin).sub(at[0], at[1], at[2]), near);
        }
        return best;
    }
}
