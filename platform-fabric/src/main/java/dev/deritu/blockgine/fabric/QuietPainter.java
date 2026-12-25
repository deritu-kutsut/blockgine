package dev.deritu.blockgine.fabric;

import dev.deritu.blockgine.ui.GuiSprites;
import dev.deritu.blockgine.ui.UiPainter;
import java.util.List;

/** Draws nothing, but reads the shapes of the sprites that it is asked for, so that the first real picture has them. */
record QuietPainter(GuiSprites sprites) implements UiPainter {
    @Override
    public boolean has(String image) {
        return sprites.shape(image) != null;
    }

    @Override
    public void image(String image, float x, float y, float width, float height, int tint) {
        if (image.startsWith(GuiSprites.GUI)) has(image);
    }

    @Override
    public void rect(float x, float y, float width, float height, float radius, int color) {}

    @Override
    public void ellipse(float x, float y, float width, float height, int color) {}

    @Override
    public void text(String text, float x, float y, float width, float height, float size, int color, boolean bold, int align, int valign) {}

    @Override
    public void lines(List<Line> lines, float x, float y, float width, float height) {}
}
