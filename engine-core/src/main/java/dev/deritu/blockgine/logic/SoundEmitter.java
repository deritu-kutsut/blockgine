package dev.deritu.blockgine.logic;

/** A sound that comes from an entity. */
public final class SoundEmitter extends Effect {
    /** One of the game, or one of the platform with its full name, such as {@code minecraft:block.bell.use}. */
    public String sound = "";
    /** Seconds between one time and the next. With 0 it sounds once, each time that {@code on} arrives. */
    public float every;
    public float volume = 1, pitch = 1;
    /** Further than this nobody hears it. */
    public float radius = 14;
}
