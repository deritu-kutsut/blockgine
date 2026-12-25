package dev.deritu.crystaldepths;

import dev.deritu.blockgine.logic.Zone;
import dev.deritu.blockgine.physics.Box;
import org.joml.Vector3f;

/** Somewhere to go through, after those with a lower number. Whoever falls comes back to the last one. In a race the one with the highest number is where it ends. */
public final class Checkpoint extends Zone {
    static final int MOST = 200;
    /** Less than this could be crossed between two ticks of a dodge. */
    private static final float THINNEST = 0.6f;

    public int order = 1;
    /** That the team gets for the rest of the race. */
    public float seconds;

    public Checkpoint() {
        width = 4;
        height = 4;
        depth = 1;
        followTurn = true;
    }

    float gives() {
        return Foe.limit(seconds, 0, Goal.LONGEST, 0);
    }

    /** What the file says, but never so thin that somebody goes through it unseen. */
    Box place() {
        Vector3f at = CrystalDepthsGame.place(entity());
        Box box = Box.centered(at.x + finite(offsetX), at.y + finite(offsetY), at.z + finite(offsetZ), Foe.limit(width, THINNEST, 1000, 4), Foe.limit(height, THINNEST, 1000, 4), Foe.limit(depth, THINNEST, 1000, 1));
        return followTurn ? box.turn(CrystalDepthsGame.turned(entity()), at.x, at.z) : box;
    }

    private static float finite(float value) {
        return Foe.limit(value, -1000, 1000, 0);
    }
}
