package dev.deritu.crystaldepths;

import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.Skin;
import dev.deritu.blockgine.ui.UiPainter;
import java.util.ArrayDeque;
import java.util.Queue;
import java.util.function.Consumer;

/** Tells each new advancement for a moment, one after another, as Minecraft does. */
final class FeatToast {
    private static final float SECONDS = 5, HURRY = 2, SLIDE = 0.3f;
    /** In pixels of Minecraft. Only a long name makes one wider. */
    private static final int HIGH = 32, WIDE = 160, WIDEST = 220, TEXT = 30;
    private static final int MOST = 40;

    private record News(Feat.Frame frame, Goods item, String title) {}

    private final Queue<News> waiting = new ArrayDeque<>();
    private final Language language;
    private final Consumer<String> sounds;
    private float shown;

    FeatToast(Language language, Consumer<String> sounds) {
        this.language = language;
        this.sounds = sounds;
    }

    void clear() {
        waiting.clear();
        shown = 0;
    }

    /** Whether this game tells nobody. */
    boolean off;

    void add(Feat.Frame frame, Goods item, String title) {
        if (!off && waiting.size() < MOST) waiting.add(new News(frame, item, title));
    }

    /** What is on the screen, or empty. */
    String title() {
        return waiting.isEmpty() ? "" : waiting.peek().title;
    }

    private float seconds() {
        return waiting.size() > 1 ? HURRY : SECONDS;
    }

    void update(float seconds) {
        if (waiting.isEmpty()) return;
        // The one of a challenge is also the one of the victory.
        if (shown == 0) sounds.accept(waiting.peek().frame == Feat.Frame.CHALLENGE ? "victory" : "toast in");
        shown += seconds;
        if (shown < seconds()) return;
        waiting.remove();
        shown = 0;
        if (waiting.isEmpty()) sounds.accept("toast out");
    }

    private String kind(Feat.Frame frame) {
        return switch (frame) {
            case TASK -> language.tr("New advancement");
            case GOAL -> language.tr("Goal reached");
            case CHALLENGE -> language.tr("Challenge complete");
        };
    }

    /** At the right of the screen. {@code row} is how many others are over it. */
    void draw(UiPainter painter, float width, int row, float pixel) {
        News news = waiting.peek();
        if (news == null) return;
        String kind = kind(news.frame), title = language.tr(news.title);
        float out = 1 - Math.clamp(Math.min(shown, seconds() - shown) / SLIDE, 0, 1), letters = 10 * pixel;
        float text = (float) Math.ceil(Math.max(painter.textWidth(kind, letters, false), painter.textWidth(title, letters, false)) / pixel);
        float w = Math.clamp(TEXT + 5 + text, WIDE, WIDEST) * pixel, h = HIGH * pixel, x = Math.round(width - w * (1 - out * out)), y = row * h;
        if (!Skin.draw(painter, "gui:toast/advancement", x, y, w, h)) Skin.framed(painter, x, y, w, h, pixel, GuiColors.DARK_GRAY, GuiColors.POPUP);
        if (news.item != null) painter.image(ItemTexts.icon(news.item), x + 8 * pixel, y + 8 * pixel, 16 * pixel, 16 * pixel, GuiColors.WHITE);
        float left = x + TEXT * pixel, wide = w - (TEXT + 5) * pixel;
        painter.text(kind, left, y + 7 * pixel, wide, 8 * pixel, letters, news.frame == Feat.Frame.CHALLENGE ? GuiColors.LIGHT_PURPLE : GuiColors.YELLOW, false, 0, 0);
        painter.text(title, left, y + 18 * pixel, wide, 8 * pixel, letters, GuiColors.WHITE, false, 0, 0);
    }
}
