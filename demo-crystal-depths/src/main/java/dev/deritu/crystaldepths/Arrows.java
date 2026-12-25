package dev.deritu.crystaldepths;

import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.render.Camera;
import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.UiPainter;
import dev.deritu.blockgine.ui.UiView;
import java.util.ArrayList;
import java.util.List;
import org.joml.Vector3f;

/** The arrows over the world: to what is out of the screen, and over what is on it. They wait until the rest of the interface is drawn, and then go where nothing else is written. */
final class Arrows {
    /** The room that the head of one takes to each side, and from it to the middle of its text, in pixels. */
    private static final float HEAD = 8, TEXT = 16;

    /** {@code far} is how many pixels of the screen it is from the middle to the edge, or 0 for one that is over its place. */
    private record Arrow(float x, float y, float dx, float dy, float far, int color, String text) {}

    private final List<Arrow> arrows = new ArrayList<>();
    private final List<UiView.Rect> taken = new ArrayList<>();
    /** Those of the ones that are over their place. */
    private final List<UiView.Rect> names = new ArrayList<>();
    private final List<UiPainter.Line> lines = new ArrayList<>();
    private static final int[] ROWS = {0, -9, -18, 18, 27, 36};
    private UiView.Rect cover;
    private float width, height, pixel;
    /** How many had no place of their own the last time, for tests. */
    int lost;

    void begin(float width, float height, float pixel) {
        this.width = width;
        this.height = height;
        this.pixel = pixel;
        arrows.clear();
        taken.clear();
        cover = null;
    }

    /** A message is in front of that part of the world for some seconds: what is over a place there waits, and does not go where it is not. */
    void cover(UiView.Rect box) {
        cover = box;
    }

    /** Something is written there. Null is nothing. */
    void block(UiView.Rect box) {
        if (box != null) taken.add(box);
    }

    /** At the edge of the screen, towards something that is out of it, with how far it is. */
    void to(Camera camera, Language language, EntityState me, float x, float y, float z, int color, String name) {
        float ax = x - me.x(), az = z - me.z(), sin = (float) Math.sin(camera.yaw), cos = (float) Math.cos(camera.yaw);
        // From the side what is over the hero is up, and what is far behind him hardly counts.
        boolean beside = camera.pitch == Angle.SIDE.pitch;
        float away = beside ? (float) Math.hypot(ax, y - me.y()) : (float) Math.hypot(ax, az);
        if (away < 0.01f) return;
        // The same turn as the keys, back.
        float dx = (ax * cos - az * sin) / away, dy = beside ? (me.y() - y) / away : (ax * sin + az * cos) / away;
        float halfX = width / 2 - 14 * pixel, up = height / 2 - 40 * pixel, down = height / 2 - 76 * pixel;
        float far = Math.min(Math.abs(dx) < 1e-3f ? Float.MAX_VALUE : halfX / Math.abs(dx), Math.abs(dy) < 1e-3f ? Float.MAX_VALUE : (dy < 0 ? up : down) / Math.abs(dy));
        arrows.add(new Arrow(width / 2, height / 2, dx, dy, far, color, language.tr("{0}  {1} m", name, Math.round(away))));
    }

    /** Over a place of the screen, with a name that may be empty. */
    void over(float x, float y, int color, String name) {
        arrows.add(new Arrow(x, y, 0, 1, 0, color, name));
    }

    /** The same over a place of the world. False when it is not seen. */
    boolean over(Camera camera, Vector3f at, int color) {
        Vector3f screen = camera.project(at, width, height);
        if (!Company.seen(screen, width, height)) return false;
        over(screen.x, screen.y, color, "");
        return true;
    }

    void draw(UiPainter painter) {
        lines.clear();
        names.clear();
        lost = 0;
        // First those that are over their place, because the others can go somewhere else.
        for (Arrow arrow : arrows) if (arrow.far == 0) draw(painter, arrow);
        taken.addAll(names);
        block(cover);
        for (Arrow arrow : arrows) if (arrow.far != 0) draw(painter, arrow);
        painter.lines(lines, 0, 0, width, height);
    }

    private void draw(UiPainter painter, Arrow arrow) {
        float w = arrow.text.isEmpty() ? 0 : painter.textWidth(arrow.text, 10 * pixel, false), x = arrow.x + arrow.dx * arrow.far, y = arrow.y + arrow.dy * arrow.far, dx = arrow.dx, dy = arrow.dy;
        if (arrow.far == 0 && covered(x, y, dx, dy, w)) return;
        if (arrow.far > 0 && !free(x, y, dx, dy, w)) {
            // Towards the middle until there is room, straight or a bit to a side.
            search:
            for (float part = 1; part > 0.1f; part -= 0.03f) for (int i = 0; i < 9; i++) {
                float side = (i + 1) / 2 * (i % 2 == 0 ? 1 : -1) * TEXT * pixel, px = arrow.x + dx * arrow.far * part - dy * side, py = arrow.y + dy * arrow.far * part + dx * side;
                if (!inside(px, py) || !free(px, py, dx, dy, w)) continue;
                x = px;
                y = py;
                break search;
            }
        }
        if (!free(x, y, dx, dy, w)) {
            // As near as there is room, and it still shows where.
            search:
            for (float away = TEXT / 2 * pixel; away < width; away += TEXT / 2 * pixel) for (int i = 0; i < 16; i++) {
                float ax = (float) Math.cos(Math.PI * i / 8), ay = (float) Math.sin(Math.PI * i / 8), px = arrow.x + dx * arrow.far + ax * away, py = arrow.y + dy * arrow.far + ay * away, toX = arrow.far > 0 ? dx : -ax, toY = arrow.far > 0 ? dy : -ay;
                if (!inside(px, py) || !free(px, py, toX, toY, w)) continue;
                x = px;
                y = py;
                dx = toX;
                dy = toY;
                break search;
            }
        }
        if (arrow.far == 0 && covered(x, y, dx, dy, w)) return;
        if (!free(x, y, dx, dy, w)) lost++;
        tip(lines, x, y, dx, dy, pixel, arrow.color);
        float tx = textX(x, dx, w), ty = textY(y, dy);
        // Where another name is, higher, or under the arrow.
        if (arrow.far == 0 && w > 0) for (int row : ROWS) {
            if (clashes(tx, ty + row * pixel, w)) continue;
            ty += row * pixel;
            break;
        }
        if (w > 0) painter.text(arrow.text, tx, ty, w, 8 * pixel, 10 * pixel, arrow.color, false, 0, 0);
        // The next ones go somewhere else. One that is over its place may be close to another, which is where they are.
        if (arrow.far > 0) {
            taken.add(new UiView.Rect(headAt(x, dx, pixel), headAt(y, dy, pixel), 2 * HEAD * pixel, 2 * HEAD * pixel));
            taken.add(new UiView.Rect(tx, ty, w, 8 * pixel));
        } else if (w > 0) names.add(new UiView.Rect(tx, ty, w, 8 * pixel));
    }

    private float textX(float x, float dx, float w) {
        return Math.clamp(x - dx * TEXT * pixel - (dx > 0.5f ? w : dx < -0.5f ? 0 : w / 2), 2 * pixel, Math.max(2 * pixel, width - w - 2 * pixel));
    }

    private float textY(float y, float dy) {
        return y - dy * TEXT * pixel - 4 * pixel;
    }

    /** Far enough from the edges for its head and its text. */
    private boolean inside(float x, float y) {
        float room = (HEAD + TEXT) * pixel;
        return x > room / 2 && x < width - room / 2 && y > room && y < height - room;
    }

    private static float headAt(float x, float dx, float pixel) {
        return x - (dx * 0.6f + 1) * HEAD * pixel;
    }

    /** Whether nothing is under the head or the text of one that points from there. */
    private boolean free(float x, float y, float dx, float dy, float w) {
        float tx = textX(x, dx, w), ty = textY(y, dy), hx = headAt(x, dx, pixel), hy = headAt(y, dy, pixel), side = 2 * HEAD * pixel;
        for (int i = 0; i < taken.size(); i++) if (meets(taken.get(i), hx, hy, side, side) || w > 0 && meets(taken.get(i), tx, ty, w, 8 * pixel)) return false;
        return true;
    }

    private boolean covered(float x, float y, float dx, float dy, float w) {
        return cover != null && (meets(cover, headAt(x, dx, pixel), headAt(y, dy, pixel), 2 * HEAD * pixel, 2 * HEAD * pixel) || w > 0 && meets(cover, textX(x, dx, w), textY(y, dy), w, 8 * pixel));
    }

    private boolean clashes(float x, float y, float w) {
        for (UiView.Rect name : names) if (meets(name, x, y, w, 8 * pixel)) return true;
        return cover != null && meets(cover, x, y, w, 8 * pixel);
    }

    private static boolean meets(UiView.Rect box, float x, float y, float w, float h) {
        return box.x() < x + w && x < box.x() + box.width() && box.y() < y + h && y < box.y() + box.height();
    }

    /** The head of an arrow that points to {@code x, y}, over a darker one. */
    private static void tip(List<UiPainter.Line> lines, float x, float y, float dx, float dy, float pixel, int color) {
        for (int i = 0; i < 2; i++) {
            float thick = (i == 0 ? 5 : 3) * pixel, size = (i == 0 ? 8 : 7) * pixel;
            int paint = i == 0 ? GuiColors.alpha(GuiColors.BLACK, color >>> 24) : color;
            lines.add(new UiPainter.Line(x + (dx - dy) * -size * 0.7f, y + (dy + dx) * -size * 0.7f, x, y, thick, paint));
            lines.add(new UiPainter.Line(x, y, x + (dx + dy) * -size * 0.7f, y + (dy - dx) * -size * 0.7f, thick, paint));
        }
    }
}
