package dev.deritu.blockgine.editor;

import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Slide;

/** The file of a screen while it is edited. It is in no level: the editor has one for each screen in a scene of its own, and so it can undo, save and lose nothing as with a level. */
public final class ScreenDesign extends Component {
    /** One of {@link ScreenHost#screens}, and its text, which is empty when the game uses the normal one. */
    public String screen = "", text = "";

    /** How the panel shows a value from nothing to all. */
    @Slide(from = 0, to = 1)
    static final float SHARE = 0;
}
