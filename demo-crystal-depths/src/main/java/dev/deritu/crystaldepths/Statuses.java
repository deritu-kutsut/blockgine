package dev.deritu.crystaldepths;

import java.util.Map;

/** What lasts for a while on one hero or one enemy: how strong it is and the seconds left. */
final class Statuses {
    static final int MOST = 5;
    static final float LONGEST = 600;
    /** What each level adds or takes. */
    static final float FASTER = 0.2f, SLOWER = 0.15f, COLDER = 0.25f, STRONGER = 0.25f, HARDER = 0.2f;

    /** Hears each beat of what works little by little. */
    interface Beat {
        void on(Status status, int level);
    }

    private final int[] level = new int[Status.values().length];
    private final float[] left = new float[level.length], beat = new float[level.length];

    /** As in Minecraft, what is stronger takes the place of what there was, and what is weaker does nothing. */
    void add(Status status, int strength, float seconds) {
        int i = status.ordinal(), now = Math.clamp(strength, 1, MOST);
        if (!(seconds > 0) || level[i] > now) return;
        left[i] = Math.min(LONGEST, level[i] == now ? Math.max(left[i], seconds) : seconds);
        level[i] = now;
    }

    /** 0 when it is not there. */
    int level(Status status) {
        return level[status.ordinal()];
    }

    boolean has(Status status) {
        return level(status) > 0;
    }

    float left(Status status) {
        return left[status.ordinal()];
    }

    void remove(Status status) {
        int i = status.ordinal();
        level[i] = 0;
        left[i] = beat[i] = 0;
    }

    void clear() {
        for (Status status : Status.values()) remove(status);
    }

    /** {@code every} are the seconds between two beats. The first one comes after them. */
    void tick(float seconds, float every, Beat each) {
        for (Status status : Status.values()) {
            int i = status.ordinal();
            if (level[i] == 0) continue;
            if ((beat[i] += seconds) >= every - 1e-4f) {
                beat[i] = 0;
                each.on(status, level[i]);
            }
            // Whoever fell in that beat has none left.
            if (level[i] > 0 && (left[i] -= seconds) <= 0) remove(status);
        }
    }

    /** How fast somebody walks, next to the usual. */
    float speed() {
        return Math.max(0.3f, (1 + FASTER * level(Status.SPEED)) * (1 - SLOWER * level(Status.SLOWNESS)) * (1 - COLDER * Math.min(2, level(Status.FREEZING))));
    }

    /** How strong their blows are. */
    float strength() {
        return (1 + STRONGER * level(Status.STRENGTH)) * Math.max(0.25f, 1 - STRONGER * level(Status.WEAKNESS));
    }

    /** What is left of a wound. */
    float hurt() {
        return Math.max(0.2f, 1 - HARDER * level(Status.RESISTANCE));
    }

    void stats(Map<String, Float> out) {
        for (Status status : Status.values()) if (has(status)) out.put(status.stat, (float) (level(status) * Status.LEVEL + Math.ceil(left(status))));
    }

    /** The name, the level and the seconds of each, or null when there is nothing. */
    String text() {
        StringBuilder text = new StringBuilder();
        for (Status status : Status.values()) if (has(status)) text.append(text.isEmpty() ? "" : ";").append(status.id).append(' ').append(level(status)).append(' ').append(left(status));
        return text.isEmpty() ? null : text.toString();
    }

    /** From a file that anybody may have edited: what cannot be is left out. */
    void read(String text) {
        clear();
        if (text == null) return;
        for (String part : text.substring(0, Math.min(text.length(), 1000)).split(";")) {
            String[] words = part.split(" ");
            Status status = words.length == 3 ? Status.of(words[0]) : null;
            if (status == null) continue;
            try {
                float seconds = Float.parseFloat(words[2]);
                if (Float.isFinite(seconds)) add(status, Integer.parseInt(words[1]), seconds);
            } catch (NumberFormatException e) {
                // As if it was not there.
            }
        }
    }
}
