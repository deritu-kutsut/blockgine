package dev.deritu.crystaldepths;

import dev.deritu.blockgine.net.EntityState;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.joml.Vector3f;

/** What is heard while nothing happens: a cave far away now and then, the torches that are near and the crystals. */
final class Ambience {
    private static final Set<String> FIRE = Set.of("torch", "wall_torch", "campfire", "fire"), SOULS = Set.of("soul_torch", "soul_wall_torch", "soul_campfire", "soul_fire");
    /** Metres from which each one is heard. */
    private static final float FIRES = 10, CRYSTALS = 12;
    /** Seconds until it looks again when there is nothing near. */
    private static final float LOOK = 0.5f;

    private final Foley foley;
    private final List<Vector3f> fires, souls, crystals;
    private final Random random = new Random();
    private float cave = between(60, 150), fire = between(1, 3), chime = between(2, 5);

    Ambience(Foley foley, Ground ground) {
        this.foley = foley;
        fires = ground.places(FIRE::contains);
        souls = ground.places(SOULS::contains);
        crystals = ground.places(id -> id.contains("amethyst"));
    }

    private float between(float least, float most) {
        return least + random.nextFloat() * (most - least);
    }

    void update(Map<Integer, EntityState> states, Vector3f ear, float seconds) {
        if ((cave -= seconds) <= 0) {
            cave = between(60, 150);
            foley.play("cave", 1, between(0.8f, 1), between(-1, 1));
        }
        if ((fire -= seconds) <= 0) {
            Vector3f torch = near(fires, ear, FIRES), soul = near(souls, ear, FIRES);
            fire = torch == null && soul == null ? LOOK : between(1.5f, 4);
            if (torch != null) foley.at("crackle", loud(torch, ear, FIRES), 1, torch.x, torch.z);
            if (soul != null) foley.at(random.nextInt(6) == 0 ? "souls" : "soul fire", loud(soul, ear, FIRES), 1, soul.x, soul.z);
        }
        if ((chime -= seconds) <= 0) {
            Vector3f crystal = near(crystals, ear, CRYSTALS);
            for (EntityState state : states.values()) {
                if (!state.type().equals("crystal") && !state.type().equals("altar")) continue;
                Vector3f at = new Vector3f(state.x(), state.y(), state.z());
                if (at.distance(ear) < CRYSTALS && (crystal == null || at.distance(ear) < crystal.distance(ear))) crystal = at;
            }
            chime = crystal == null ? LOOK : between(2, 5);
            if (crystal != null) foley.at("chime", loud(crystal, ear, CRYSTALS), between(0.5f, 1.7f), crystal.x, crystal.z);
        }
    }

    private static Vector3f near(List<Vector3f> places, Vector3f ear, float far) {
        Vector3f nearest = null;
        for (Vector3f place : places) if (place.distance(ear) < (nearest == null ? far : nearest.distance(ear))) nearest = place;
        return nearest;
    }

    /** Down to nothing where it stops being near. */
    private static float loud(Vector3f at, Vector3f ear, float far) {
        return 1 - at.distance(ear) / far;
    }
}
