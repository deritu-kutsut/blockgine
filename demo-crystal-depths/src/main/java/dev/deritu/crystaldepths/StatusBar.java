package dev.deritu.crystaldepths;

import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.Skin;
import dev.deritu.blockgine.ui.UiPainter;
import java.util.Map;

/** What lasts on the own hero, next to the map as at the top right corner of Minecraft: in the first row what helps, and under it what does not. */
final class StatusBar {
    static final int BOX = 24, ICON = 18;
    private static final int STEP = 25, ROW = 35;
    /** Seconds in which it blinks before it ends. */
    private static final int LAST = 5;
    private float time;

    void update(float seconds) {
        time += seconds;
    }

    static int seconds(Map<String, Float> stats, Status status) {
        return stats.getOrDefault(status.stat, 0f).intValue() % Status.LEVEL;
    }

    /** 0 when it is not there. */
    static int level(Map<String, Float> stats, Status status) {
        return stats.getOrDefault(status.stat, 0f).intValue() / Status.LEVEL;
    }

    static String clock(int seconds) {
        return seconds / 60 + ":" + (seconds % 60 < 10 ? "0" : "") + seconds % 60;
    }

    /** {@code right} is where it ends. */
    void draw(UiPainter painter, Map<String, Float> stats, float right, float top, float pixel) {
        int[] many = new int[2];
        for (Status status : Status.values()) {
            if (level(stats, status) == 0) continue;
            int row = status.harmful ? 1 : 0, left = seconds(stats, status);
            float x = right - STEP * ++many[row] * pixel, y = top + row * ROW * pixel;
            if (!Skin.draw(painter, "gui:hud/effect_background", x, y, BOX * pixel, BOX * pixel)) painter.rect(x, y, BOX * pixel, BOX * pixel, 0, 0xC0202020);
            int alpha = left > LAST ? 255 : Math.round(150 + 105 * (float) Math.cos(time * 6));
            icon(painter, status, x + 3 * pixel, y + 3 * pixel, pixel, alpha);
            int level = level(stats, status);
            if (level > 1) painter.text("" + level, x, y + 15 * pixel, (BOX - 2) * pixel, 8 * pixel, 10 * pixel, GuiColors.WHITE, false, 2, 0);
            painter.text(clock(left), x, y + (BOX + 1) * pixel, BOX * pixel, 8 * pixel, 10 * pixel, status.harmful ? GuiColors.RED : GuiColors.WHITE, false, 1, 0);
        }
    }

    static void icon(UiPainter painter, Status status, float x, float y, float pixel, int alpha) {
        // The picture of an item has 16 pixels, and the one of an effect 18.
        float in = status == Status.FIRE ? 1 : 0, size = (ICON - 2 * in) * pixel;
        if (status == Status.FIRE || painter.has(status.picture())) painter.image(status.picture(), x + in * pixel, y + in * pixel, size, size, GuiColors.alpha(GuiColors.WHITE, alpha));
        else painter.rect(x, y, ICON * pixel, ICON * pixel, 0, status.color);
    }
}
