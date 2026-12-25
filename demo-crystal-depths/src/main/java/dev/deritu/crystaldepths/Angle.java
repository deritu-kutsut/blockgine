package dev.deritu.crystaldepths;

import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.render.Camera;
import dev.deritu.blockgine.scene.Scene;
import java.util.Collection;
import java.util.List;
import java.util.function.Predicate;
import org.joml.Vector3f;

/** From where a level is seen, which its goal says. Only the view knows: the rules get a direction to walk and another to aim, whatever the camera is. */
enum Angle {
    /** From above, a little turned. */
    TOP(0.3f, 0.92f, 0.6f, new float[] {14, 21, 30}),
    /** Behind the hero, and it turns with him. */
    BEHIND(0, 0.38f, 1, new float[] {5, 7.5f, 11}),
    /** From the south, for levels that go from west to east and up. */
    SIDE(0, 0.16f, 0.6f, new float[] {14, 20, 28});

    /** What the goal of a level says, with the first one as usual. */
    static final List<String> NAMES = List.of("Top", "Behind", "Side");
    /** Metres where the arm of a hero is, and how far a place that the pointer shows may be. */
    private static final float ARM = 0.9f, FARTHEST = 30;
    /** The part of the screen in the middle where the pointer turns nothing. */
    private static final float STILL = 0.2f;
    /** Pixels of the interface from the pointer to an enemy that is still under it. */
    private static final float NEAR = 14;

    final float yaw, pitch, fov;
    /** Metres to the hero, from close to far. */
    final float[] zoom;

    Angle(float yaw, float pitch, float fov, float[] zoom) {
        this.yaw = yaw;
        this.pitch = pitch;
        this.fov = fov;
        this.zoom = zoom;
    }

    static Angle of(Scene level) {
        List<Goal> goals = level.all(Goal.class);
        String name = goals.isEmpty() ? "" : Foe.text(goals.getFirst().view).strip();
        for (Angle each : values()) if (NAMES.get(each.ordinal()).equalsIgnoreCase(name)) return each;
        return TOP;
    }

    /** The place that the pointer shows: on the floor of the hero, or beside, over and under him from the side. Null when it shows none. */
    Vector3f place(Camera camera, float mouseX, float mouseY, float width, float height, EntityState me, float up) {
        if (this == TOP) return camera.pointOnPlane(mouseX, mouseY, width, height, me.y() + up);
        Vector3f[] ray = camera.ray(mouseX, mouseY, width, height);
        Vector3f from = ray[0], way = ray[1];
        if (this == SIDE) return Math.abs(way.z) < 1e-4f ? null : new Vector3f(from).fma((me.z() - from.z) / way.z, way);
        Vector3f floor = camera.pointOnPlane(mouseX, mouseY, width, height, me.y() + up);
        if (floor != null && Math.hypot(floor.x - me.x(), floor.z - me.z()) < FARTHEST) return floor;
        // Over the horizon, where there is no floor: straight ahead.
        float flat = (float) Math.hypot(way.x, way.z);
        return flat < 1e-4f ? null : new Vector3f(me.x() + way.x / flat * FARTHEST, me.y() + up, me.z() + way.z / flat * FARTHEST);
    }

    /** Where the hero looks, in radians. From the side he looks right or left, or at the enemy under the pointer, which may be a little nearer or farther than him. */
    float aim(Camera camera, float mouseX, float mouseY, float width, float height, float pixel, EntityState me, Collection<EntityState> all, Predicate<EntityState> enemy) {
        Vector3f at = place(camera, mouseX, mouseY, width, height, me, ARM);
        if (at == null) return me.yaw();
        if (this == SIDE) {
            float best = NEAR * pixel;
            EntityState chosen = null;
            for (EntityState e : all) {
                if (!enemy.test(e)) continue;
                Vector3f on = camera.project(new Vector3f(e.x(), e.y() + ARM, e.z()), width, height);
                float away = on == null ? best : (float) Math.hypot(on.x - mouseX, on.y - mouseY);
                if (away >= best) continue;
                best = away;
                chosen = e;
            }
            if (chosen != null) at.set(chosen.x(), chosen.y(), chosen.z());
            else if (Math.abs(at.x - me.x()) < 0.1f) return me.yaw();
        }
        return (float) Math.atan2(at.x - me.x(), at.z - me.z());
    }

    /** Where a gamepad puts the pointer: {@code far} metres away towards where the stick looks on the screen. */
    Vector3f ahead(Camera camera, EntityState me, float x, float y, float far, float up) {
        float sin = (float) Math.sin(camera.yaw), cos = (float) Math.cos(camera.yaw);
        return switch (this) {
            case TOP -> new Vector3f(me.x() + (x * cos + y * sin) * far, me.y() + up, me.z() + (y * cos - x * sin) * far);
            // The stick turns the camera instead, and he looks where it does.
            case BEHIND -> new Vector3f(me.x() - sin * 6, me.y() + up, me.z() - cos * 6);
            case SIDE -> new Vector3f(me.x() + x * far, me.y() + up - y * far, me.z());
        };
    }

    /** How fast the pointer turns a camera that is behind the hero, from -1, to the left, to 1. */
    static float turning(float mouseX, float width) {
        float side = Math.clamp(mouseX / Math.max(1, width) * 2 - 1, -1, 1), over = (Math.abs(side) - STILL) / (1 - STILL);
        return over <= 0 ? 0 : Math.signum(side) * over;
    }
}
