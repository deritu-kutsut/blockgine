package dev.deritu.crystaldepths;

import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.Skin;
import dev.deritu.blockgine.ui.UiPainter;
import java.util.ArrayDeque;
import java.util.Queue;
import java.util.function.Consumer;

/** Says for a moment which items are new in the collection, one after another. */
final class Newcomers {
    private static final float SECONDS = 3, HURRY = 1.2f, SLIDE = 0.3f;

    private record News(Goods goods, int count, int of) {}

    private final Queue<News> waiting = new ArrayDeque<>();
    private final ItemTexts texts;
    private final Language language;
    private final Consumer<String> sounds;
    private float shown;

    Newcomers(ItemTexts texts, Language language, Consumer<String> sounds) {
        this.texts = texts;
        this.language = language;
        this.sounds = sounds;
    }

    void clear() {
        waiting.clear();
        shown = 0;
    }

    /** Whether there is one on the screen, which the next ones go under. */
    boolean busy() {
        return !waiting.isEmpty();
    }

    void add(Goods goods, int count, int of) {
        waiting.add(new News(goods, count, of));
    }

    void update(float seconds) {
        if (waiting.isEmpty()) return;
        if (shown == 0) sounds.accept("toast in");
        shown += seconds;
        // The chest gives several at once.
        if (shown < (waiting.size() > 1 ? HURRY : SECONDS)) return;
        waiting.remove();
        shown = 0;
        if (waiting.isEmpty()) sounds.accept("toast out");
    }

    /** In the corner where Minecraft tells an advancement, with its size, or wider for a long name. It comes from the side and goes back there. */
    void draw(UiPainter painter, float width, float pixel) {
        News news = waiting.peek();
        if (news == null) return;
        String title = language.tr("New item  {0} / {1}", news.count, news.of), name = texts.name(news.goods);
        float end = waiting.size() > 1 ? HURRY : SECONDS, out = 1 - Math.clamp(Math.min(shown, end - shown) / SLIDE, 0, 1);
        float h = 32 * pixel, w = Math.max(160 * pixel, 35 * pixel + (float) Math.ceil(Math.max(painter.textWidth(title, 10 * pixel, false), painter.textWidth(name, 10 * pixel, false)))), x = Math.round(width - w * (1 - out * out)), y = 0;
        if (!Skin.draw(painter, "gui:toast/advancement", x, y, w, h)) Skin.framed(painter, x, y, w, h, pixel, GuiColors.DARK_GRAY, GuiColors.POPUP);
        painter.image(ItemTexts.icon(news.goods), x + 8 * pixel, y + 8 * pixel, 16 * pixel, 16 * pixel, GuiColors.WHITE);
        painter.text(title, x + 30 * pixel, y + 7 * pixel, w - 35 * pixel, 8 * pixel, 10 * pixel, GuiColors.YELLOW, false, 0, 0);
        painter.text(name, x + 30 * pixel, y + 18 * pixel, w - 35 * pixel, 8 * pixel, 10 * pixel, GuiColors.rarity(news.goods.rarity), false, 0, 0);
    }
}
