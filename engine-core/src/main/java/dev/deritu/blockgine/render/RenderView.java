package dev.deritu.blockgine.render;

import java.util.List;

/** Something with a camera that a platform can draw: a match, or the editor. */
public interface RenderView {
    Camera camera();

    LightRig lights();

    float time();

    /** Geometry that rarely changes. A new list means that it did. Queues that are also in the old one are still valid. */
    List<RenderQueue> still();

    /** False when that part of {@link #still()} is out of sight. */
    default boolean visible(int part) {
        return true;
    }

    /** What of {@link #still()} is not seen now, or null when all of it is. */
    default Cutaway cutaway() {
        return null;
    }

    /** Fills the queue of everything that moves. */
    RenderQueue draw();
}
