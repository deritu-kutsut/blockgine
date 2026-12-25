package dev.deritu.blockgine.render;

/**
 * How much of the weather a computer can draw without slowing the match down. It begins with what its card should be able to, takes some
 * away when frames take too long while something falls, and only gives it back after a long time of quick ones, and not for ever.
 */
public final class Pace {
    /** Sheets of rain at each level. */
    private static final int[] SHEETS = {3, 4, 5, 8};
    /** Seconds of a frame that is too slow, and of one with time to spare. */
    private static final float SLOW = 1 / 38f, QUICK = 1 / 56f;
    private static final float LOOK = 1.5f, PATIENCE = 20;
    private static final int TRIES = 2;

    private final int best;
    private int level, tries;
    private float time, quick;
    private int frames;

    /** {@code strong} is a card that is not part of the processor. */
    public Pace(boolean strong) {
        level = best = strong ? 3 : 2;
    }

    /** Call it in each frame with how long the last one took. */
    public void frame(float seconds, boolean falls) {
        // One that takes this long was not slow: something was loading, or the window was away.
        if (!falls || !(seconds > 0 && seconds < 0.4f)) return;
        time += seconds;
        frames++;
        if (time < LOOK) return;
        float each = time / frames;
        quick = each < QUICK ? quick + time : 0;
        time = frames = 0;
        if (each > SLOW && level > 0) level--;
        else if (quick > PATIENCE && level < best && tries < TRIES) {
            quick = 0;
            tries++;
            level++;
        }
    }

    public int sheets() {
        return SHEETS[level];
    }

    /** Whether the clouds darken the floor too, which costs a little in every pixel. */
    public boolean shadows() {
        return level >= 2;
    }
}
