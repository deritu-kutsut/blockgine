package dev.deritu.blockgine.input;

/** A gamepad, whatever reads it. The tests play with pretended ones. */
public interface Pad {
    /** By the place of the four on the right: A is the lowest one on all of them, whatever is written on it. */
    enum Button {
        A, B, X, Y, BACK, START, L3, R3, LB, RB, UP, DOWN, LEFT, RIGHT, LT, RT, P1, P2, P3, P4;

        /** As it goes in an {@link InputMap}. */
        public final String input = "pad." + name().toLowerCase(java.util.Locale.ROOT);
    }

    /** What the gamepad says now. It is filled again and again, so that reading it leaves nothing behind. */
    final class State {
        static final Button[] ALL = Button.values();
        public final boolean[] down = new boolean[ALL.length];
        /** From -1 to 1, to the right and down, and the triggers from 0 to 1. */
        public float leftX, leftY, rightX, rightY, leftTrigger, rightTrigger;
        public Keys.Style style = Keys.Style.LETTERS;

        public void clear() {
            java.util.Arrays.fill(down, false);
            leftX = leftY = rightX = rightY = leftTrigger = rightTrigger = 0;
        }
    }

    /** Fills all of {@code state}. Returns false when no gamepad is connected. It is called in each frame. */
    boolean read(State state);

    /** Why a gamepad that is connected may do nothing. {@code UNKNOWN} is a controller whose buttons nobody has described, and {@code CLOSED} a system that gives none. */
    enum Trouble { NONE, UNKNOWN, CLOSED }

    default Trouble trouble() {
        return Trouble.NONE;
    }
}
