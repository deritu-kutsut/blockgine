package dev.deritu.crystaldepths;

import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.scene.Component;
import org.joml.Vector3f;

/**
 * A room of a level that is not a row of rooms: a box around the place of the entity, which is in the middle of its floor. With one or more
 * of these the level has only the rooms that they say, wherever they are, in the order of {@link #order}. A room may have several.
 */
public final class Area extends Component {
    /** The largest side. A file may say anything. */
    private static final float LARGEST = 1000;

    /** The room, from 0, where the players start. The last one is that of the goal. */
    public int order;
    public float width = 16, height = 8, depth = 16;

    /** Turned with its entity. */
    Box box() {
        Vector3f p = CrystalDepthsGame.place(entity());
        return Box.centered(p.x, p.y, p.z, Foe.limit(width, 0.5f, LARGEST, 16), Foe.limit(height, 0.5f, LARGEST, 8), Foe.limit(depth, 0.5f, LARGEST, 16)).turn(CrystalDepthsGame.turned(entity()), p.x, p.z);
    }
}
