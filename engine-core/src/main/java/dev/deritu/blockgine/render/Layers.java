package dev.deritu.blockgine.render;

import dev.deritu.blockgine.asset.BakedMesh;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

/** Gives each model that stays a layer that none of those it touches has, so that their faces on the same plane do not flicker. */
public final class Layers {
    private static final float CELL = 8, TOUCH = 0.002f;

    private record Cell(int x, int y, int z) {}

    private record Taken(Vector3f min, Vector3f max, int first, int count) {}

    private final Map<Cell, List<Taken>> near = new HashMap<>();
    private int turn;

    /** The first layer of the model there. The rest of its nodes have the next ones. */
    public int of(BakedMesh mesh, Matrix4fc transform) {
        if (mesh.vertexCount == 0) return 0;
        Vector3f min = new Vector3f(), max = new Vector3f();
        new Matrix4f(transform).transformAab(mesh.min, mesh.max, min, max);
        if (!min.isFinite() || !max.isFinite()) return 0;
        min.sub(TOUCH, TOUCH, TOUCH);
        max.add(TOUCH, TOUCH, TOUCH);
        int count = Math.min(mesh.layerCount, RenderQueue.FEW);
        List<List<Taken>> cells = new ArrayList<>();
        // A model that is larger than any level is not worth more memory.
        int endX = Math.min(cell(max.x), cell(min.x) + 32), endY = Math.min(cell(max.y), cell(min.y) + 32), endZ = Math.min(cell(max.z), cell(min.z) + 32);
        for (int x = cell(min.x); x <= endX; x++) for (int y = cell(min.y); y <= endY; y++) for (int z = cell(min.z); z <= endZ; z++) {
            cells.add(near.computeIfAbsent(new Cell(x, y, z), k -> new ArrayList<>()));
        }
        BitSet used = new BitSet();
        for (List<Taken> cell : cells) for (Taken t : cell) {
            if (t.min.x < max.x && t.max.x > min.x && t.min.y < max.y && t.max.y > min.y && t.min.z < max.z && t.max.z > min.z) used.set(t.first, t.first + t.count);
        }
        int first = used.nextClearBit(0);
        while (first + count <= RenderQueue.FEW && used.nextSetBit(first) >= 0 && used.nextSetBit(first) < first + count) first = used.nextClearBit(used.nextSetBit(first));
        // With too many together, the ones in the same layer are at least far apart in the list.
        if (first + count > RenderQueue.FEW) first = turn = (turn + count) % (RenderQueue.FEW - count + 1);
        Taken taken = new Taken(min, max, first, count);
        for (List<Taken> cell : cells) cell.add(taken);
        return first;
    }

    private static int cell(float at) {
        return (int) Math.floor(at / CELL);
    }
}
