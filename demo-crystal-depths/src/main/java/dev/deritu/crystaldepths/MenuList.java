package dev.deritu.crystaldepths;

import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.Skin;
import dev.deritu.blockgine.ui.UiPainter;
import dev.deritu.blockgine.ui.UiView;
import java.util.List;

/** What the menu lets choose, as the list of the worlds of Minecraft: a picture, a name and two lines about each one. */
final class MenuList {
    /** {@code icon} is the name of an item. */
    record Row(String icon, String name, String first, String second) {}

    private static final int WIDTH = 270, ROW = 36, ICON = 32, TOP = 4, SCROLLER = 6;
    private static final int OVER_ICON = 0xA0909090;

    /** How far it is moved, in pixels of Minecraft. */
    private float moved;

    private static float left(UiView.Rect box, float pixel) {
        return Math.round(box.x() + (box.width() - WIDTH * pixel) / 2);
    }

    private static float most(UiView.Rect box, float pixel, int rows) {
        return Math.max(0, rows * ROW + 2 * TOP - box.height() / pixel);
    }

    void scroll(UiView.Rect box, float pixel, int rows, float steps) {
        moved = Math.clamp(moved + steps * ROW / 2, 0, most(box, pixel, rows));
    }

    /** Moves it so that this row is seen whole. */
    void show(UiView.Rect box, float pixel, int rows, int row) {
        float high = box.height() / pixel;
        moved = Math.clamp(Math.clamp(moved, Math.min(row * ROW, (row + 1) * ROW + 2 * TOP - high), row * ROW), 0, most(box, pixel, rows));
    }

    /** The row at this place of the screen, or -1. */
    int at(UiView.Rect box, float pixel, int rows, float x, float y) {
        float left = left(box, pixel);
        if (y < box.y() || y >= box.y() + box.height() || x < left || x >= left + WIDTH * pixel) return -1;
        int row = (int) Math.floor(((y - box.y()) / pixel + moved - TOP) / ROW);
        return row >= 0 && row < rows ? row : -1;
    }

    /** Where a row is now, which may be out of the box. */
    UiView.Rect place(UiView.Rect box, float pixel, int row) {
        return new UiView.Rect(left(box, pixel), box.y() + Math.round(TOP + row * ROW - moved) * pixel, WIDTH * pixel, ROW * pixel);
    }

    static boolean whole(UiView.Rect box, UiView.Rect row) {
        return row.y() >= box.y() && row.y() + row.height() <= box.y() + box.height();
    }

    boolean onPicture(UiView.Rect box, float pixel, float x) {
        return x < left(box, pixel) + (ICON + 2) * pixel;
    }

    /** {@code plays}: a click on the picture of a row does something. */
    void draw(UiPainter painter, UiView.Rect box, float pixel, List<Row> rows, int chosen, boolean plays, float mouseX, float mouseY) {
        float x = box.x(), y = box.y(), width = box.width(), height = box.height(), left = left(box, pixel);
        moved = Math.clamp(moved, 0, most(box, pixel, rows.size()));
        if (!Skin.draw(painter, "gui:inworld_menu_list_background", x, y, width, height)) painter.rect(x, y, width, height, 0, GuiColors.SHADE);
        int over = at(box, pixel, rows.size(), mouseX, mouseY);
        painter.clip(x, y, width, height);
        for (int i = 0; i < rows.size(); i++) {
            float top = y + Math.round((TOP + i * ROW - moved)) * pixel;
            if (top >= y + height || top + ROW * pixel <= y) continue;
            if (i == chosen) Skin.framed(painter, left, top, WIDTH * pixel, ROW * pixel, pixel, GuiColors.WHITE, GuiColors.BLACK);
            Row row = rows.get(i);
            float icon = ICON * pixel, at = left + 2 * pixel, line = top + 2 * pixel, text = at + icon + 3 * pixel, wide = (WIDTH - ICON - 9) * pixel;
            painter.image("item:" + row.icon, at, line, icon, icon, GuiColors.WHITE);
            if (i == over && plays) {
                painter.rect(at, line, icon, icon, 0, OVER_ICON);
                Skin.draw(painter, onPicture(box, pixel, mouseX) ? "gui:world_list/join_highlighted" : "gui:world_list/join", at, line, icon, icon);
            }
            painter.text(row.name, text, line + pixel, wide, 8 * pixel, 10 * pixel, GuiColors.WHITE, false, 0, 0);
            painter.text(row.first, text, line + 12 * pixel, wide, 8 * pixel, 10 * pixel, GuiColors.DETAIL, false, 0, 0);
            painter.text(row.second, text, line + 21 * pixel, wide, 8 * pixel, 10 * pixel, GuiColors.DETAIL, false, 0, 0);
        }
        painter.unclip();
        Skin.draw(painter, "gui:inworld_header_separator", x, y - 2 * pixel, width, 2 * pixel);
        Skin.draw(painter, "gui:inworld_footer_separator", x, y + height, width, 2 * pixel);
        float all = rows.size() * ROW + 2 * TOP, seen = height / pixel;
        if (all > seen) Skin.scroller(painter, left + (WIDTH + 4) * pixel, y, SCROLLER * pixel, height, moved / all, seen / all);
    }
}
