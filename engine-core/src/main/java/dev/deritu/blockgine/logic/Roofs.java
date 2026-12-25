package dev.deritu.blockgine.logic;

import dev.deritu.blockgine.blocks.Block;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.scene.BlockGrid;
import dev.deritu.blockgine.scene.BoxCollider;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.joml.Vector3f;

/**
 * How high the highest solid thing or liquid of each square metre of a level is. Rain falls down to there, and what is lower is dry.
 * It looks at every block, so make it while a level loads.
 */
public final class Roofs {
    /** Where there is nothing below the sky. */
    public static final float NONE = -512;
    /** The largest side in metres. What is further out has no roof. */
    private static final int LARGEST = 1024;

    /** A solid box that a mover carries, and where its mover was when it was last looked at. */
    private static final class Carried {
        final MovingPart part;
        final Box box;
        final boolean turns;
        final Vector3f offset = new Vector3f();
        float turn;

        Carried(MovingPart part, Box box, boolean turns) {
            this.part = part;
            this.box = box;
            this.turns = turns;
        }
    }

    /** The west and the north edge, and how many columns there are on each side, which is a power of two. */
    public final int x, z, size;
    private final float[] fixed, now;
    private final List<Carried> carried = new ArrayList<>();
    private int[] pixels;
    private int version = 1;

    public Roofs(Scene level) {
        List<Box> boxes = new ArrayList<>();
        Map<Entity, MovingPart> parts = new HashMap<>();
        for (MovingPart part : MovingPart.of(level, null)) parts.put(part.mover.entity(), part);
        for (BoxCollider collider : level.all(BoxCollider.class)) {
            if (Pushable.carrier(collider.entity()) != null) continue;
            MovingPart part = parts.get(MovingPart.carrier(collider.entity()));
            if (part == null) boxes.add(collider.box());
            else carried.add(new Carried(part, collider.box(), collider.turns()));
        }
        // Those that a signal brings are not there yet.
        for (Liquid liquid : level.all(Liquid.class)) if (liquid.hears().isEmpty() && liquid.width > 0 && liquid.height > 0 && liquid.depth > 0) boxes.add(liquid.box());
        float[] edges = {Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        for (Box box : boxes) reach(edges, box.minX(), box.minZ(), box.maxX(), box.maxZ());
        for (Carried each : carried) {
            float far = Math.abs(each.part.mover.moveX) + Math.abs(each.part.mover.moveZ) + (float) (each.part.mover.turn == 0 ? 0 : Math.hypot(each.box.centerX() - each.part.home.x, each.box.centerZ() - each.part.home.z) * 2);
            reach(edges, each.box.minX() - far, each.box.minZ() - far, each.box.maxX() + far, each.box.maxZ() + far);
        }
        List<BlockGrid> grids = level.all(BlockGrid.class);
        for (BlockGrid grid : grids) {
            Vector3f at = grid.entity().worldMatrix().getTranslation(new Vector3f());
            for (BlockGrid.Section s : grid.sections()) {
                float west = at.x + s.x() * BlockGrid.SECTION, north = at.z + s.z() * BlockGrid.SECTION;
                reach(edges, west, north, west + BlockGrid.SECTION, north + BlockGrid.SECTION);
            }
        }
        if (edges[0] > edges[2]) Arrays.fill(edges, 0);
        for (int i = 0; i < 4; i++) edges[i] = Math.clamp(edges[i], -100_000, 100_000);
        int wide = (int) Math.ceil(Math.max(edges[2] - Math.floor(edges[0]), edges[3] - Math.floor(edges[1])));
        size = Math.min(LARGEST, Integer.highestOneBit(Math.max(1, Math.max(16, wide) - 1)) * 2);
        // A level that is larger keeps its middle.
        x = (int) Math.floor(wide > size ? (edges[0] + edges[2] - size) / 2 : edges[0]);
        z = (int) Math.floor(wide > size ? (edges[1] + edges[3] - size) / 2 : edges[1]);
        fixed = new float[size * size];
        Arrays.fill(fixed, NONE);
        for (Box box : boxes) cover(fixed, box);
        for (BlockGrid grid : grids) cover(grid);
        now = fixed.clone();
        for (Carried each : carried) cover(now, each.box);
    }

    private static void reach(float[] edges, float west, float north, float east, float south) {
        edges[0] = Math.min(edges[0], west);
        edges[1] = Math.min(edges[1], north);
        edges[2] = Math.max(edges[2], east);
        edges[3] = Math.max(edges[3], south);
    }

    /** The columns whose middle is under it. */
    private void cover(float[] heights, Box box) {
        int west = Math.clamp((int) Math.ceil(box.minX() - x - 0.501f), 0, size), east = Math.clamp((int) Math.floor(box.maxX() - x + 0.501f), 0, size);
        int north = Math.clamp((int) Math.ceil(box.minZ() - z - 0.501f), 0, size), south = Math.clamp((int) Math.floor(box.maxZ() - z + 0.501f), 0, size);
        for (int row = north; row < south; row++) for (int column = west; column < east; column++) higher(heights, column, row, box.maxY());
    }

    private void higher(float[] heights, int column, int row, float height) {
        if (column < 0 || row < 0 || column >= size || row >= size) return;
        int at = row * size + column;
        if (height > heights[at]) heights[at] = Math.min(height, -NONE - 1);
    }

    private void cover(BlockGrid grid) {
        Vector3f at = grid.entity().worldMatrix().getTranslation(new Vector3f());
        BlockGrid.Frozen frozen = grid.freeze();
        // How high each kind reaches inside its place, or less than 0 when rain goes through it.
        float[] tops = new float[frozen.names().size()];
        for (int i = 0; i < tops.length; i++) {
            tops[i] = -1;
            Block block = frozen.names().get(i) == null ? null : Block.of(frozen.names().get(i));
            if (block == null || block.air()) continue;
            for (float[] box : block.boxes()) tops[i] = Math.max(tops[i], box[4]);
            if (block.wet()) tops[i] = Math.max(tops[i], 0.9f);
        }
        int side = BlockGrid.SECTION;
        frozen.sections().forEach((section, cells) -> {
            float west = at.x + section.x() * side - x, north = at.z + section.z() * side - z, low = at.y + section.y() * side;
            for (int i = 0; i < cells.length; i++) {
                float top = tops[cells[i]];
                if (top > 0) higher(fixed, (int) Math.floor(west + i % side + 0.5f), (int) Math.floor(north + i / side % side + 0.5f), low + i / (side * side) + top);
            }
        });
    }

    /** What moves is somewhere else now: a roof that opens lets the rain in. {@code states} has the {@link MovingPart} of the server. */
    public void follow(Map<Integer, EntityState> states) {
        boolean moved = false;
        for (Carried each : carried) {
            EntityState state = states.get(each.part.id);
            if (state == null) continue;
            float dx = state.x() - each.part.home.x, dy = state.y() - each.part.home.y, dz = state.z() - each.part.home.z;
            if (each.offset.distanceSquared(dx, dy, dz) < 0.04f && Math.abs(state.yaw() - each.turn) < 0.05f) continue;
            each.offset.set(dx, dy, dz);
            each.turn = state.yaw();
            moved = true;
        }
        if (!moved) return;
        System.arraycopy(fixed, 0, now, 0, now.length);
        for (Carried each : carried) cover(now, each.part.place(each.box, each.turns, each.offset, each.turn));
        version++;
    }

    /** Another number means that something moved. */
    public int version() {
        return version;
    }

    /** The highest thing there, or {@link #NONE}. */
    public float at(float px, float pz) {
        int column = (int) Math.floor(px - x), row = (int) Math.floor(pz - z);
        return column < 0 || row < 0 || column >= size || row >= size ? NONE : now[row * size + column];
    }

    /** For the graphics card: the height over {@link #NONE} in 64ths of a metre, the high byte in red and the low one in green. The same array each time. */
    public int[] pixels() {
        if (pixels == null) pixels = new int[now.length];
        for (int i = 0; i < pixels.length; i++) pixels[i] = 0xFF000000 | Math.clamp(Math.round((now[i] - NONE) * 64), 0, 65_535) << 8;
        return pixels;
    }
}
