package dev.deritu.crystaldepths;

import dev.deritu.blockgine.logic.LevelVolumes;
import dev.deritu.blockgine.logic.MovingPart;
import dev.deritu.blockgine.physics.PhysicsWorld;
import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.joml.Vector3f;

/**
 * Whether an enemy with a {@link Gait} gets from its place to where the players come into its room, with the same {@link Ways} as in the match. Always in its
 * favour: once without all that moves, as if each gate was open, and once with each platform where it begins.
 */
final class FoeWays {
    /** Points of each look, as in a match, and looks for a whole level: a check should not take longer than that. */
    private static final int POINTS = 6000, MOST = 24;

    private final Scene scene;
    private final List<PhysicsWorld> worlds = new ArrayList<>(2);
    private final Map<Gait, List<Ways>> ways = new HashMap<>();
    private final Map<List<Object>, List<Ways.Trail>> trails = new HashMap<>();

    FoeWays(Scene scene) {
        this.scene = scene;
    }

    /** Null when nobody knows: there are too many kinds of them, or the place is larger than they look. */
    Boolean comes(Gait gait, Vector3f from, Vector3f to) {
        if (worlds.isEmpty()) worlds();
        List<Object> key = List.of(gait, to);
        List<Ways.Trail> both = trails.get(key);
        if (both == null) {
            if (trails.size() == MOST) return null;
            both = new ArrayList<>();
            for (Ways each : ways.computeIfAbsent(gait, one -> worlds.stream().map(world -> new Ways(world, one)).toList())) {
                Ways.Trail trail = each.trail(POINTS);
                each.work(Integer.MAX_VALUE);
                trail.follow(to);
                both.add(trail);
            }
            trails.put(key, both);
        }
        boolean whole = true;
        for (Ways.Trail trail : both) {
            if (trail.from(from) != null) return true;
            whole &= trail.whole();
        }
        return whole ? false : null;
    }

    private void worlds() {
        PhysicsWorld open = Level.physics(scene);
        new LevelVolumes(scene, open, List.of());
        worlds.add(open);
        PhysicsWorld still = Level.physics(scene);
        List<MovingPart> parts = MovingPart.of(scene, still);
        if (parts.isEmpty()) return;
        new LevelVolumes(scene, still, parts);
        worlds.add(still);
    }
}
