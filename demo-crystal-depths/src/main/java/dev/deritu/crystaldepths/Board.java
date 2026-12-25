package dev.deritu.crystaldepths;

import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.Skin;
import dev.deritu.blockgine.ui.Skin.Line;
import dev.deritu.blockgine.ui.UiPainter;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * Where the windows with many slots are drawn, which would be too long as designs. Its places are pixels of Minecraft from the corner of a window
 * in the middle of the screen. What can be clicked is noted while it is drawn.
 */
final class Board {
    static final int SLOT = 18;
    /** The size of a text whose pixels are like the others. */
    static final float TEXT = 10;

    /** In pixels of the screen. */
    record Area(float x, float y, float width, float height) {
        boolean contains(float px, float py) {
            return px >= x && py >= y && px < x + width && py < y + height;
        }
    }

    /** {@code sound} is what is heard when it is pressed, or empty: slots are silent, as in Minecraft. */
    /**
     * {@code slide} moves its value one step down or up, or is null. {@code show} brings one of a list into view, or is null for what is always there,
     * and {@code far} is out of sight now. {@code drags}: only a mouse needs it.
     */
    record Hot(String label, Area area, String sound, Runnable action, IntConsumer slide, Runnable show, boolean far, boolean drags) {}

    /** Hears the name of each sound. */
    Consumer<String> sounds = sound -> {};

    private final List<Hot> hots = new ArrayList<>();
    private UiPainter painter;
    private float width, height, mouseX, mouseY, scale, left, top;
    private int wide, high;

    /** The part of the window where a list is seen, from its top. */
    private float viewTop, viewHigh = Float.POSITIVE_INFINITY;

    /** The same as {@link #begin} without a shade, and held to the bottom of the screen: {@code under} is how far from it, or less than 0 for the middle. */
    void under(UiPainter painter, float width, float height, float pixel, int wide, int high, int under, float mouseX, float mouseY) {
        place(painter, width, height, pixel, wide, high, mouseX, mouseY);
        if (under >= 0) top = Math.round(height - (high + under) * scale);
    }

    /** {@code pixel} is how many pixels of the screen each one of Minecraft takes, and {@code wide} and {@code high} the size of the window. */
    void begin(UiPainter painter, float width, float height, float pixel, int wide, int high, float mouseX, float mouseY) {
        place(painter, width, height, pixel, wide, high, mouseX, mouseY);
        painter.gradient(0, 0, width, height, 0xC0101010, 0xD0101010);
    }

    private void place(UiPainter painter, float width, float height, float pixel, int wide, int high, float mouseX, float mouseY) {
        this.painter = painter;
        this.width = width;
        this.height = height;
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        this.wide = wide;
        this.high = high;
        scale = pixel;
        left = Math.round((width - wide * scale) / 2);
        top = Math.round((height - high * scale) / 2);
        painter.pixel(Math.max(1, (int) pixel));
        hots.clear();
    }

    /** The window shows something else, and what could be pressed is not there. */
    void forget() {
        hots.clear();
    }

    Area area(float x, float y, float w, float h) {
        return new Area(left + x * scale, top + y * scale, w * scale, h * scale);
    }

    void window(float x, float y, float w, float h) {
        Area area = area(x, y, w, h);
        Skin.window(painter, area.x, area.y, area.width, area.height, scale);
    }

    /** A box pressed into the window, such as the one of the figure of the player. */
    void sunken(float x, float y, float w, float h) {
        rect(x, y, w, h, GuiColors.WHITE);
        rect(x, y, w - 1, h - 1, GuiColors.SLOT_EDGE);
        rect(x + 1, y + 1, w - 2, h - 2, GuiColors.SLOT);
    }

    void field(float x, float y, float w, float h) {
        Area area = area(x, y, w, h);
        Skin.field(painter, area.x, area.y, area.width, area.height, scale, true);
    }

    void rect(float x, float y, float w, float h, int color) {
        Area area = area(x, y, w, h);
        painter.rect(area.x, area.y, area.width, area.height, 0, color);
    }

    /** {@code look} is a picture of Minecraft. Without it nothing is drawn. */
    void picture(String look, float x, float y, float w, float h) {
        Area area = area(x, y, w, h);
        Skin.draw(painter, look, area.x, area.y, area.width, area.height);
    }

    /** The window with all that Minecraft painted in it, or an empty one without its picture. */
    void container(String look, float w, float h) {
        if (painter.has(look)) picture(look, 0, 0, w, h);
        else window(0, 0, w, h);
    }

    /** A wide button with nothing written on it. Returns whether the pointer is on it. */
    boolean row(String label, float x, float y, float w, float h, boolean chosen, Runnable action) {
        boolean over = hot(label, x, y, w, h, "click", action);
        Skin.button(painter, left + x * scale, top + y * scale, w * scale, h * scale, scale, true, over || chosen);
        return over;
    }

    void item(Ware ware, int many, float x, float y) {
        item(painter, ware, many, left + x * scale, top + y * scale, scale);
    }

    void icon(Goods goods, float x, float y) {
        Area area = area(x, y, 16, 16);
        painter.image(ItemTexts.icon(goods), area.x, area.y, area.width, area.height, GuiColors.WHITE);
    }

    /** {@code align}: 0 start, 1 centre, 2 end. */
    void text(String text, float x, float y, float w, float h, int color, int align) {
        Area area = area(x, y, w, h);
        painter.text(text, area.x, area.y, area.width, area.height, TEXT * scale, color, false, align, 1);
    }

    /**
     * The small button of the book of recipes, with an item instead of the book. {@code label} is its name for {@link #hots}, in any language.
     * Returns whether the pointer is on it.
     */
    boolean button(String label, Goods sign, float x, float y, Runnable action) {
        boolean over = hot(label, x, y, 20, 18, "click", action);
        String look = "gui:widget/button" + (over ? "_highlighted" : "");
        if (painter.has(look)) picture(look, x, y, 20, 18);
        else Skin.button(painter, left + x * scale, top + y * scale, 20 * scale, 18 * scale, scale, true, over);
        icon(sign, x + 2, y + 1);
        return over;
    }

    /** The cross that closes a window. */
    void close(float x, float y, Runnable action) {
        boolean over = hot("Close", x, y, 14, 14, "click", action);
        String look = "gui:widget/cross_button";
        if (painter.has(look)) picture(over ? look + "_highlighted" : look, x, y, 14, 14);
        else text("x", x, y, 14, 14, GuiColors.LABEL, 1);
    }

    /** Whether a place of the screen is on the window. */
    boolean inside(float x, float y) {
        return new Area(left, top, wide * scale, high * scale).contains(x, y);
    }

    /** From where the pointer is to the corner of the window, in pixels of Minecraft. */
    float down(float y) {
        return (y - top) / scale;
    }

    /** Whether the pointer is there, for what is not clicked. */
    boolean over(float x, float y, float w, float h) {
        return area(x, y, w, h).contains(mouseX, mouseY);
    }

    /** Something to click that is drawn apart. Returns whether the pointer is on it. */
    boolean hot(String label, float x, float y, float w, float h, String sound, Runnable action) {
        Area area = area(x, y, w, h);
        hots.add(new Hot(label, area, sound, action, null, null, false, false));
        return area.contains(mouseX, mouseY);
    }

    /** What the mouse drags, such as the handle of a list. */
    void drag(String label, float x, float y, float w, float h, Runnable action) {
        hots.add(new Hot(label, area(x, y, w, h), "", action, null, null, false, true));
    }

    /** From now on {@link #listed} is only pressed in this part of the window. */
    void view(float y, float h) {
        viewTop = y;
        viewHigh = h;
    }

    /** One of a list, which may be out of sight. {@code slide} may be null. Returns whether the pointer is on it. */
    boolean listed(String label, float x, float y, float w, float h, String sound, Runnable action, IntConsumer slide, Runnable show) {
        float from = Math.max(y, viewTop), to = Math.min(y + h, viewTop + viewHigh);
        // Half of a button is not enough to go there without a mouse.
        boolean whole = from <= y + 0.5f && to >= y + h - 0.5f, seen = to > from;
        Area area = area(x, y, w, h), part = seen ? area(x, from, w, to - from) : area;
        hots.add(new Hot(label, whole || !seen ? area : part, sound, action, slide, show, !whole, false));
        return seen && part.contains(mouseX, mouseY);
    }

    /** A button with nothing written on it, which is noted apart. */
    void plain(float x, float y, float w, float h, boolean can, boolean over) {
        Skin.button(painter, left + x * scale, top + y * scale, w * scale, h * scale, scale, can, over);
    }

    void slider(float x, float y, float w, float h, float value, boolean over) {
        Skin.slider(painter, left + x * scale, top + y * scale, w * scale, h * scale, scale, value, over);
    }

    /** A slot that never has anything. */
    void empty(float x, float y) {
        Area area = area(x, y, SLOT, SLOT);
        Skin.slot(painter, area.x, area.y, area.width);
    }

    /** Returns whether the pointer is on it. {@code empty} is what Minecraft shows in it while it has nothing, or null. */
    /** Where a window of Minecraft has a slot and this game has none. */
    void gone(float x, float y) {
        rect(x, y, SLOT, SLOT, GuiColors.WINDOW);
    }

    boolean slot(String label, Goods goods, int many, String empty, float x, float y, Runnable action) {
        return slot(label, Ware.of(goods), many, empty, x, y, action);
    }

    boolean slot(String label, Ware ware, int many, String empty, float x, float y, Runnable action) {
        boolean over = hot(label, x, y, SLOT, SLOT, "", action);
        Area area = area(x, y, SLOT, SLOT);
        Skin.slot(painter, area.x, area.y, area.width);
        boolean lit = over && painter.has("gui:container/slot_highlight_back");
        if (lit) picture("gui:container/slot_highlight_back", x - 3, y - 3, SLOT + 6, SLOT + 6);
        if (ware != null) item(painter, ware, many, area.x + scale, area.y + scale, scale);
        else if (empty != null) picture(empty, x + 1, y + 1, 16, 16);
        if (lit) picture("gui:container/slot_highlight_front", x - 3, y - 3, SLOT + 6, SLOT + 6);
        else if (over) rect(x + 1, y + 1, 16, 16, GuiColors.TOUCHED);
        return over;
    }

    /** An item with how many there are, as in any slot of Minecraft. {@code pixel} is the size of each of its 16 pixels. */
    static void item(UiPainter painter, Ware ware, int many, float x, float y, float pixel) {
        painter.image(ItemTexts.icon(ware), x, y, 16 * pixel, 16 * pixel, GuiColors.WHITE);
        if (many > 1) painter.text("" + many, x - pixel, y + 9 * pixel, 18 * pixel, 8 * pixel, TEXT * pixel, GuiColors.WHITE, false, 2, 0);
    }

    /** Something that lasts on the player, with its name and its time. */
    void effect(Status status, String name, String time, float x, float y, float w) {
        if (painter.has("gui:container/inventory/effect_background")) picture("gui:container/inventory/effect_background", x, y, w, 32);
        else window(x, y, w, 32);
        StatusBar.icon(painter, status, left + (x + 7) * scale, top + (y + 7) * scale, scale, 255);
        text(name, x + 28, y + 7, w - 32, 8, GuiColors.WHITE, 0);
        text(time, x + 28, y + 17, w - 32, 8, GuiColors.GRAY, 0);
    }

    /** The letters of these windows. */
    float letters() {
        return TEXT * scale;
    }

    /** How wide a text is, in pixels of Minecraft. */
    float wide(String text) {
        return painter.textWidth(text, letters(), false) / scale;
    }

    List<String> wrap(String text, float w) {
        return Skin.wrap(painter, text, letters(), w * scale);
    }

    /** Until {@link #unclip} nothing is seen outside of this. */
    void clip(float x, float y, float w, float h) {
        Area area = area(x, y, w, h);
        painter.clip(area.x, area.y, area.width, area.height);
    }

    void unclip() {
        painter.unclip();
    }

    boolean has(String look) {
        return painter.has(look);
    }

    /** What is being moved, on the pointer. */
    void carried(Ware ware, int many) {
        item(painter, ware, many, mouseX - 8 * scale, mouseY - 8 * scale, scale);
    }

    void scroller(float x, float y, float w, float h, float from, float size) {
        Area area = area(x, y, w, h);
        // The one of the creative inventory, which always has the same size.
        String handle = "gui:container/creative_inventory/scroller" + (size >= 1 ? "_disabled" : "");
        if (!painter.has(handle)) {
            Skin.scroller(painter, area.x, area.y, area.width, area.height, from, Math.min(1, size));
            return;
        }
        sunken(x, y, w, h);
        picture(handle, x + 1, y + 1 + (size >= 1 ? 0 : Math.round((h - 17) * from / (1 - size))), 12, 15);
    }

    /** The one of the lists: {@code from} and {@code size} are the part on the screen. */
    void scroll(float x, float y, float w, float h, float from, float size) {
        Area area = area(x, y, w, h);
        Skin.scroller(painter, area.x, area.y, area.width, area.height, from, size);
    }

    /** All about an item, next to the pointer. */
    void tooltip(ItemTexts texts, Goods goods, String last) {
        tooltip(texts, Ware.of(goods), last);
    }

    /** What it carries goes just under its name, as in Minecraft. */
    void tooltip(ItemTexts texts, Ware ware, String last) {
        Goods goods = ware.goods();
        List<Line> lines = new ArrayList<>();
        lines.add(new Line(texts.name(ware), GuiColors.rarity(ware.rarity())));
        lines.addAll(texts.carries(ware));
        // What its author says of it.
        if (goods.own != null && !goods.own.text.isEmpty()) lines.add(new Line(texts.says(goods), GuiColors.WHITE));
        lines.add(new Line(texts.does(ware), GuiColors.GRAY));
        for (String number : texts.numbers(ware)) lines.add(new Line(number, goods.use == Goods.Use.WEAR ? GuiColors.BLUE : GuiColors.DARK_GREEN));
        if (last != null) lines.add(new Line(last, GuiColors.GOLD));
        // Several items of Minecraft have the same name, such as the discs.
        lines.add(new Line(goods.id, GuiColors.DARK_GRAY));
        tooltip(lines);
    }

    void tooltip(String text) {
        tooltip(List.of(new Line(text, GuiColors.WHITE)));
    }

    void tooltip(List<Line> lines) {
        Skin.tooltip(painter, lines, mouseX, mouseY, width, height, scale);
    }

    /** Returns false when there was nothing there. */
    boolean click(float x, float y) {
        for (int i = hots.size() - 1; i >= 0; i--) {
            Hot hot = hots.get(i);
            // What is out of sight is under something else.
            if (!hot.area.contains(x, y) || hot.show != null && !inView(y)) continue;
            if (!hot.sound.isEmpty()) sounds.accept(hot.sound);
            hot.action.run();
            return true;
        }
        return false;
    }

    private boolean inView(float y) {
        float at = down(y);
        return at >= viewTop && at < viewTop + viewHigh;
    }

    /** What the last picture had to click. */
    List<Hot> hots() {
        return List.copyOf(hots);
    }
}
