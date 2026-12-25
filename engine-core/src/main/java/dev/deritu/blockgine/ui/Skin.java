package dev.deritu.blockgine.ui;

import java.util.ArrayList;
import java.util.List;

/**
 * The controls of Minecraft, with the resource packs of the player. Without Minecraft they are plain rectangles of the same colours. Boxes are
 * in pixels of the screen, and {@code edge} is how many of them each pixel of Minecraft takes, which {@link GuiSprites#unit} gives.
 */
public final class Skin {
    private static final String BUTTON = "gui:widget/button", FIELD = "gui:widget/text_field", SLOT = "gui:container/slot", POPUP = "gui:popup/background";
    /** Icons in a row, such as the hearts: each one is 9 pixels wide and covers one of the next. */
    private static final int ICONS = 10, ICON = 9, STEP = 8;
    static final String SLIDER = "gui:widget/slider", HEARTS = "gui:hud/heart";
    /** How wide the handle of a slider is, and how many ticks the hearts blink after a blow. */
    static final int HANDLE = 8, BLINK = 20;
    /** Under this much life the hearts shake. */
    private static final float LOW = 0.2f;

    /** A line of a tooltip. */
    public record Line(String text, int color) {}

    private Skin() {}

    /** A rectangle with an edge, for where there is no picture. */
    public static void framed(UiPainter painter, float x, float y, float width, float height, float edge, int line, int fill) {
        painter.rect(x, y, width, height, 0, line);
        painter.rect(x + edge, y + edge, width - 2 * edge, height - 2 * edge, 0, fill);
    }

    /** Returns false when there is no such picture, and then nothing is drawn. */
    public static boolean draw(UiPainter painter, String image, float x, float y, float width, float height) {
        if (!painter.has(image)) return false;
        painter.image(image, x, y, width, height, GuiColors.WHITE);
        return true;
    }

    public static void button(UiPainter painter, float x, float y, float width, float height, float edge, boolean enabled, boolean over) {
        if (!draw(painter, !enabled ? BUTTON + "_disabled" : over ? BUTTON + "_highlighted" : BUTTON, x, y, width, height)) {
            framed(painter, x, y, width, height, edge, enabled && over ? GuiColors.WHITE : GuiColors.BLACK, enabled ? GuiColors.BUTTON : GuiColors.BUTTON_OFF);
        }
    }

    /** Where something is written. */
    public static void field(UiPainter painter, float x, float y, float width, float height, float edge, boolean focused) {
        if (!draw(painter, focused ? FIELD + "_highlighted" : FIELD, x, y, width, height)) framed(painter, x, y, width, height, edge, focused ? GuiColors.WHITE : GuiColors.FIELD_EDGE, GuiColors.BLACK);
    }

    /** A window with things inside, such as a chest. Its texts are {@link GuiColors#LABEL}. */
    public static void window(UiPainter painter, float x, float y, float width, float height, float edge) {
        if (!draw(painter, GuiSprites.WINDOW, x, y, width, height)) framed(painter, x, y, width, height, edge, GuiColors.BLACK, GuiColors.WINDOW);
    }

    /** A dark window, for texts and buttons. */
    public static void popup(UiPainter painter, float x, float y, float width, float height, float edge) {
        if (!draw(painter, POPUP, x, y, width, height)) framed(painter, x, y, width, height, edge, GuiColors.DARK_GRAY, GuiColors.POPUP);
    }

    /** Of 18 pixels of Minecraft on each side, with 16 for the item. */
    public static void slot(UiPainter painter, float x, float y, float side) {
        if (!draw(painter, SLOT, x, y, side, side)) framed(painter, x, y, side, side, side / 18, GuiColors.SLOT_EDGE, GuiColors.SLOT);
    }

    /** A list longer than its place: {@code from} and {@code size} are the part on screen, from 0 to 1. */
    public static void scroller(UiPainter painter, float x, float y, float width, float height, float from, float size) {
        if (!draw(painter, "gui:widget/scroller_background", x, y, width, height)) painter.rect(x, y, width, height, 0, GuiColors.BLACK);
        float high = Math.max(width, height * size), top = y + (height - high) * Math.clamp(from / Math.max(1e-3f, 1 - size), 0, 1);
        if (!draw(painter, "gui:widget/scroller", x, top, width, high)) painter.rect(x, top, width, high, 0, GuiColors.WINDOW);
    }

    /**
     * A value from 0 to 1. {@code look} is the beginning of the names of two pictures, {@code gui:boss_bar/blue} for those that end in
     * {@code _background} and {@code _progress}, or the one of a row of ten icons: {@code gui:hud/heart}, {@code gui:hud/armor} or
     * {@code gui:hud/food}. The colours are for where there are none.
     */
    public static void bar(UiPainter painter, String look, float x, float y, float width, float height, float value, int fill, int track) {
        String progress = look + "_progress", split = painter.has(look + "/full") ? look + "/" : look + "_", full = split + "full";
        // The one of the slots at hand fills upwards, and is only there until it is full.
        if (look.endsWith("hotbar_attack_indicator") && painter.has(progress)) {
            if (value >= 1 || !draw(painter, look + "_background", x, y, width, height)) return;
            float gone = Math.round(18 * (1 - value)) * Math.round(height / 18);
            painter.clip(x, y + gone, width, height - gone);
            draw(painter, progress, x, y, width, height);
            painter.unclip();
        } else if (painter.has(progress)) {
            draw(painter, look + "_background", x, y, width, height);
            if (value > 0) painter.part(progress, x, y, width, height, value, GuiColors.WHITE);
        } else if (painter.has(full)) {
            hearts(painter, look, 0, x, y, width, height, value, value, 0, fill, track);
        } else {
            painter.rect(x, y, width, height, 0, track);
            if (value > 0) painter.rect(x, y, width * value, height, 0, fill);
        }
    }

    /** Ticks of Minecraft since some moment. */
    static long ticks() {
        return System.nanoTime() / 50_000_000;
    }

    /** So many icons in a row, or ten with 0. Those that do not fit cover more of each other. For {@code blink} ticks, which may be over, they also show {@code before}, what there was before a blow. */
    static void hearts(UiPainter painter, String look, int count, float x, float y, float width, float height, float value, float before, long blink, int fill, int track) {
        String split = painter.has(look + "/full") ? look + "/" : look + "_";
        if (!painter.has(split + "full")) {
            painter.rect(x, y, width, height, 0, track);
            if (value > 0) painter.rect(x, y, width * value, height, 0, fill);
            return;
        }
        int icons = count <= 0 ? ICONS : count;
        float scale = Math.min(width / ((ICONS - 1) * STEP + ICON), height / ICON);
        if (scale >= 0.99f) scale = (float) Math.floor(scale + 0.01f);
        // Any life at all is half a heart.
        int halves = halves(value, icons), lost = halves(before, icons);
        boolean hearts = split.endsWith("/"), white = blink > 0 && blink / 3 % 2 == 1;
        String empty = split + (hearts ? "container" : "empty") + (white ? "_blinking" : "");
        float left = Math.round(x), top = Math.round(y + (height - ICON * scale) / 2), size = ICON * scale;
        float step = icons <= ICONS ? STEP * scale : (float) (ICONS - 1) * STEP * scale / (icons - 1);
        long tick = ticks();
        for (int i = 0; i < icons; i++) {
            float at = Math.round(left + i * step), up = hearts && value <= LOW && (tick * 31 + i * 17 ^ tick >> 2) % 2 != 0 ? top + scale : top;
            draw(painter, empty, at, up, size, size);
            if (white && lost > halves) icon(painter, split, "_blinking", i, lost, at, up, size);
            icon(painter, split, "", i, halves, at, up, size);
        }
    }

    private static int halves(float value, int icons) {
        return (int) Math.ceil(value * icons * 2 - 1e-3f);
    }

    private static void icon(UiPainter painter, String split, String end, int at, int halves, float x, float y, float size) {
        if (halves > at * 2) draw(painter, split + (halves > at * 2 + 1 ? "full" : "half") + end, x, y, size, size);
    }

    /** A value that is dragged. Its text goes over it. */
    public static void slider(UiPainter painter, float x, float y, float width, float height, float edge, float value, boolean over) {
        if (!draw(painter, over ? SLIDER + "_highlighted" : SLIDER, x, y, width, height)) framed(painter, x, y, width, height, edge, over ? GuiColors.WHITE : GuiColors.BLACK, GuiColors.BUTTON_OFF);
        float wide = HANDLE * edge, at = Math.round(x + (width - wide) * value);
        String handle = SLIDER + "_handle";
        if (!draw(painter, over ? handle + "_highlighted" : handle, at, y, wide, height)) framed(painter, at, y, wide, height, edge, over ? GuiColors.WHITE : GuiColors.BLACK, GuiColors.BUTTON);
    }

    /** Cuts a text into lines of this width, between words. Chinese and Japanese have none, and are cut anywhere but before a full stop. */
    public static List<String> wrap(UiPainter painter, String text, float size, float width) {
        List<String> lines = new ArrayList<>();
        for (String part : text.split("\n", -1)) {
            int from = 0, cut = 0;
            for (int i = 0; i < part.length(); i++) {
                char c = part.charAt(i);
                if (c == ' ' || c >= 0x2E80 && !Character.isLowSurrogate(c) && "\u3002\u3001\uFF0C\uFF1A\uFF01\uFF1F\uFF09\u300D\u30FC".indexOf(c) < 0) cut = i;
                if (c == ' ' || painter.textWidth(part.substring(from, i + 1), size, false) <= width) continue;
                int end = cut > from ? cut : Character.isLowSurrogate(c) ? i - 1 : i;
                if (end <= from) continue;
                lines.add(part.substring(from, end).strip());
                from = end;
                while (from < part.length() && part.charAt(from) == ' ') from++;
                cut = from;
                i = Math.max(i, from) - 1;
            }
            lines.add(part.substring(from).strip());
        }
        return lines;
    }

    /** What Minecraft says next to the pointer, always inside the screen. The first line is a name, a little apart from the others. */
    public static void tooltip(UiPainter painter, List<Line> lines, float mouseX, float mouseY, float screenWidth, float screenHeight, float pixel) {
        float size = 10 * pixel, most = Math.min(200 * pixel, screenWidth - 32 * pixel), w = 0;
        List<Line> cut = new ArrayList<>();
        for (Line line : lines) for (String part : wrap(painter, line.text, size, most)) cut.add(new Line(part, line.color));
        for (Line line : cut) w = Math.max(w, Math.min(most, painter.textWidth(line.text, size, false)));
        float gap = cut.size() > 1 ? 2 * pixel : 0, h = cut.size() * 10 * pixel + gap - 2 * pixel, pad = 4 * pixel;
        float x = mouseX + 12 * pixel, y = Math.clamp(mouseY - 12 * pixel, pad, Math.max(pad, screenHeight - h - pad));
        if (x + w + pad > screenWidth) x = Math.max(pad, mouseX - 16 * pixel - w);
        x = Math.round(x);
        y = Math.round(y);
        // The picture of Minecraft has a border of 9 pixels around it that is not seen.
        float out = 12 * pixel;
        if (draw(painter, "gui:tooltip/background", x - out, y - out, w + 2 * out, h + 2 * out)) draw(painter, "gui:tooltip/frame", x - out, y - out, w + 2 * out, h + 2 * out);
        else framed(painter, x - pad, y - pad, w + 2 * pad, h + 2 * pad, pixel, GuiColors.DARK_PURPLE, GuiColors.BLACK);
        for (int i = 0; i < cut.size(); i++) painter.text(cut.get(i).text, x, y + i * 10 * pixel + (i > 0 ? gap : 0), w, 8 * pixel, size, cut.get(i).color, false, 0, 0);
    }
}
