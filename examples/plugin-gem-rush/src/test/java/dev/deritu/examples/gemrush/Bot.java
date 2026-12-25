package dev.deritu.examples.gemrush;

import dev.deritu.blockgine.input.InputMap;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.InputCommand;
import dev.deritu.blockgine.physics.Box;
import java.util.Collection;
import java.util.Map;

/** Plays with what a client knows: gathers some gems, waits for the sweeper to pass and goes to the base. */
final class Bot {
    private static final int ENOUGH = 4;

    private Bot() {}

    static InputCommand command(int sequence, Collection<EntityState> entities, Map<String, Float> stats, int me) {
        float[] way = way(entities, stats, me);
        return new InputCommand(sequence, way[0], way[1], 0, 0).sanitized();
    }

    /** The same with the keys that a person has. */
    static void press(InputMap input, Collection<EntityState> entities, Map<String, Float> stats, int me) {
        float[] way = way(entities, stats, me);
        key(input, "key.d", way[0] > 0.38f);
        key(input, "key.a", way[0] < -0.38f);
        key(input, "key.s", way[1] > 0.38f);
        key(input, "key.w", way[1] < -0.38f);
    }

    private static void key(InputMap input, String key, boolean down) {
        if (down) input.press(key);
        else input.release(key);
    }

    private static float[] way(Collection<EntityState> entities, Map<String, Float> stats, int me) {
        EntityState own = entities.stream().filter(e -> e.id() == me).findFirst().orElse(null);
        if (own == null) return new float[2];
        boolean home = own.health() >= ENOUGH || own.health() > 0 && stats.getOrDefault("time", 0f) < 8;
        EntityState gem = null;
        float turning = 0, arm = 0;
        for (EntityState e : entities) {
            if (e.type().equals("sweeper")) {
                turning = e.verticalSpeed();
                arm = e.yaw();
            }
            if (e.type().equals("gem") && (gem == null || away(own, e) < away(own, gem))) gem = e;
        }
        if (!home && gem == null) return new float[2];
        float[] way = towards(own, home ? 0 : gem.x(), home ? 0 : gem.z());
        float next = (float) Math.hypot(own.x() + way[0] * 0.5f, own.z() + way[1] * 0.5f), middle = (float) Math.hypot(own.x(), own.z());
        boolean outside = middle >= Arena.ARM_TO + 0.6f;
        if (outside && next < Arena.ARM_TO + 0.6f && turning != 0) {
            // The angle of a place grows as the one of the sweeper does.
            double here = Math.atan2(-own.z(), own.x()), until = (here - arm) * Math.signum(turning) % Math.PI;
            if (until < 0) until += Math.PI;
            if (until / Math.abs(turning) < 1.4 || until > Math.PI - 0.35) return new float[2];
        }
        Box ahead = Box.centered(own.x() + way[0] * 0.3f, 0, own.z() + way[1] * 0.3f, 0.82f, 1, 0.82f);
        return Arena.OBSTACLES.stream().anyMatch(ahead::overlaps) ? towards(own, 0, 0) : way;
    }

    private static float away(EntityState a, EntityState b) {
        return (float) Math.hypot(a.x() - b.x(), a.z() - b.z());
    }

    private static float[] towards(EntityState from, float x, float z) {
        float dx = x - from.x(), dz = z - from.z(), length = Math.max(0.01f, (float) Math.hypot(dx, dz));
        return new float[] {dx / length, dz / length};
    }
}
