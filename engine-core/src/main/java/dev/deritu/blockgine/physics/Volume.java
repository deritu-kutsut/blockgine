package dev.deritu.blockgine.physics;

import org.joml.Vector3f;

/** A place that stops nobody but changes how bodies move in it. Put it in a world with {@link PhysicsWorld#add(Volume)}. */
public final class Volume {
    /**
     * {@code WIND} takes along whoever is inside, {@code PAD} throws whoever touches it, and on {@code LADDER} nobody falls. In the liquids
     * bodies float or sink, and go slower.
     */
    public enum Kind {
        WATER, LAVA, WIND, PAD, LADDER;

        public boolean liquid() {
            return this == WATER || this == LAVA;
        }
    }

    public final Kind kind;
    public Box box;
    public boolean enabled = true;
    /** Metres per second: how fast it takes bodies along, or how fast a pad throws them. */
    public final Vector3f push = new Vector3f();

    /** What a liquid takes from who is in it, for the game to do. */
    public float harm;

    public Volume(Kind kind, Box box) {
        this.kind = kind;
        this.box = box;
    }
}
