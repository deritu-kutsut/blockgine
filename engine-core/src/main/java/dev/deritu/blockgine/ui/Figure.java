package dev.deritu.blockgine.ui;

import dev.deritu.blockgine.render.RenderQueue;
import dev.deritu.blockgine.render.VertexBatch;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.joml.Vector3f;

/** Turns small models into flat triangles for {@link UiPainter#model}, with the lights of the inventory of Minecraft. */
public final class Figure {
    private static final Vector3f[] LIGHTS = {new Vector3f(0.2f, 1, 1).normalize(), new Vector3f(-0.2f, 1, 0).normalize()};

    private record Deep(UiPainter.Triangle triangle, float depth) {}

    private Figure() {}

    /** What the queue has must be placed on the screen already, with Y down and Z towards who looks. The parts without a picture are not seen. */
    public static List<UiPainter.Triangle> flat(RenderQueue queue) {
        List<Deep> out = new ArrayList<>();
        queue.batches().forEach((key, batch) -> {
            var picture = queue.texture(key);
            if (picture == null) return;
            ByteBuffer v = batch.vertices(), indices = batch.indices();
            while (indices.hasRemaining()) {
                float[] corners = new float[12];
                float depth = 0;
                int first = 0;
                for (int k = 0; k < 3; k++) {
                    int at = indices.getInt() * VertexBatch.VERTEX_SIZE;
                    if (k == 0) first = at;
                    corners[k * 4] = v.getFloat(at);
                    corners[k * 4 + 1] = v.getFloat(at + 4);
                    corners[k * 4 + 2] = v.getFloat(at + 12);
                    corners[k * 4 + 3] = v.getFloat(at + 16);
                    depth += v.getFloat(at + 8);
                }
                Vector3f normal = new Vector3f(v.get(first + 24), -v.get(first + 25), v.get(first + 26)).normalize();
                if (normal.z <= 1e-3f) continue;
                float light = Math.min(1, 0.4f + 0.6f * (Math.max(0, normal.dot(LIGHTS[0])) + Math.max(0, normal.dot(LIGHTS[1]))));
                int tint = 0xFF;
                for (int k = 0; k < 3; k++) tint = tint << 8 | Math.round((v.get(first + 20 + k) & 255) * light);
                out.add(new Deep(new UiPainter.Triangle(picture, turned(corners), tint), depth));
            }
        });
        out.sort(Comparator.comparingDouble(Deep::depth));
        return out.stream().map(Deep::triangle).toList();
    }

    /** The corners in the order of the pictures of Minecraft, which are not seen from behind. */
    private static float[] turned(float[] c) {
        if ((c[4] - c[0]) * (c[9] - c[1]) - (c[5] - c[1]) * (c[8] - c[0]) <= 0) return c;
        return new float[] {c[0], c[1], c[2], c[3], c[8], c[9], c[10], c[11], c[4], c[5], c[6], c[7]};
    }
}
