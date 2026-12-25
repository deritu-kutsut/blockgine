package dev.deritu.blockgine.ui;

import java.util.List;

/** What the key {@code look} of a design may ask for that is not one picture of Minecraft: its backgrounds and the ways of its texts. */
public final class Looks {
    /** Behind a window over the game, behind the menus, where the game goes out of focus, and behind a death. */
    public static final String WINDOW = "shade:window", MENU = "shade:menu", DEATH = "shade:death";
    /** The number over the bar of experience, the yellow text next to the title, and a text over the world with a dark box. */
    public static final String OUTLINE = "text:outline", SPLASH = "text:splash", CAPTION = "text:caption";
    /** In letters half as large where it does not fit in its box. */
    public static final String FIT = "text:fit";
    /** A title made of a block. */
    public static final String BLOCK = "block:";
    static final String ALL = "shade:(window|menu|death)|text:(outline|splash|caption|fit)|" + BLOCK + "[a-z0-9_]{1,100}";
    /** Between two lines, for letters of size 10. */
    private static final float LINE = 0.9f;
    /** From the edge of a box to its text, in pixels of Minecraft. */
    private static final int PAD = 11;

    private Looks() {}

    /** Draws a background and returns true, or returns false when {@code look} is something else. */
    static boolean shade(UiPainter painter, String look, float x, float y, float width, float height) {
        switch (look) {
            case WINDOW -> painter.gradient(x, y, width, height, 0xC0101010, 0xD0101010);
            case DEATH -> painter.gradient(x, y, width, height, 0x60500000, 0xA0803030);
            case MENU -> {
                painter.blur();
                if (!Skin.draw(painter, "gui:inworld_menu_background", x, y, width, height)) painter.rect(x, y, width, height, 0, GuiColors.SHADE);
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    /** A text of a design. It has several lines if it is long and its box has room for them. */
    static void text(UiPainter painter, UiDocument.Element e, UiView.Rect box, String text, float size, int color) {
        float x = box.x(), y = box.y(), width = box.width(), height = box.height(), line = Math.round(size * LINE), pixel = size / 10;
        if (e.look.equals(SPLASH)) {
            painter.splash(text, x + width / 2, y + height / 2, size);
            return;
        }
        if (e.look.startsWith(BLOCK) && painter.letters(text, e.look.substring(BLOCK.length()), x, y, width, height)) return;
        if (e.look.equals(OUTLINE)) {
            painter.shadow(false);
            for (int[] side : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) painter.text(text, x + side[0] * pixel, y + side[1] * pixel, width, height, size, GuiColors.alpha(GuiColors.BLACK, color >>> 24), e.bold, e.align, e.valign);
            painter.text(text, x, y, width, height, size, color, e.bold, e.align, e.valign);
            painter.shadow(true);
            return;
        }
        // The text of a button does not touch its edges.
        if (e.kind != UiDocument.Kind.TEXT && e.look.startsWith(GuiSprites.GUI)) {
            x += 2 * pixel;
            width -= 4 * pixel;
        }
        boolean boxed = e.kind == UiDocument.Kind.TEXT && e.look.startsWith(GuiSprites.GUI), caption = e.look.equals(CAPTION);
        float pad = boxed ? PAD * pixel : 0;
        List<String> lines = e.kind == UiDocument.Kind.TEXT && height - 2 * pad >= line * 2 ? Skin.wrap(painter, text, size, width - 2 * pad) : List.of(text);
        if (e.look.equals(FIT) && lines.size() > 1 && lines.size() * line > height) {
            size /= 2;
            line = Math.round(size * LINE);
            lines = Skin.wrap(painter, text, size, width);
        }
        if (boxed || caption) {
            float wide = 0;
            for (String one : lines) wide = Math.max(wide, Math.min(width - 2 * pad, painter.textWidth(one, size, e.bold)));
            float left = Math.round(x + pad + (width - 2 * pad - wide) * e.align / 2), high = lines.size() * line - pixel;
            if (boxed) Skin.draw(painter, e.look, left - pad, y, wide + 2 * pad, high + 2 * pad);
            else painter.rect(left - 2 * pixel, y - 2 * pixel, wide + 4 * pixel, high + 3 * pixel, 0, GuiColors.alpha(GuiColors.BLACK, (color >>> 24) / 2));
        }
        if (lines.size() == 1 && !boxed) {
            painter.text(text, x, y, width, height, size, color, e.bold, e.align, e.valign);
            return;
        }
        float top = y + pad + (boxed ? 0 : Math.max(0, height - lines.size() * line) * e.valign / 2);
        for (int i = 0; i < lines.size(); i++) painter.text(lines.get(i), x + pad, top + i * line, width - 2 * pad, line, size, color, e.bold, e.align, 0);
    }
}
