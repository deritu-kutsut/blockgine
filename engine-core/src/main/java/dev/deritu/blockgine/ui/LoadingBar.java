package dev.deritu.blockgine.ui;

/** What Minecraft shows while a world loads: a text and a thin green bar. The panorama behind belongs to the platform. */
public final class LoadingBar {
    private static final int WIDTH = 200, HIGH = 2, ABOVE = 50, TEXT = 10;

    private LoadingBar() {}

    /** {@code done} goes from 0 to 1, and {@code pixel} is how many pixels of the screen each one of Minecraft takes. */
    public static void draw(UiPainter painter, String text, float done, float width, float height, int pixel) {
        painter.blur();
        float top = Math.round(height / 2) - ABOVE * pixel, left = Math.round((width - WIDTH * pixel) / 2), bar = top + 12 * pixel;
        painter.text(text, 0, top, width, 8 * pixel, TEXT * pixel, GuiColors.WHITE, false, 1, 0);
        painter.rect(left, bar, WIDTH * pixel, HIGH * pixel, 0, GuiColors.BLACK);
        painter.rect(left, bar, Math.round(WIDTH * Math.clamp(done, 0, 1)) * pixel, HIGH * pixel, 0, 0xFF00FF00);
    }
}
