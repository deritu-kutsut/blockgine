package dev.deritu.blockgine.render;

import dev.deritu.blockgine.asset.BakedMesh;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

/**
 * Which of the {@link BakedMesh#levels} of a model is seen: the coarsest one whose error is smaller than a pixel. It only goes to a coarser one when
 * the error is clearly smaller, so that a model at that distance does not change again and again.
 */
public final class Detail {
    /** The most that a level may be wrong, in pixels of the screen, and what a coarser one than now has to be below. */
    static final float PIXELS = 1, CLEARLY = 0.7f;

    /** Who looks at the models. */
    public static final class Eye {
        private float x, y, z, near;
        /** Pixels of something of one metre at one metre. */
        private float pixels;

        public void set(Camera camera) {
            Vector3f at = camera.position();
            x = at.x;
            y = at.y;
            z = at.z;
            near = camera.near;
            pixels = camera.pixels / (2 * (float) Math.tan(camera.fov / 2));
        }

        /** The pixels of a metre at the closest point of a ball. */
        float metre(float x, float y, float z, float radius) {
            float a = x - this.x, b = y - this.y, c = z - this.z;
            return pixels / Math.max(near, (float) Math.sqrt(a * a + b * b + c * c) - radius);
        }
    }

    private final float x, y, z, radius;
    /** In metres of the world, from the finest to the coarsest. */
    private final float[] errors;
    private int level;

    /** For a model that stays in its place. All its parts share it, so that they change at the same time and nothing opens between them. */
    Detail(BakedMesh mesh, Matrix4fc transform) {
        Vector3f middle = middle(mesh, transform);
        x = middle.x;
        y = middle.y;
        z = middle.z;
        float scale = scale(transform);
        radius = radius(mesh) * scale;
        errors = new float[mesh.levels().size()];
        for (int i = 0; i < errors.length; i++) errors[i] = mesh.levels().get(i).error() * scale;
    }

    /** The level for that eye, where 0 is the whole model. */
    public int seen(Eye eye) {
        float metre = eye.metre(x, y, z, radius);
        int now = 0;
        while (now < errors.length && fine(errors[now] * metre, now + 1, level)) now++;
        return level = now;
    }

    /** The level of a model that moves, which had another one before. */
    static int of(BakedMesh mesh, Matrix4fc transform, Eye eye, int before) {
        if (mesh.levels().isEmpty() || eye == null) return 0;
        Vector3f middle = middle(mesh, transform);
        float scale = scale(transform), metre = eye.metre(middle.x, middle.y, middle.z, radius(mesh) * scale) * scale;
        int now = 0;
        while (now < mesh.levels().size() && fine(mesh.levels().get(now).error() * metre, now + 1, before)) now++;
        return now;
    }

    private static boolean fine(float pixels, int level, int before) {
        return pixels <= (level > before ? PIXELS * CLEARLY : PIXELS);
    }

    private static Vector3f middle(BakedMesh mesh, Matrix4fc transform) {
        return transform.transformPosition(mesh.min.add(mesh.max, new Vector3f()).mul(0.5f));
    }

    private static float radius(BakedMesh mesh) {
        return mesh.min.distance(mesh.max) / 2;
    }

    private static float scale(Matrix4fc m) {
        float a = m.m00() * m.m00() + m.m01() * m.m01() + m.m02() * m.m02(), b = m.m10() * m.m10() + m.m11() * m.m11() + m.m12() * m.m12(), c = m.m20() * m.m20() + m.m21() * m.m21() + m.m22() * m.m22();
        return (float) Math.sqrt(Math.max(a, Math.max(b, c)));
    }
}
