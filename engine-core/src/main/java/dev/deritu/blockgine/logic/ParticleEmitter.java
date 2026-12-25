package dev.deritu.blockgine.logic;

/** Glowing sparks that come out of an entity. */
public final class ParticleEmitter extends Effect {
    /** One of {@link dev.deritu.blockgine.minecraft.ParticleSheet#NAMES}, the particles of Minecraft, or empty for plain sparks. */
    public String sprite = "";
    /** The colour of the sparks. It tints a sprite, which has its own colours with 1, 1, 1. */
    public float red = 1, green = 0.6f, blue = 0.25f;
    /** Sparks per second. */
    public float rate = 12;
    /** Sparks at once, each time that {@code on} arrives. */
    public float burst;
    public float speed = 0.8f, size = 0.06f;
    /** Seconds. */
    public float life = 1.2f;
    /** How fast they gain height. Below 0 they fall. */
    public float rise = 0.6f;
    /** Radius of the place where they come out. */
    public float spread = 0.3f;
}
