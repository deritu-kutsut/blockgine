package dev.deritu.blockgine.editor;

import dev.deritu.blockgine.render.Camera;
import dev.deritu.blockgine.render.RenderView;
import dev.deritu.blockgine.scene.Entity;

/** What the editor shows in the middle for a document whose objects are nowhere, such as what the heroes can do. There is nothing to place or to move in it. */
public interface Stage extends RenderView {
    /** Before each frame, with the one that is chosen, or null. {@code revision} changes with each change of the document. The camera is the one of the editor. */
    void show(Entity chosen, int revision, Camera camera, float seconds);

    /** Where the camera begins. */
    void frame(Camera camera);
}
