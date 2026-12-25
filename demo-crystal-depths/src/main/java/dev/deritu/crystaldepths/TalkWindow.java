package dev.deritu.crystaldepths;

import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.logic.Talker;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.UiPainter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** Who talks, what they say and what can be answered. The server says where the conversation is, see {@link Story}, and the words are in the level. */
final class TalkWindow {
    private static final int WIDTH = 256, PAD = 7, FACE = 40, LINE = 9, ANSWER = 18, STEP = ANSWER + 2;
    /** From the bottom of the screen: over the hotbar, when there is room. */
    private static final int UNDER = 46;
    private static final float PATIENCE = 1.5f;

    /** Draws the model of somebody of the level in a box of the screen. Returns false when it cannot. */
    interface Face {
        boolean draw(UiPainter painter, int entity, float x, float y, float width, float height);
    }

    final Board board = new Board();
    private final ClientBag bag;
    private final Language language;
    private final Supplier<Map<String, Float>> stats;
    /** Both are of the match. */
    Supplier<Scene> level = () -> null;
    Face face = (painter, entity, x, y, width, height) -> false;
    /** The turn that was answered, so that nothing is sent twice while the answer travels, or -1. */
    private int answered = -1;
    private float asked;
    private final List<Integer> offered = new ArrayList<>();
    private String said, name;
    private float room;
    private List<String> lines = List.of();

    TalkWindow(ClientBag bag, Language language, Supplier<Map<String, Float>> stats) {
        this.bag = bag;
        this.language = language;
        this.stats = stats;
    }

    private int stat(String name) {
        return stats.get().getOrDefault(name, 0f).intValue();
    }

    private Talker who() {
        Scene now = level.get();
        Entity entity = now == null ? null : now.entity(stat("talk"));
        return entity == null ? null : entity.get(Talker.class);
    }

    private Talker.Line line() {
        Talker who = who();
        return who == null ? null : who.line(stat("talkLine"));
    }

    /** Whether the server waits for this player. */
    boolean waits() {
        boolean open = stat("talk") > 0 && line() != null;
        if (!open || answered != stat("talkTurn")) answered = -1;
        return open && answered < 0;
    }

    /** The server may not take an answer, when what it needed is gone meanwhile. Then the player can choose again. */
    void update(float seconds) {
        asked += seconds;
        if (asked > PATIENCE) answered = -1;
    }

    void begin() {
        answered = -1;
        said = null;
    }

    /** Stays on the screen until the news of the next line come. */
    boolean on() {
        return stat("talk") > 0 && line() != null;
    }

    private void answer(int index) {
        if (!waits()) return;
        answered = stat("talkTurn");
        asked = 0;
        bag.answer(index, answered);
    }

    /** Ends it, whatever was asked. */
    void leave() {
        answer(Story.LEAVE);
    }

    /** The only thing that can be done, for a key that means going on. With more to choose from it does nothing. */
    void goOn() {
        if (offered.size() > 1) return;
        board.sounds.accept("click");
        answer(offered.isEmpty() ? Story.LEAVE : offered.getFirst());
    }

    /** The answer number {@code place} of those on the screen, from 0. */
    boolean choose(int place) {
        if (place >= Math.max(1, offered.size())) return false;
        board.sounds.accept("click");
        answer(offered.isEmpty() ? Story.LEAVE : offered.get(place));
        return true;
    }

    void draw(UiPainter painter, float width, float height, float pixel, float x, float y) {
        Talker who = who();
        Talker.Line line = line();
        if (line == null) {
            board.forget();
            return;
        }
        offered.clear();
        int offers = stat("talkOffers");
        for (int i = 0; i < line.answers.size(); i++) if ((offers & 1 << i) != 0) offered.add(i);
        int texts = PAD + FACE + PAD, wide = WIDTH - texts - PAD, rows = Math.max(1, offered.size());
        String now = language.tr(line.text), called = language.tr(who.called());
        if (!now.equals(said) || !called.equals(name) || room != pixel) {
            // The letters are of the window, so it has to know how large it is before anything is measured.
            board.under(painter, width, height, pixel, WIDTH, 100, UNDER, x, y);
            said = now;
            name = called;
            room = pixel;
            lines = board.wrap(now, wide);
        }
        int words = Math.max(FACE, 11 + lines.size() * LINE), high = PAD + words + 5 + rows * STEP + PAD - 2;
        int free = (int) (height / pixel) - high;
        board.under(painter, width, height, pixel, WIDTH, high, Math.clamp(free - 2, 0, UNDER), x, y);
        board.window(0, 0, WIDTH, high);
        board.sunken(PAD, PAD, FACE, FACE);
        board.rect(PAD + 1, PAD + 1, FACE - 2, FACE - 2, GuiColors.BLACK);
        String picture = who.picture.strip();
        if (picture.isEmpty()) {
            Board.Area box = board.area(PAD + 1, PAD + 1, FACE - 2, FACE - 2);
            if (!face.draw(painter, who.entity().id(), box.x(), box.y(), box.width(), box.height())) board.icon(Goods.of("name_tag"), PAD + FACE / 2f - 8, PAD + FACE / 2f - 8);
        } else {
            Board.Area box = board.area(PAD + 4, PAD + 4, FACE - 8, FACE - 8);
            painter.image("item:" + picture, box.x(), box.y(), box.width(), box.height(), GuiColors.WHITE);
        }
        painter.shadow(false);
        board.text(called, texts, PAD, wide, 8, GuiColors.DARK_BLUE, 0);
        painter.shadow(true);
        for (int i = 0; i < lines.size(); i++) board.text(lines.get(i), texts, PAD + 11 + i * LINE, wide, 8, GuiColors.LABEL, 0);
        boolean sent = answered >= 0;
        for (int i = 0; i < rows; i++) {
            float at = PAD + words + 5 + i * STEP;
            int index = offered.isEmpty() ? Story.LEAVE : offered.get(i);
            String text = offered.isEmpty() ? "" : line.answers.get(index).text;
            boolean ends = offered.isEmpty() || line.answers.get(index).to == 0;
            String label = language.tr(text.isBlank() ? ends ? "Goodbye" : "Go on" : text);
            boolean over = board.hot("Answer " + (i + 1), PAD, at, WIDTH - 2 * PAD, ANSWER, "click", () -> answer(index));
            board.plain(PAD, at, WIDTH - 2 * PAD, ANSWER, !sent, over);
            board.text((i + 1) + ".", PAD + 6, at, 12, ANSWER, GuiColors.GRAY, 0);
            board.text(fit(label, WIDTH - 2 * PAD - 26), PAD + 18, at, WIDTH - 2 * PAD - 24, ANSWER, over ? GuiColors.YELLOW : GuiColors.WHITE, 0);
        }
    }

    /** The painter would make the letters of a longer one smaller. */
    private String fit(String text, float wide) {
        if (board.wide(text) <= wide) return text;
        String cut = text;
        while (!cut.isEmpty() && board.wide(cut + "...") > wide) cut = cut.substring(0, cut.offsetByCodePoints(cut.length(), -1));
        return cut.strip() + "...";
    }
}
