package dev.deritu.blockgine.logic;

import org.joml.Vector3f;

/** Somebody who is seen away from their place because what carries them is, and who gets on and off it without a jump on the screen. */
public final class Rider {
    /** Seconds until who gets on or off is hardly seen away from their place. */
    private static final float SOFT = 0.1f;
    /** Metres. Who is further away than this was taken somewhere else. */
    public static final float APART = 3;

    private static final Vector3f NOWHERE = new Vector3f();

    private Object on;
    /** What is left of what carried them before. */
    private final Vector3f rest = new Vector3f();
    /** Metres from their place to where they are seen. */
    public final Vector3f lag = new Vector3f();

    /** Now this carries them, or null, and is seen {@code away} from its place. */
    public void on(Object carrier, Vector3f away) {
        on(carrier, away, NOWHERE);
    }

    /** The same after something took them {@code taken} metres at once, which is not seen yet. */
    public void on(Object carrier, Vector3f away, Vector3f taken) {
        if (carrier != on) {
            on = carrier;
            rest.set(lag).sub(taken).sub(away);
            if (rest.length() > APART) rest.zero();
        }
        lag.set(away).add(rest);
    }

    /** Their place was wrong, by this much, and they get to the right one little by little. Not while something carries them, which goes on there itself. */
    public void corrected(Vector3f by) {
        if (on != null || by.length() > APART) return;
        rest.add(by);
        lag.add(by);
    }

    /** Time goes by. */
    public void fade(float seconds) {
        rest.mul((float) Math.exp(-seconds / SOFT));
        if (rest.lengthSquared() < 1e-8f) rest.zero();
    }

    /** Whether they are seen where they are, and nothing carries them. */
    public boolean done() {
        return on == null && rest.x == 0 && rest.y == 0 && rest.z == 0;
    }
}
