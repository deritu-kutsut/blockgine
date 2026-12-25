package dev.deritu.blockgine.render;

import java.util.ArrayList;
import java.util.List;
import org.joml.FrustumIntersection;
import org.joml.Vector3f;

/**
 * Leaves out what cannot be in a picture and puts the closest first, so that a graphics card does not work out the light of what something else covers.
 * The picture is the same: the depth says what is seen, and two faces in the same place have their layers.
 */
public final class Sight {
    /** Metres around each piece, because the layers move the depth a little. */
    private static final float MARGIN = 0.5f;

    /** Something with a box around it. */
    public static class Piece {
        public final Vector3f min, max;
        float away;

        public Piece(Vector3f min, Vector3f max) {
            this.min = min;
            this.max = max;
        }

        float away(Vector3f eye) {
            float x = Math.max(0, Math.max(min.x - eye.x, eye.x - max.x)), y = Math.max(0, Math.max(min.y - eye.y, eye.y - max.y)), z = Math.max(0, Math.max(min.z - eye.z, eye.z - max.z));
            return x * x + y * y + z * z;
        }
    }

    private Sight() {}

    /** Those that may be seen, in {@code out}, which is emptied before. Without an {@code eye} they stay in their order. */
    public static <T extends Piece> List<T> of(Iterable<? extends List<T>> all, FrustumIntersection view, Vector3f eye, ArrayList<T> out) {
        out.clear();
        for (List<T> some : all) for (int i = 0; i < some.size(); i++) {
            T piece = some.get(i);
            Vector3f a = piece.min, b = piece.max;
            if (!view.testAab(a.x - MARGIN, a.y - MARGIN, a.z - MARGIN, b.x + MARGIN, b.y + MARGIN, b.z + MARGIN)) continue;
            if (eye != null) piece.away = piece.away(eye);
            out.add(piece);
        }
        if (eye != null) out.sort((one, other) -> Float.compare(one.away, other.away));
        return out;
    }

    /** The box around some geometry: its lowest corner and its highest one. */
    public static Vector3f[] around(VertexBatch batch) {
        java.nio.ByteBuffer bytes = batch.vertices();
        float x0 = Float.POSITIVE_INFINITY, y0 = x0, z0 = x0, x1 = Float.NEGATIVE_INFINITY, y1 = x1, z1 = x1;
        for (int at = 0, end = batch.vertexCount() * VertexBatch.VERTEX_SIZE; at < end; at += VertexBatch.VERTEX_SIZE) {
            float x = bytes.getFloat(at), y = bytes.getFloat(at + 4), z = bytes.getFloat(at + 8);
            x0 = Math.min(x0, x);
            y0 = Math.min(y0, y);
            z0 = Math.min(z0, z);
            x1 = Math.max(x1, x);
            y1 = Math.max(y1, y);
            z1 = Math.max(z1, z);
        }
        return new Vector3f[] {new Vector3f(x0, y0, z0), new Vector3f(x1, y1, z1)};
    }
}
