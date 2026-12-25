package dev.deritu.blockgine.asset;

import org.joml.Vector3f;

final class Geometry {
    private Geometry() {}

    /** Smooth normals, weighted by triangle area. */
    static float[] normals(float[] positions, int[] indices) {
        float[] normals = new float[positions.length];
        Vector3f a = new Vector3f(), b = new Vector3f(), c = new Vector3f();
        for (int i = 0; i + 2 < indices.length; i += 3) {
            a.set(positions[indices[i] * 3], positions[indices[i] * 3 + 1], positions[indices[i] * 3 + 2]);
            b.set(positions[indices[i + 1] * 3], positions[indices[i + 1] * 3 + 1], positions[indices[i + 1] * 3 + 2]).sub(a);
            c.set(positions[indices[i + 2] * 3], positions[indices[i + 2] * 3 + 1], positions[indices[i + 2] * 3 + 2]).sub(a);
            b.cross(c);
            for (int k = 0; k < 3; k++) {
                normals[indices[i + k] * 3] += b.x;
                normals[indices[i + k] * 3 + 1] += b.y;
                normals[indices[i + k] * 3 + 2] += b.z;
            }
        }
        for (int i = 0; i < normals.length; i += 3) {
            a.set(normals[i], normals[i + 1], normals[i + 2]);
            if (a.lengthSquared() < 1e-20f) a.set(0, 1, 0);
            else a.normalize();
            normals[i] = a.x;
            normals[i + 1] = a.y;
            normals[i + 2] = a.z;
        }
        return normals;
    }
}
