package dev.deritu.blockgine.logic;

import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Entity;
import java.util.List;
import java.util.Map;

/** A component that talks to others through signals, which are just names. */
public interface SignalUser {
    /** The signals it sends. */
    default List<String> sends() {
        return List.of();
    }

    /** The signals it waits for. */
    default List<String> hears() {
        return List.of();
    }

    /** Changes the names of its signals. {@code names} goes from the old one, in small letters, to the new one. */
    void rename(Map<String, String> names);

    /** What {@link #sends} gives, or nothing when the code of a plugin fails. */
    static List<String> sent(SignalUser user) {
        return Component.safely(user, () -> List.copyOf(user.sends()), List.of());
    }

    /** What {@link #hears} gives, or nothing when the code of a plugin fails. */
    static List<String> heard(SignalUser user) {
        return Component.safely(user, () -> List.copyOf(user.hears()), List.of());
    }

    static void rename(SignalUser user, Map<String, String> names) {
        Component.safely(user, () -> {
            user.rename(names);
            return null;
        }, null);
    }

    /** Every signal that the components of an entity send. */
    static List<String> sentBy(Entity entity) {
        List<String> names = new java.util.ArrayList<>();
        for (Component component : entity.components()) if (component instanceof SignalUser user) names.addAll(sent(user));
        return names;
    }

    /** Every signal that the components of an entity wait for. */
    static List<String> heardBy(Entity entity) {
        List<String> names = new java.util.ArrayList<>();
        for (Component component : entity.components()) if (component instanceof SignalUser user) names.addAll(heard(user));
        return names;
    }

    static String renamed(String text, Map<String, String> names) {
        if (names(text).stream().noneMatch(names::containsKey)) return text;
        return String.join(", ", names(text).stream().map(name -> names.getOrDefault(name, name)).toList());
    }

    /** The names in a text with commas. Capitals and spaces around do not matter. */
    static List<String> names(String... texts) {
        List<String> names = new java.util.ArrayList<>();
        for (String text : texts) {
            if (text == null) continue;
            for (String name : text.split(",")) if (!name.isBlank()) names.add(name.strip().toLowerCase(java.util.Locale.ROOT));
        }
        return names;
    }

    /** The closest of these names, or null when none is close enough. */
    static String like(String name, java.util.Collection<String> all) {
        String best = null;
        int nearest = name.length() > 4 ? 3 : 2;
        for (String other : all) {
            // Two that only differ in their numbers are two on purpose.
            if (other.equals(name) || Math.abs(other.length() - name.length()) >= nearest || other.length() < 3) continue;
            int far = far(name, other, nearest);
            if (far >= nearest || other.replaceAll("\\d+", "0").equals(name.replaceAll("\\d+", "0"))) continue;
            nearest = far;
            best = other;
        }
        return best;
    }

    /** How many letters have to change, come or go, or any number over {@code most} when they are that many. */
    private static int far(String a, String b, int most) {
        int[] row = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) row[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            int corner = row[0];
            row[0] = i;
            int least = i;
            for (int j = 1; j <= b.length(); j++) {
                int above = row[j];
                row[j] = Math.min(Math.min(row[j], row[j - 1]) + 1, corner + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
                corner = above;
                least = Math.min(least, row[j]);
            }
            if (least >= most) return least;
        }
        return row[b.length()];
    }
}
