package dev.deritu.blockgine.render;

import org.joml.Vector3f;

/**
 * What a platform leaves out of {@link RenderView#still} so that nothing hides the hero: a round hole between the camera and {@code hero}, the
 * middle of its body, and all that is higher than {@code ceiling}. Without a radius there is no hole. The shadows stay whole.
 */
public record Cutaway(Vector3f hero, float radius, float ceiling) {
    /** Further than anything is seen. */
    public static final float FAR = 200;
    /** Metres before the hero where the hole ends, from the side, and from its middle down to what is left of a wall. */
    private static final float GAP = 0.2f, STUMP = 0.7f;

    /** The metres along a line from the camera where nothing is seen. {@code way} has a length of 1. The same as {@code opening} in {@code scene.glsl}. */
    public float opening(Vector3f eye, Vector3f way) {
        float from = 0;
        if (eye.y > ceiling) from = way.y < 0 ? (eye.y - ceiling) / -way.y : FAR;
        Vector3f axis = new Vector3f(hero).sub(eye);
        float along = way.dot(axis);
        if (radius > 0 && along > 0 && new Vector3f(way).mul(axis.lengthSquared() / along).distance(axis) < radius) {
            float flat = (float) Math.hypot(axis.x, axis.z), nearer = Math.max((way.x * axis.x + way.z * axis.z) / Math.max(flat, 0.001f), 0.001f);
            float low = way.y < 0 ? (axis.y - STUMP) / way.y : FAR;
            from = Math.max(from, Math.min((flat - GAP) / nearer, low));
        }
        return from;
    }

    /** Whether a point is left out. */
    public boolean hides(Vector3f eye, Vector3f point) {
        Vector3f way = new Vector3f(point).sub(eye);
        float away = way.length();
        return away > 0 && away < opening(eye, way.div(away));
    }
}
