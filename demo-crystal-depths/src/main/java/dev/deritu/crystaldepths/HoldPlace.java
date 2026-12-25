package dev.deritu.crystaldepths;

import dev.deritu.blockgine.logic.Zone;
import dev.deritu.blockgine.physics.Box;
import org.joml.Vector3f;

/** Somewhere to stay: it gives a point each second to the only team that is in it. */
public final class HoldPlace extends Zone {
    static final int MOST = 4;

    /** What the players read of it, or nothing. */
    public String name = "";

    public HoldPlace() {
        width = 5;
        height = 3;
        depth = 5;
    }

    /** The file may say anything. */
    Box place() {
        Vector3f at = CrystalDepthsGame.place(entity());
        Box box = Box.centered(at.x + Foe.limit(offsetX, -1000, 1000, 0), at.y + Foe.limit(offsetY, -1000, 1000, 0), at.z + Foe.limit(offsetZ, -1000, 1000, 0), Foe.limit(width, 1, 200, 5), Foe.limit(height, 1, 200, 3), Foe.limit(depth, 1, 200, 5));
        return followTurn ? box.turn(CrystalDepthsGame.turned(entity()), at.x, at.z) : box;
    }
}
