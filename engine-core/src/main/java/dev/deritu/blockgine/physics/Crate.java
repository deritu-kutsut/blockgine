package dev.deritu.blockgine.physics;

/** A solid box that who walks against it pushes. It falls, floats and rides on what moves, and stands always straight. */
public final class Crate {
    public final Body body;
    /** Metres per second, at the most, when somebody pushes it. */
    public final float speed;
    final PhysicsWorld.Collider collider;

    Crate(Body body, float speed, PhysicsWorld.Collider collider) {
        this.body = body;
        this.speed = speed;
        this.collider = collider;
    }

    /** Takes it somewhere at once, without looking at what is there. */
    public void put(float x, float y, float z) {
        body.position.set(x, y, z);
        settle();
    }

    void settle() {
        collider.box = body.box();
    }

    /** Takes it out of the world for a while, or back into it. */
    public void solid(boolean solid) {
        collider.enabled = solid;
    }

    /** Whether it is there for anybody. */
    public boolean solid() {
        return collider.enabled;
    }
}
