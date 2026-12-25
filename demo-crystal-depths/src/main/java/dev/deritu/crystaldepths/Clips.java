package dev.deritu.crystaldepths;

import dev.deritu.blockgine.animation.AnimationClip;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Finds the animations of a model by their names. */
final class Clips {
    /** Levels made before the enemies were mobs of Minecraft have the names of the clips that the characters had then. */
    private static final Map<String, String> OLD = Map.ofEntries(Map.entry("idle_a", "idle"), Map.entry("skeletons_idle", "idle"), Map.entry("running_a", "run"),
            Map.entry("walking_a", "run"), Map.entry("skeletons_walking", "run"), Map.entry("dodge_forward", "run"), Map.entry("melee_1h_attack_slice_diagonal", "attack"),
            Map.entry("melee_1h_attack_chop", "attack"), Map.entry("melee_1h_slash", "attack"), Map.entry("melee_2h_attack_spin", "attack"), Map.entry("pickup", "attack"),
            Map.entry("melee_2h_slam", "slam"), Map.entry("ranged_magic_shoot", "shoot"), Map.entry("hit_a", "hit"), Map.entry("death_a", "death"),
            Map.entry("skeletons_death", "death"), Map.entry("skeletons_awaken_floor", "spawn"));

    private Clips() {}

    /** By its name, in any case, or null. */
    static AnimationClip find(List<AnimationClip> clips, String name) {
        if (name == null || name.isBlank()) return null;
        AnimationClip found = exact(clips, name.strip());
        String now = found == null ? OLD.get(name.strip().toLowerCase(Locale.ROOT)) : null;
        return now == null ? found : exact(clips, now);
    }

    private static AnimationClip exact(List<AnimationClip> clips, String name) {
        for (AnimationClip clip : clips) if (clip.name().equalsIgnoreCase(name)) return clip;
        return null;
    }

    /** The first one whose name has one of these words, trying the words in order, or null. */
    static AnimationClip like(List<AnimationClip> clips, String... words) {
        for (String word : words) for (AnimationClip clip : clips) if (clip.name().toLowerCase(Locale.ROOT).contains(word)) return clip;
        return null;
    }
}
