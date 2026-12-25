package dev.deritu.blockgine.input;

/** What changes on a {@link Pad} from one frame to the next. Reading it makes no garbage. */
public final class PadInput {
    /** Under the first a stick is at rest, because none stays exactly in the middle, and from the second it is as far as it goes. */
    public static final float REST = 0.2f, FULL = 0.95f;
    /** A stick or a trigger is a button from the first of these, and stops being one under the second. */
    private static final float DOWN = 0.5f, UP = 0.35f;
    /** Seconds that a direction is held until it repeats, and between two of them. */
    private static final float WAITS = 0.4f, REPEATS = 0.1f;
    private static final String[] STICK = {"stick.left", "stick.right", "stick.up", "stick.down"};

    private final Pad.State state = new Pad.State();
    private final boolean[] was = new boolean[Pad.State.ALL.length], stick = new boolean[STICK.length], stickWas = new boolean[STICK.length];
    private final String[] presses = new String[was.length + STICK.length], releases = new String[presses.length];
    private final float[] ahead = new float[STICK.length];
    private int pressed, released;
    private boolean connected, moved;
    private float aimX, aimY, aim;
    private int stepX, stepY, heldX, heldY;
    private float repeat;

    /** Reads it once. When it is unplugged, what was held is let go. */
    public void read(Pad pad, float seconds) {
        connected = pad.read(state);
        if (!connected) state.clear();
        pressed = released = 0;
        state.down[Pad.Button.LT.ordinal()] = trigger(state.leftTrigger, was[Pad.Button.LT.ordinal()]);
        state.down[Pad.Button.RT.ordinal()] = trigger(state.rightTrigger, was[Pad.Button.RT.ordinal()]);
        for (int i = 0; i < was.length; i++) {
            if (state.down[i] != was[i]) change(Pad.State.ALL[i].input, state.down[i]);
            was[i] = state.down[i];
        }
        float left = far(state.leftX, state.leftY), scale = left == 0 ? 0 : left / length(state.leftX, state.leftY), x = number(state.leftX) * scale, y = number(state.leftY) * scale;
        ahead[0] = Math.max(0, -x);
        ahead[1] = Math.max(0, x);
        ahead[2] = Math.max(0, -y);
        ahead[3] = Math.max(0, y);
        for (int i = 0; i < STICK.length; i++) {
            stick[i] = trigger(ahead[i], stickWas[i]);
            if (stick[i] != stickWas[i]) change(STICK[i], stick[i]);
            stickWas[i] = stick[i];
        }
        aim = far(state.rightX, state.rightY);
        float turn = aim == 0 ? 0 : aim / length(state.rightX, state.rightY);
        aimX = number(state.rightX) * turn;
        aimY = number(state.rightY) * turn;
        moved = pressed > 0 || left > 0 || aim > 0;
        step(seconds);
    }

    private static boolean trigger(float value, boolean was) {
        return value >= (was ? UP : DOWN);
    }

    private static float number(float value) {
        return Float.isFinite(value) ? Math.clamp(value, -1, 1) : 0;
    }

    private static float length(float x, float y) {
        return (float) Math.sqrt(number(x) * number(x) + number(y) * number(y));
    }

    /** How far a stick is, from 0 to 1. The rest around the middle is a circle, so that no direction is better than another. */
    private static float far(float x, float y) {
        return Math.clamp((length(x, y) - REST) / (FULL - REST), 0, 1);
    }

    private void change(String input, boolean down) {
        if (down) presses[pressed++] = input;
        else releases[released++] = input;
    }

    /** One place further, for the windows: at once, and again and again while it is held. */
    private void step(float seconds) {
        boolean left = stick[0] || state.down[Pad.Button.LEFT.ordinal()], right = stick[1] || state.down[Pad.Button.RIGHT.ordinal()], up = stick[2] || state.down[Pad.Button.UP.ordinal()], down = stick[3] || state.down[Pad.Button.DOWN.ordinal()];
        int x = left == right ? 0 : left ? -1 : 1, y = up == down ? 0 : up ? -1 : 1;
        // A stick is never held exactly straight.
        if (x != 0 && y != 0) {
            if (Math.abs(state.leftX) > Math.abs(state.leftY)) y = 0;
            else x = 0;
        }
        stepX = stepY = 0;
        if (x != heldX || y != heldY) {
            heldX = x;
            heldY = y;
            repeat = WAITS;
        } else if (x == 0 && y == 0 || (repeat -= seconds) > 0) return;
        else repeat = REPEATS;
        stepX = x;
        stepY = y;
    }

    /** Gives to a game what was let go and how far the stick is. What was pressed may be for a window: see {@link #pressed(int)}. */
    public void feed(InputMap input) {
        for (int i = 0; i < released; i++) input.release(releases[i]);
        for (int i = 0; i < STICK.length; i++) input.level(STICK[i], ahead[i]);
    }

    public boolean connected() {
        return connected;
    }

    /** Whether the player did something with it in this frame. */
    public boolean moved() {
        return moved;
    }

    /** How many buttons were pressed in this frame, and which ones. */
    public int pressed() {
        return pressed;
    }

    public String pressed(int at) {
        return presses[at];
    }

    /** Where the right stick points, to the right and down, and how far it is. */
    public float aimX() {
        return aimX;
    }

    public float aimY() {
        return aimY;
    }

    public float aim() {
        return aim;
    }

    public int stepX() {
        return stepX;
    }

    public int stepY() {
        return stepY;
    }

    public Keys.Style style() {
        return state.style;
    }
}
