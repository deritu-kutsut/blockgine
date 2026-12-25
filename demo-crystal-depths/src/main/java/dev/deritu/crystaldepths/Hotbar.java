package dev.deritu.crystaldepths;

import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.Skin;
import dev.deritu.blockgine.ui.UiPainter;
import dev.deritu.blockgine.ui.UiView;

/** The slots at hand, over any HUD. A design says where they go with an element called {@link #ELEMENT}, and where the name of the item goes with {@link #NAME}. */
final class Hotbar {
    static final String ELEMENT = "Hotbar", NAME = "Item name";
    /** Of the picture of Minecraft, and from one slot to the next. */
    private static final int WIDTH = 182, HEIGHT = 22, STEP = 20;
    private static final float NAME_SECONDS = 2;
    /** The slot of the other hand, the last one of what is worn. */
    private static final int OFFHAND = Orders.SLOTS - 1;

    private final ClientBag bag;
    private final ItemTexts texts;
    private Ware last;
    private float nameSeconds;

    Hotbar(ClientBag bag, ItemTexts texts) {
        this.bag = bag;
        this.texts = texts;
    }

    /** Without the name of the item, which a window over it would cross. */
    boolean quiet;

    void update(float seconds) {
        nameSeconds -= seconds;
        Ware now = bag.ware(bag.held());
        if (!java.util.Objects.equals(now, last)) nameSeconds = NAME_SECONDS;
        last = now;
    }

    /** The other hand has a slot of its own next to them, but only while it holds something. */
    private void offhand(UiPainter painter, float x, float y, float pixel) {
        Ware ware = bag.ware(OFFHAND);
        if (ware == null || !Skin.draw(painter, "gui:hud/hotbar_offhand_left", x - 29 * pixel, y - pixel, 29 * pixel, 24 * pixel)) return;
        Board.item(painter, ware, bag.many(OFFHAND), x - 26 * pixel, y + 3 * pixel, pixel);
    }

    /** With fewer than nine, the first ones and the edge of the last, as the picture of Minecraft has them. */
    private static boolean slots(UiPainter painter, int hands, float x, float y, float pixel) {
        if (hands == Orders.HANDS) return Skin.draw(painter, "gui:hud/hotbar", x, y, WIDTH * pixel, HEIGHT * pixel);
        if (!painter.has("gui:hud/hotbar")) return false;
        float end = x + (hands * STEP + 1) * pixel, whole = WIDTH * pixel;
        painter.clip(x, y, end - x, HEIGHT * pixel);
        Skin.draw(painter, "gui:hud/hotbar", x, y, whole, HEIGHT * pixel);
        painter.unclip();
        painter.clip(end, y, pixel, HEIGHT * pixel);
        Skin.draw(painter, "gui:hud/hotbar", end + pixel - whole, y, whole, HEIGHT * pixel);
        painter.unclip();
        return true;
    }

    /** Where they go over a design that does not say it: on the panels that those of before had at the bottom. */
    static UiView.Rect place(float width, float height) {
        float scale = Math.min(width / 1920, height / 1080);
        return new UiView.Rect(width / 2 - 348 * scale, height - 310 * scale, 696 * scale, 72 * scale);
    }

    /**
     * {@code box} is null in the designs made before there were items: it goes over the panels that those had at the bottom. {@code name} is
     * where the name of the item goes, or null for just over the slots.
     */
    void draw(UiPainter painter, UiView.Rect box, UiView.Rect name, float width, float height) {
        if (box == null) box = place(width, height);
        float pixel = Math.min(box.width() / WIDTH, box.height() / HEIGHT);
        if (pixel * HEIGHT < 1) return;
        // A box a little under a whole number is one that was rounded.
        if (pixel >= 0.99f) pixel = (float) Math.floor(pixel + 0.01f);
        float x = Math.round(box.x() + (box.width() - WIDTH * pixel) / 2), y = Math.round(box.y() + (box.height() - HEIGHT * pixel) / 2);
        int hands = Math.min(Orders.HANDS, texts.rules.slots);
        if (hands == 0) return;
        x = Math.round(x + (Orders.HANDS - hands) * STEP * pixel / 2);
        boolean drawn = slots(painter, hands, x, y, pixel);
        for (int slot = 0; slot < hands; slot++) {
            float at = x + (slot * STEP + 1) * pixel;
            if (!drawn) Skin.framed(painter, at, y + pixel, STEP * pixel, STEP * pixel, pixel, slot == bag.held() ? GuiColors.WHITE : GuiColors.DARK_GRAY, GuiColors.SLOT);
            else if (slot == bag.held()) Skin.draw(painter, "gui:hud/hotbar_selection", at - 2 * pixel, y - pixel, 24 * pixel, 23 * pixel);
            if (bag.goods(slot) != null) Board.item(painter, bag.ware(slot), bag.many(slot), at + 2 * pixel, y + 3 * pixel, pixel);
        }
        if (drawn) offhand(painter, x, y, pixel);
        if (quiet || last == null || nameSeconds <= 0) return;
        if (name == null) name = new UiView.Rect(box.x(), y - 12 * pixel, box.width(), 10 * pixel);
        painter.text(texts.name(last), name.x(), name.y(), name.width(), name.height(), 10 * pixel, GuiColors.alpha(GuiColors.rarity(last.rarity()), Math.round(255 * Math.min(1, nameSeconds * 2))), false, 1, 1);
    }
}
