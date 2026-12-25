package dev.deritu.blockgine.logic;

import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Entity;
import org.joml.Vector3f;

/** A box of space that stops nobody. The entity is at the centre of its base. */
public abstract class Zone extends Component {
    public float width = 2, height = 2, depth = 2, offsetX, offsetY, offsetZ;
    /** Whether it turns with the entity, around the vertical. */
    public boolean followTurn;

    /** The only team that it is there for, or 0 for everybody. */
    public int forTeam() {
        return 0;
    }

    public Box box() {
        var world = entity().worldMatrix();
        Vector3f p = world.getTranslation(new Vector3f());
        Box box = Box.centered(p.x + offsetX, p.y + offsetY, p.z + offsetZ, Math.max(0, width), Math.max(0, height), Math.max(0, depth));
        return followTurn ? box.turn(Entity.yaw(world), p.x, p.z) : box;
    }
}
