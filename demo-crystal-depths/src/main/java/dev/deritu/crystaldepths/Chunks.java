package dev.deritu.crystaldepths;

import dev.deritu.blockgine.asset.BakedMesh;
import dev.deritu.blockgine.render.RenderQueue;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** The geometry that stays in squares of the floor, so that a level of any shape only draws those around the camera. */
final class Chunks {
    private static final float SIDE = 24;

    private final RenderQueue shared;
    private final List<RenderQueue> queues = new ArrayList<>();
    /** The box around what each one has, which may reach out of its square. */
    private final List<Vector3f[]> boxes = new ArrayList<>();
    private final Map<Long, Integer> places = new HashMap<>();

    Chunks(RenderQueue shared) {
        this.shared = shared;
    }

    /** The queue where a piece goes. */
    RenderQueue at(BakedMesh mesh, Matrix4f matrix) {
        long key = (long) Math.floor(matrix.m30() / SIDE) << 32 | (long) Math.floor(matrix.m32() / SIDE) & 0xffffffffL;
        int place = places.computeIfAbsent(key, k -> {
            queues.add(new RenderQueue(shared));
            boxes.add(new Vector3f[] {new Vector3f(Float.POSITIVE_INFINITY), new Vector3f(Float.NEGATIVE_INFINITY)});
            return queues.size() - 1;
        });
        if (mesh.vertexCount > 0) {
            Vector3f low = new Vector3f(), high = new Vector3f();
            matrix.transformAab(mesh.min, mesh.max, low, high);
            boxes.get(place)[0].min(low);
            boxes.get(place)[1].max(high);
        }
        return queues.get(place);
    }

    List<RenderQueue> queues() {
        return queues;
    }

    /** Whether something of it is this near on the floor. */
    boolean near(int place, Vector3f to, float reach) {
        Vector3f low = boxes.get(place)[0], high = boxes.get(place)[1];
        return to.x > low.x - reach && to.x < high.x + reach && to.z > low.z - reach && to.z < high.z + reach;
    }
}
