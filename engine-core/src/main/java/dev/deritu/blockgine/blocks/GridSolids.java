package dev.deritu.blockgine.blocks;

import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.physics.PhysicsWorld;
import dev.deritu.blockgine.physics.Volume;
import dev.deritu.blockgine.scene.BlockGrid;
import dev.deritu.blockgine.scene.BlockGrid.Section;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.joml.Vector3f;

/** What is solid of a grid of blocks, in as few boxes as it finds quickly. The same grid always gives the same boxes in the same order. */
public final class GridSolids {
    /** How high the players walk up on blocks: the half of a slab or of a stair, as in Minecraft, but never a whole block. */
    public static final float STEP = 0.6f;
    private static final int SIZE = BlockGrid.SECTION, SHIFT = Integer.numberOfTrailingZeros(SIZE);
    /** Enough for a mountain. The rest of a file with more is not solid. */
    private static final int MAX_BOXES = 400_000;

    /** The places with the same solid shape, one bit for each: a row of a section is a word. */
    private static final class Same {
        final float[] shape;
        final Map<Section, short[]> rows = new LinkedHashMap<>();
        private Section last;
        private short[] kept;

        Same(float[] shape) {
            this.shape = shape;
        }

        short[] section(int x, int y, int z) {
            if (last == null || last.x() != x || last.y() != y || last.z() != z) {
                last = new Section(x, y, z);
                kept = rows.get(last);
            }
            return kept;
        }

        boolean has(int x, int y, int z) {
            short[] section = section(x >> SHIFT, y >> SHIFT, z >> SHIFT);
            return section != null && (section[(y & SIZE - 1) * SIZE + (z & SIZE - 1)] >> (x & SIZE - 1) & 1) != 0;
        }

        boolean has(int x0, int x1, int y, int z) {
            for (int x = x0; x < x1; x++) {
                if ((x & SIZE - 1) == 0 && x + SIZE <= x1) {
                    short[] section = section(x >> SHIFT, y >> SHIFT, z >> SHIFT);
                    if (section == null || section[(y & SIZE - 1) * SIZE + (z & SIZE - 1)] != -1) return false;
                    x += SIZE - 1;
                } else if (!has(x, y, z)) return false;
            }
            return true;
        }

        void take(int x0, int x1, int y, int z) {
            for (int x = x0; x < x1; x++) section(x >> SHIFT, y >> SHIFT, z >> SHIFT)[(y & SIZE - 1) * SIZE + (z & SIZE - 1)] &= (short) ~(1 << (x & SIZE - 1));
        }
    }

    private GridSolids() {}

    /** Adds what is solid of a grid to a world, and its liquids and ladders. */
    public static void add(PhysicsWorld world, BlockGrid grid) {
        for (Box box : of(grid)) world.addFixed(box, STEP);
        for (Volume volume : volumes(grid)) world.add(volume);
    }

    /** How far around it a block of scaffolding, which is solid, can be climbed. */
    private static final float AROUND = 0.1f;
    /** What lava made of blocks takes each half second. */
    private static final float LAVA = 15;

    /** Whether there are liquids or things to climb among the blocks of a grid, also if they are only a picture. */
    public static boolean wouldWork(BlockGrid grid) {
        BlockGrid.Frozen frozen = grid.freeze();
        List<String> names = frozen.names();
        for (int i = 1; i < names.size(); i++) {
            if (kind(Block.of(names.get(i))) == null) continue;
            int wanted = i;
            for (var cells : frozen.sections().values()) for (int k = 0; k < cells.length; k++) if (cells[k] == wanted) return true;
        }
        return false;
    }

    /** The liquids of a grid and what can be climbed in it, where its entity is. None when they are only a picture. */
    public static List<Volume> volumes(BlockGrid grid) {
        List<Volume> out = new ArrayList<>();
        if (!Boolean.TRUE.equals(grid.swimAndClimb)) return out;
        Vector3f at = grid.entity().worldMatrix().getTranslation(new Vector3f());
        BlockGrid.Frozen frozen = grid.freeze();
        Block[] blocks = new Block[frozen.names().size()];
        boolean any = false;
        for (int i = 1; i < blocks.length; i++) {
            blocks[i] = Block.of(frozen.names().get(i));
            any |= kind(blocks[i]) != null;
        }
        if (!any) return out;
        Map<Volume.Kind, Map<List<Float>, Same>> kinds = new java.util.EnumMap<>(Volume.Kind.class);
        frozen.sections().forEach((section, cells) -> {
            int sx = section.x() * SIZE, sy = section.y() * SIZE, sz = section.z() * SIZE;
            for (int i = 0; i < cells.length; i++) {
                Volume.Kind kind = blocks[cells[i]] == null ? null : kind(blocks[cells[i]]);
                if (kind == null) continue;
                int x = i & SIZE - 1, z = i >> SHIFT & SIZE - 1, y = i >> 2 * SHIFT;
                float[] box = {0, 0, 0, 1, 1, 1};
                if (kind.liquid()) {
                    Block above = blocks[frozen.number(sx + x, sy + y + 1, sz + z)];
                    if (above == null || kind(above) != kind) box[4] = blocks[cells[i]].depth();
                } else if (blocks[cells[i]].full()) box = new float[] {-AROUND, 0, -AROUND, 1 + AROUND, 1, 1 + AROUND};
                float[] shape = box;
                mark(kinds.computeIfAbsent(kind, key -> new LinkedHashMap<>()).computeIfAbsent(List.of(box[0], box[1], box[2], box[3], box[4], box[5]), key -> new Same(shape)), section, x, y, z);
            }
        });
        kinds.forEach((kind, shapes) -> {
            List<Box> boxes = new ArrayList<>();
            for (Same same : shapes.values()) boxes(same, at, boxes);
            for (Box box : boxes) {
                Volume volume = new Volume(kind, box);
                if (kind == Volume.Kind.LAVA) volume.harm = LAVA;
                out.add(volume);
            }
        });
        return out;
    }

    /** What a block is for who is in it, or null. */
    private static Volume.Kind kind(Block block) {
        return block.wet() ? Volume.Kind.WATER : block.id.equals("lava") ? Volume.Kind.LAVA : block.climbs() ? Volume.Kind.LADDER : null;
    }

    /** The boxes of a grid, where its entity is. */
    public static List<Box> of(BlockGrid grid) {
        Vector3f at = grid.entity().worldMatrix().getTranslation(new Vector3f());
        BlockGrid.Frozen frozen = grid.freeze();
        Block[] blocks = new Block[frozen.names().size()];
        for (int i = 1; i < blocks.length; i++) blocks[i] = Block.of(frozen.names().get(i));
        Map<List<Float>, Same> shapes = new LinkedHashMap<>();
        Same full = new Same(BlockShapes.FULL[0]);
        shapes.put(Arrays.asList(0f, 0f, 0f, 1f, 1f, 1f), full);
        frozen.sections().forEach((section, cells) -> {
            int sx = section.x() * SIZE, sy = section.y() * SIZE, sz = section.z() * SIZE;
            for (int i = 0; i < cells.length; i++) {
                Block block = blocks[cells[i]];
                if (block == null) continue;
                int x = i & SIZE - 1, z = i >> SHIFT & SIZE - 1, y = i >> 2 * SHIFT;
                if (block.full()) {
                    mark(full, section, x, y, z);
                    continue;
                }
                Block linked = BlockLinks.of(block, (dx, dy, dz) -> blocks[frozen.number(sx + x + dx, sy + y + dy, sz + z + dz)]);
                for (float[] box : linked.boxes()) {
                    mark(shapes.computeIfAbsent(List.of(box[0], box[1], box[2], box[3], box[4], box[5]), key -> new Same(box)), section, x, y, z);
                }
            }
        });
        List<Box> out = new ArrayList<>();
        for (Same same : shapes.values()) boxes(same, at, out);
        return out;
    }

    private static void mark(Same same, Section section, int x, int y, int z) {
        same.rows.computeIfAbsent(section, key -> new short[SIZE * SIZE])[y * SIZE + z] |= (short) (1 << x);
    }

    /** Each box grows along X, then along Z and then up, as far as the shape goes from side to side of its blocks. */
    private static void boxes(Same same, Vector3f at, List<Box> out) {
        float[] s = same.shape;
        boolean alongX = s[0] == 0 && s[3] == 1, alongY = s[1] == 0 && s[4] == 1, alongZ = s[2] == 0 && s[5] == 1;
        for (var entry : same.rows.entrySet()) {
            short[] rows = entry.getValue();
            for (int row = 0; row < rows.length; row++) {
                while (rows[row] != 0) {
                    int x0 = entry.getKey().x() * SIZE + Integer.numberOfTrailingZeros(rows[row]), y0 = entry.getKey().y() * SIZE + row / SIZE, z0 = entry.getKey().z() * SIZE + row % SIZE;
                    int x1 = x0 + 1, y1 = y0 + 1, z1 = z0 + 1;
                    while (alongX && same.has(x1, y0, z0)) x1++;
                    while (alongZ && same.has(x0, x1, y0, z1)) z1++;
                    while (alongY && layer(same, x0, x1, y1, z0, z1)) y1++;
                    for (int y = y0; y < y1; y++) for (int z = z0; z < z1; z++) same.take(x0, x1, y, z);
                    if (out.size() == MAX_BOXES) return;
                    out.add(new Box(at.x + x0 + s[0], at.y + y0 + s[1], at.z + z0 + s[2], at.x + x1 - 1 + s[3], at.y + y1 - 1 + s[4], at.z + z1 - 1 + s[5]));
                }
            }
        }
    }

    private static boolean layer(Same same, int x0, int x1, int y, int z0, int z1) {
        for (int z = z0; z < z1; z++) if (!same.has(x0, x1, y, z)) return false;
        return true;
    }
}
