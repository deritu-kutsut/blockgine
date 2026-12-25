package dev.deritu.blockgine.audio;

/** What a platform must offer to be heard. Servers use {@link #SILENT}. */
@FunctionalInterface
public interface AudioOutput {
    AudioOutput SILENT = (sound, volume, pitch, pan) -> {};

    /** {@code pan} goes from -1, left, to 1, right. */
    void play(String sound, float volume, float pitch, float pan);

    /** The side where something is heard that is this far from the ear. {@code turned} is how much the camera is, in radians. */
    static float side(float x, float z, float turned) {
        return Math.clamp((x * (float) Math.cos(turned) - z * (float) Math.sin(turned)) / 14, -1, 1);
    }

    /** A match ended: what still sounds of it is cut. */
    default void stop() {}
}
