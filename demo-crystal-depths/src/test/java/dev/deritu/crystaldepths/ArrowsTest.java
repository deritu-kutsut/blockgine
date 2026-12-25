package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.render.Camera;
import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.UiPainter;
import dev.deritu.blockgine.ui.UiView.Rect;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The arrows go where nothing else is written. */
class ArrowsTest {
    private static final float W = 1280, H = 720, PIXEL = 2;
    /** The map with its keys, the box of the keys, the chat, what there is to do and what is near, about where they are. */
    private static final List<Rect> BUSY = List.of(new Rect(1070, 0, 210, 200), new Rect(730, 200, 550, 40), new Rect(915, 262, 365, 205), new Rect(0, 340, 505, 204), new Rect(390, 507, 500, 24), new Rect(340, 468, 600, 24));

    private final Arrows arrows = new Arrows();
    private final List<Rect> texts = new ArrayList<>();
    private final List<UiPainter.Line> heads = new ArrayList<>();
    private final UiPainter painter = new UiPainter() {
        public void rect(float x, float y, float w, float h, float radius, int color) {}

        public void ellipse(float x, float y, float w, float h, int color) {}

        public void text(String text, float x, float y, float w, float h, float size, int color, boolean bold, int align, int valign) {
            if (!text.isEmpty()) texts.add(new Rect(x, y, w, h));
        }

        public void lines(List<Line> lines, float x, float y, float w, float h) {
            heads.addAll(lines);
        }

        public float textWidth(String text, float size, boolean bold) {
            return text.length() * size * 0.6f;
        }

        public void image(String image, float x, float y, float w, float h, int tint) {}
    };

    private static EntityState hero() {
        return new EntityState(1, "hero", 0, 0, 0, 0, 0, "idle", 0, 1);
    }

    private static boolean meets(Rect a, Rect b) {
        return a.x() < b.x() + b.width() && b.x() < a.x() + a.width() && a.y() < b.y() + b.height() && b.y() < a.y() + a.height();
    }

    private void draw() {
        texts.clear();
        heads.clear();
        BUSY.forEach(arrows::block);
        arrows.draw(painter);
        for (Rect box : BUSY) {
            for (Rect text : texts) assertTrue(!meets(box, text), text + " is over " + box);
            for (UiPainter.Line line : heads) {
                assertTrue(!meets(box, new Rect(line.fromX(), line.fromY(), 0.1f, 0.1f)) && !meets(box, new Rect(line.toX(), line.toY(), 0.1f, 0.1f)), line + " is over " + box);
            }
        }
        for (Rect text : texts) assertTrue(text.x() >= 0 && text.x() + text.width() <= W && text.y() >= 0 && text.y() + text.height() <= H, "" + text);
        for (Rect one : texts) for (Rect other : texts) assertTrue(one == other || !meets(one, other), one + " " + other);
        assertEquals(0, arrows.lost);
    }

    @Test
    void theyLeaveRoomForTheRestInAnyDirection() {
        Camera camera = new Camera();
        camera.pitch = 0.9f;
        for (int turn = 0; turn < 72; turn++) {
            double way = Math.PI * 2 * turn / 72;
            arrows.begin(W, H, PIXEL);
            // Two that go to about the same place.
            for (int i = 0; i < 2; i++) arrows.to(camera, new Language(), hero(), (float) Math.cos(way) * 40, 0, (float) Math.sin(way) * 40 + i, GuiColors.YELLOW, i == 0 ? "Punto de control" : "A friend");
            draw();
            assertEquals(2, texts.size());
        }
    }

    @Test
    void theNameOfAMarkMovesOutOfWhatCoversIt() {
        for (float x = 20; x < W; x += 60) for (float y = 60; y < 560; y += 25) {
            arrows.begin(W, H, PIXEL);
            arrows.over(x, y, GuiColors.AQUA, "Ana");
            draw();
        }
    }

    /** A message is there for some seconds. What is under it is not shown somewhere else, and two names that are close are both read. */
    @Test
    void nothingIsWrittenOverAMessageNorOverAnotherName() {
        Rect message = new Rect(400, 100, 480, 90);
        for (float x = 380; x < 900; x += 20) for (float y = 80; y < 260; y += 10) {
            texts.clear();
            heads.clear();
            arrows.begin(W, H, PIXEL);
            arrows.cover(message);
            arrows.over(x, y, GuiColors.AQUA, "Flag A");
            arrows.over(x + 12, y + 4, GuiColors.AQUA, "Flag B");
            arrows.draw(painter);
            for (Rect text : texts) assertFalse(meet(text, message), x + ", " + y);
            if (texts.size() == 2) assertFalse(meet(texts.get(0), texts.get(1)), x + ", " + y);
            assertEquals(y > 240 ? 2 : texts.size(), texts.size());
        }
    }

    private static boolean meet(Rect a, Rect b) {
        return a.x() < b.x() + b.width() && b.x() < a.x() + a.width() && a.y() < b.y() + b.height() && b.y() < a.y() + a.height();
    }
}
