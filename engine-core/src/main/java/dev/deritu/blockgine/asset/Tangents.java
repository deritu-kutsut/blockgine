package dev.deritu.blockgine.asset;

import java.util.Arrays;

/** Works out how the image of a normal map lies on each vertex, for files that do not say it. */
final class Tangents {
    private Tangents() {}

    /**
     * The same triangles with tangents: at each vertex the average of its triangles, each one by its angle there. Where the image is mirrored along
     * an edge, both sides cannot share a vertex, so it becomes two. {@code down} is for normal maps whose green goes down the image.
     */
    static ModelData.Primitive with(ModelData.Primitive p, boolean down) {
        float[] at = p.positions(), uv = p.uvs();
        int[] indices = p.indices().clone();
        int count = p.vertexCount(), size = count;
        // The first half is for the vertices seen as they are, and the second for the mirrored ones.
        float[] sums = new float[count * 6];
        byte[] sides = new byte[count];
        byte[] mirrored = new byte[indices.length / 3];
        for (int i = 0; i + 2 < indices.length; i += 3) {
            int a = indices[i], b = indices[i + 1], c = indices[i + 2];
            float u1 = uv[b * 2] - uv[a * 2], v1 = uv[b * 2 + 1] - uv[a * 2 + 1], u2 = uv[c * 2] - uv[a * 2], v2 = uv[c * 2 + 1] - uv[a * 2 + 1];
            float area = u1 * v2 - u2 * v1;
            // Without an image there, it looks in no way.
            if (!(Math.abs(area) > 1e-20f)) continue;
            float x1 = at[b * 3] - at[a * 3], y1 = at[b * 3 + 1] - at[a * 3 + 1], z1 = at[b * 3 + 2] - at[a * 3 + 2];
            float x2 = at[c * 3] - at[a * 3], y2 = at[c * 3 + 1] - at[a * 3 + 1], z2 = at[c * 3 + 2] - at[a * 3 + 2];
            float turn = Math.signum(area), x = (x1 * v2 - x2 * v1) * turn, y = (y1 * v2 - y2 * v1) * turn, z = (z1 * v2 - z2 * v1) * turn;
            float length = (float) Math.sqrt(x * x + y * y + z * z);
            if (!(length > 0)) continue;
            // V goes down the image, so one that is seen as it is turns the other way round than its triangle. The normals say which side is the front.
            float[] n = p.normals();
            boolean front = (y1 * z2 - z1 * y2) * n[a * 3] + (z1 * x2 - x1 * z2) * n[a * 3 + 1] + (x1 * y2 - y1 * x2) * n[a * 3 + 2] >= 0;
            byte side = (byte) (area < 0 == front ? 1 : 2);
            mirrored[i / 3] = side;
            for (int k = 0; k < 3; k++) {
                int v = indices[i + k], slot = (v + (side == 2 ? count : 0)) * 3;
                float angle = angle(at, v, indices[i + (k + 1) % 3], indices[i + (k + 2) % 3]) / length;
                sums[slot] += x * angle;
                sums[slot + 1] += y * angle;
                sums[slot + 2] += z * angle;
                sides[v] |= side;
            }
        }
        for (byte side : sides) if (side == 3) size++;
        // Where each vertex comes from.
        int[] from = new int[size];
        float[] tangents = new float[size * 4];
        int[] second = new int[count];
        for (int v = 0, next = count; v < count; v++) {
            from[v] = v;
            write(sums, sides[v] == 2 ? v + count : v, sides[v] == 2 ? -1 : 1, down, tangents, v);
            if (sides[v] != 3) continue;
            second[v] = next;
            from[next] = v;
            write(sums, v + count, -1, down, tangents, next++);
        }
        if (size == count) return new ModelData.Primitive(p.node(), p.skin(), p.material(), at, p.normals(), uv, indices, p.joints(), p.weights(), p.shapes(), tangents);
        for (int i = 0; i < indices.length; i++) if (mirrored[i / 3] == 2 && sides[indices[i]] == 3) indices[i] = second[indices[i]];
        ModelData.Shape[] shapes = p.shapes() == null ? null : p.shapes().clone();
        for (int i = 0; shapes != null && i < shapes.length; i++) shapes[i] = new ModelData.Shape(taken(shapes[i].positions(), from, 3), taken(shapes[i].normals(), from, 3));
        int[] joints = p.joints() == null ? null : new int[size * 4];
        for (int v = 0; joints != null && v < size; v++) System.arraycopy(p.joints(), from[v] * 4, joints, v * 4, 4);
        return new ModelData.Primitive(p.node(), p.skin(), p.material(), taken(at, from, 3), taken(p.normals(), from, 3), taken(uv, from, 2), indices, joints, taken(p.weights(), from, 4), shapes, tangents);
    }

    private static void write(float[] sums, int slot, int side, boolean down, float[] out, int v) {
        float x = sums[slot * 3], y = sums[slot * 3 + 1], z = sums[slot * 3 + 2], length = (float) Math.sqrt(x * x + y * y + z * z);
        if (length > 1e-6f) {
            out[v * 4] = x / length;
            out[v * 4 + 1] = y / length;
            out[v * 4 + 2] = z / length;
        }
        out[v * 4 + 3] = down ? -side : side;
    }

    private static float[] taken(float[] values, int[] from, int width) {
        if (values == null) return null;
        float[] out = Arrays.copyOf(values, from.length * width);
        for (int v = values.length / width; v < from.length; v++) System.arraycopy(values, from[v] * width, out, v * width, width);
        return out;
    }

    private static float angle(float[] at, int v, int b, int c) {
        float x1 = at[b * 3] - at[v * 3], y1 = at[b * 3 + 1] - at[v * 3 + 1], z1 = at[b * 3 + 2] - at[v * 3 + 2];
        float x2 = at[c * 3] - at[v * 3], y2 = at[c * 3 + 1] - at[v * 3 + 1], z2 = at[c * 3 + 2] - at[v * 3 + 2];
        double lengths = Math.sqrt((double) (x1 * x1 + y1 * y1 + z1 * z1) * (x2 * x2 + y2 * y2 + z2 * z2));
        return lengths > 0 ? (float) Math.acos(Math.clamp((x1 * x2 + y1 * y2 + z1 * z2) / lengths, -1, 1)) : 0;
    }
}
