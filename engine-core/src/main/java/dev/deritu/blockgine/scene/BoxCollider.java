package dev.deritu.blockgine.scene;

import dev.deritu.blockgine.physics.Box;

/**
 * A solid box. It turns with its entity, only around the vertical, if {@link #followTurn} says so, and in any way with {@link #lean}: then
 * it can be a ramp. The offset goes to the centre of its base.
 */
public final class BoxCollider extends Component {
    public float width = 1, height = 1, depth = 1, offsetX, offsetY, offsetZ;
    public boolean followTurn;
    /** Null is no, so that the levels from before are written as they were. */
    public Boolean lean;

    public BoxCollider() {}

    public BoxCollider(float width, float height, float depth) {
        this.width = width;
        this.height = height;
        this.depth = depth;
    }

    /** A negative size counts as none. */
    public Box box() {
        var world = entity().worldMatrix();
        if (leans(world)) return Box.turned(world, offsetX, offsetY, offsetZ, Math.max(0, width), Math.max(0, height), Math.max(0, depth));
        var p = world.getTranslation(new org.joml.Vector3f());
        Box box = Box.centered(p.x + offsetX, p.y + offsetY, p.z + offsetZ, Math.max(0, width), Math.max(0, height), Math.max(0, depth));
        return turns() ? box.turn(Entity.yaw(world), p.x, p.z) : box;
    }

    /** Whether it goes around the vertical with its entity, and with what moves it. */
    public boolean turns() {
        return followTurn || leaning();
    }

    public boolean leaning() {
        return Boolean.TRUE.equals(lean);
    }

    /** Whether its entity does not stand straight and it goes with it. */
    public boolean leans() {
        return leans(entity().worldMatrix());
    }

    private boolean leans(org.joml.Matrix4f world) {
        return leaning() && world.m11() < world.getScale(new org.joml.Vector3f()).y * 0.999999f;
    }
}
