package dev.deritu.blockgine.physics;

import org.joml.Vector3f;

/** A moving box that never turns: characters, enemies, loot and projectiles. The position is the centre of its base. */
public final class Body {
    public final Vector3f position = new Vector3f();
    public final Vector3f velocity = new Vector3f();
    public final float width, height;
    public boolean gravity = true;
    /** How fast it comes down, next to the usual. */
    public float weight = 1;
    /** Bodies that push each other apart. */
    public boolean solid = true;
    /** Moved only by {@link PhysicsWorld#move}, one call per player command, and not by the world step. */
    public boolean manual;
    public boolean onGround;
    /** Set when the last step ran into a wall. */
    public boolean blocked;

    /** How much of its height is in a liquid while it floats. With more than 1 it sinks. */
    public float draught = 0.5f;
    /** Goes down in a liquid instead of floating, and down a ladder. */
    public boolean dives;
    /** Gets out of a liquid over an edge that is not much higher, and goes up ladders, by going against them. */
    public boolean climbs;
    /** Whether ladders are for it, for one that {@link #climbs} out of a liquid. */
    public boolean ladders = true;
    /** Goes up along any wall by going against it, as a spider. */
    public boolean scales;
    /** The height of the feet to which it swims in a liquid, instead of floating, or NaN. */
    public float depth = Float.NaN;
    /** What pushes solid bodies apart does not take it from where it stands to a place without a floor under it. */
    public boolean careful;
    /** Goes through the other bodies, as one that jumps over them. Doors and platforms take it along all the same. */
    public boolean passes;
    /** Whether it moves a {@link Crate} by going against it. */
    public boolean pushes;
    /** Only what is solid stops it: no liquid, no wind, no pad and no ladder does anything to it. For who looks for a way. */
    public boolean dry;
    /** What a pad gave it, in metres per second along the floor. It lasts until it lands. */
    public final Vector3f flung = new Vector3f();
    /** What the last move found: whether it is in water or lava, and whether nothing but the liquid holds it. */
    public boolean wet, burning, swims;
    /** The most {@link Volume#harm} of the liquids where the last move found it. */
    public float harm;
    /** Whether a pad threw it in the last move. */
    public boolean thrown;
    /** The solid box that this body is, which does not stop it, or null. */
    PhysicsWorld.Collider own;
    /** Metres that it may still push something in this move. */
    float pushLeft;

    public Body(float width, float height) {
        this.width = width;
        this.height = height;
    }

    /** Forgets how it moved and what it was in, for one that is taken somewhere else at once. */
    public void still() {
        velocity.zero();
        flung.zero();
        harm = 0;
        wet = burning = swims = thrown = false;
    }

    public Box box() {
        return Box.centered(position.x, position.y, position.z, width, height, width);
    }
}
