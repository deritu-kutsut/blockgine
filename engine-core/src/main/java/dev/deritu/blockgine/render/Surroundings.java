package dev.deritu.blockgine.render;

import org.joml.Vector3f;

/**
 * When to draw what is around a place, for what shines without ray tracing. Each picture takes {@link #STEPS} frames: one for each side of a box, one to
 * shrink them and one to make the rough versions. While the next one is made, the one before fades into the last one, so that nothing jumps.
 * It says what to do and the renderer does it.
 */
public final class Surroundings {
    public static final int STEPS = 8;
    /** Metres that the view goes before the next picture is made somewhere else, and those after which the old ones are worth nothing. */
    private static final float NEAR = 1.5f, FAR = 12;
    /** Frames that go on after the last thing that shines went out of sight. */
    private static final int PATIENCE = 120;

    /** Where each picture was made, which is always a place that the view was at, and how much it counts: 0 when it is not there. */
    public final Vector3f from = new Vector3f(), to = new Vector3f(), making = new Vector3f();
    public float fromWeight, toWeight;
    /** Which of the two halves has {@link #to}. The next one is written in the other. */
    public int half;
    private int step, patience;
    private boolean rest;
    private final boolean weak;

    /** On a {@code weak} card every other frame does nothing, except for the first picture. */
    public Surroundings(boolean weak) {
        this.weak = weak;
    }

    /** Returns what to do in this frame, from 0 to {@link #STEPS} - 1, or -1 for nothing. {@link #needed} says whether to keep the pictures. {@code shines} is whether something was seen that needs it. */
    public int next(Vector3f target, boolean shines) {
        if (shines) patience = PATIENCE;
        // In the frame in which it ends there is nothing to do either, because the pictures go.
        if (patience == 0 || --patience == 0 || !target.isFinite()) {
            forget();
            return -1;
        }
        if (toWeight > 0 && target.distance(to) > FAR || step > 0 && target.distance(making) > FAR) {
            forget();
            patience = PATIENCE;
        }
        if (step == 0 && (toWeight == 0 || target.distance(to) > NEAR)) making.set(target);
        else if (step == 0) making.set(to);
        rest = weak && toWeight > 0 && !rest;
        return rest ? -1 : step;
    }

    /** Whether something that shines was seen not long ago. */
    public boolean needed() {
        return patience > 0;
    }

    /** How much of {@link #to} is seen over {@link #from}, from 0 to 1, in the frame of {@link #next}. */
    public float blend() {
        // Half of the steps show only one picture, which is less work for the card.
        return Math.min(1, (step + 1f) / (STEPS / 2));
    }

    /** The work of this frame is done. After the last step there is a new picture. */
    public void done() {
        if (++step < STEPS) return;
        step = 0;
        from.set(to);
        fromWeight = toWeight;
        to.set(making);
        toWeight = 1;
        half = 1 - half;
    }

    private void forget() {
        fromWeight = toWeight = 0;
        step = patience = 0;
    }
}
