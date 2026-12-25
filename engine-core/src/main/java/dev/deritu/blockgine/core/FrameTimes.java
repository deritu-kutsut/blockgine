package dev.deritu.blockgine.core;

/** How long the frames of a match took. Counting one is an addition, and it makes no garbage. */
public final class FrameTimes {
    /** Half milliseconds, and the last place for all that took longer. */
    private static final int PLACES = 501;
    private final int[] many = new int[PLACES];
    private int count;
    private double total;
    private float worst;

    public void add(float seconds) {
        if (!(seconds > 0)) return;
        float millis = seconds * 1000;
        many[(int) Math.min(PLACES - 1, millis * 2)]++;
        count++;
        total += seconds;
        worst = Math.max(worst, millis);
    }

    public int count() {
        return count;
    }

    public double seconds() {
        return total;
    }

    public float worst() {
        return worst;
    }

    /** Milliseconds that this part of the frames did not go over, from 0 to 1. */
    public float under(double part) {
        long wanted = (long) Math.ceil(count * part), seen = 0;
        for (int i = 0; i < PLACES; i++) {
            seen += many[i];
            if (seen >= wanted) return i == PLACES - 1 ? worst : Math.min(worst, (i + 1) / 2f);
        }
        return worst;
    }

    /** How many took at least this long. */
    public int over(int millis) {
        int found = 0;
        for (int i = Math.min(PLACES - 1, millis * 2); i < PLACES; i++) found += many[i];
        return found;
    }
}
