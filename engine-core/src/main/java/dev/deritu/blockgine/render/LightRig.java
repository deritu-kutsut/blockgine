package dev.deritu.blockgine.render;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.joml.Vector3f;

/** Every light of a frame. The renderer takes the {@link #MAX_POINTS} that matter most. */
public final class LightRig {
    public static final int MAX_POINTS = 16;
    /** How many cast shadows without ray tracing on any card, and how many on one that is not part of the processor. See {@link ShadowSlots}. */
    public static final int MAX_SHADOWS = 4, MORE_SHADOWS = 8;

    public record Point(float x, float y, float z, float radius, float red, float green, float blue) {}

    /** Direction the light travels in. */
    public final Vector3f sunDirection = new Vector3f(-0.4f, -1, -0.45f).normalize();
    /** Light adds up, and from 1.2 on a surface shows the full colours of its picture. */
    public final Vector3f sunColor = new Vector3f(0.45f);
    public final Vector3f skyColor = new Vector3f(0.4f), groundColor = new Vector3f(0.35f);
    public final Vector3f fogColor = new Vector3f(0.0015f, 0.002f, 0.006f);
    public float fogStart = 26, fogEnd = 60;
    public final List<Point> points = new ArrayList<>();
    /** Null in a level without a sky of its own, which looks as it always did. See {@link Heaven#light}. */
    public Heaven heaven;

    /**
     * How much of its shadow each of the first {@link #MAX_SHADOWS} lights of {@link #nearest} shows, from 0 to 1.
     * It goes away before another light takes the place, so no shadow appears at once.
     */
    public float[] shadows(List<Point> nearest, Vector3f to) {
        return shadows(nearest, to, MAX_SHADOWS);
    }

    /** The same for another number of them. */
    public float[] shadows(List<Point> nearest, Vector3f to, int many) {
        float[] out = new float[many];
        float next = nearest.size() > many ? edge(nearest.get(many), to) : Float.POSITIVE_INFINITY;
        for (int i = 0; i < Math.min(out.length, nearest.size()); i++) out[i] = Math.clamp((next - edge(nearest.get(i), to)) / 1.5f, 0, 1);
        return out;
    }

    private static float edge(Point p, Vector3f to) {
        return to.distance(p.x, p.y, p.z) - p.radius;
    }

    /** The closest lights to a point, by the distance to the edge of their reach. */
    public List<Point> nearest(Vector3f to) {
        return points.stream().sorted(Comparator.comparingDouble(p -> edge(p, to))).limit(MAX_POINTS).toList();
    }
}
