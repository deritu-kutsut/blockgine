package dev.deritu.crystaldepths;

import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.logic.Tasks;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.UiPainter;
import dev.deritu.blockgine.ui.Skin;
import dev.deritu.blockgine.ui.UiView;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** The tasks of the team that began, and what the corner of the screen says of the one that this player follows. */
final class TaskWindow {
    private static final int WIDTH = 296, HEIGHT = 190, PAD = 7, LIST = 104, ROW = 20, TOP = 20, SEEN = (HEIGHT - TOP - PAD) / ROW, RIGHT = PAD + LIST + 14 + 6, WIDE = WIDTH - RIGHT - PAD, LINE = 9;
    /** Of what is seen while playing. */
    private static final int CORNER = 116;
    private static final int CORNER_LINES = 5;

    final Board board = new Board();
    private final Language language;
    private final ItemTexts texts;
    private final Supplier<Map<String, Float>> stats;
    private final Runnable close;
    Supplier<Scene> level = () -> null;
    private Scene from;
    private List<Tasks.Task> tasks = List.of();
    private String[] steps = {}, counts = {};
    /** Its place in the level, or -1 for the newest one. */
    private int followed = -1, newest = -1, first;
    private float wheel, written;
    private int writtenFor = -1, writtenAt;
    private String title = "";
    private List<String> corner = List.of();
    /** Where the corner ends, which is the side of the window or that of the box with the keys. */
    float right;
    private String cornerText, spoken;

    TaskWindow(ItemTexts texts, Language language, Supplier<Map<String, Float>> stats, Runnable close) {
        this.texts = texts;
        this.language = language;
        this.stats = stats;
        this.close = close;
    }

    void begin() {
        from = null;
        tasks = List.of();
        followed = newest = -1;
        cornerText = null;
    }

    void open() {
        first = 0;
        List<Integer> begun = begun();
        int at = begun.indexOf(chosen());
        show(at);
    }

    private void know() {
        Scene now = level.get();
        if (now == null || now == from) return;
        from = now;
        tasks = Story.tasks(now);
        steps = new String[tasks.size()];
        counts = new String[tasks.size()];
        for (int i = 0; i < steps.length; i++) {
            steps[i] = "task" + i;
            counts[i] = "taskCount" + i;
        }
    }

    /** As in the rules: 0 when it did not begin, and -1 when it is done. */
    private int step(int index) {
        int step = stats.get().getOrDefault(steps[index], 0f).intValue();
        return step > tasks.get(index).steps.size() ? 0 : step;
    }

    private int count(int index) {
        return stats.get().getOrDefault(counts[index], 0f).intValue();
    }

    /** Those to do first, and then those that are done. */
    private List<Integer> begun() {
        know();
        List<Integer> all = new ArrayList<>();
        for (int i = 0; i < tasks.size(); i++) if (step(i) > 0) all.add(i);
        for (int i = 0; i < tasks.size(); i++) if (step(i) < 0) all.add(i);
        return all;
    }

    /** The one that the corner follows, or -1: what the player chose, until there is a newer one. */
    int chosen() {
        know();
        int now = stats.get().getOrDefault("taskNow", -1f).intValue();
        if (now != newest) {
            newest = now;
            followed = -1;
        }
        int wanted = followed >= 0 && followed < tasks.size() && step(followed) != 0 ? followed : now;
        return wanted < 0 || wanted >= tasks.size() || step(wanted) == 0 ? -1 : wanted;
    }

    /** What the messages say of one. */
    String title(int index) {
        know();
        return index < 0 || index >= tasks.size() ? "" : called(tasks.get(index));
    }

    private String called(Tasks.Task task) {
        return language.tr(task.title.isBlank() ? task.name : task.title);
    }

    private String words(int index, int step) {
        Tasks.Step what = tasks.get(index).steps.get(step - 1);
        return (what.text.isBlank() ? language.tr(tasks.get(index).text) : language.tr(what.text)) + (what.kind.count() && what.count > 1 ? "  " + (step == step(index) ? count(index) : step(index) < 0 || step < step(index) ? what.count : 0) + "/" + what.count : "");
    }

    private void show(int row) {
        if (row >= 0) first = Math.clamp(first, row - SEEN + 1, row);
        first = Math.clamp(first, 0, Math.max(0, begun().size() - SEEN));
    }

    void scroll(float amount) {
        wheel += amount;
        int whole = (int) wheel;
        wheel -= whole;
        first -= whole;
        show(-1);
    }

    void draw(UiPainter painter, float width, float height, float pixel, float x, float y) {
        board.begin(painter, width, height, pixel, WIDTH, HEIGHT, x, y);
        board.window(0, 0, WIDTH, HEIGHT);
        board.text(language.tr("Tasks"), PAD + 1, 6, 200, 8, GuiColors.LABEL, 0);
        List<Integer> begun = begun();
        show(-1);
        board.sunken(PAD, TOP, LIST, SEEN * ROW + 2);
        int chosen = chosen();
        board.view(TOP + 1, SEEN * ROW);
        for (int row = 0; row < begun.size(); row++) {
            int index = begun.get(row), place = row;
            float at = TOP + 1 + (row - first) * ROW;
            boolean over = board.listed("Task " + index, PAD + 1, at, LIST - 2, ROW, "click", () -> followed = index, null, () -> show(place));
            if (row < first || row >= first + SEEN) continue;
            board.plain(PAD + 1, at, LIST - 2, ROW, true, over || index == chosen);
            boolean done = step(index) < 0;
            if (done) board.picture("gui:icon/checkmark", PAD + 4, at + 6, 9, 8);
            board.text(cut(called(tasks.get(index)), LIST - (done ? 22 : 10)), PAD + (done ? 16 : 5), at, LIST - (done ? 20 : 8), ROW, done ? GuiColors.GRAY : index == chosen ? GuiColors.YELLOW : GuiColors.WHITE, 0);
        }
        board.scroll(PAD + LIST + 2, TOP, 8, SEEN * ROW + 2, begun.isEmpty() ? 0 : (float) first / begun.size(), begun.isEmpty() ? 1 : Math.min(1, (float) SEEN / begun.size()));
        board.close(WIDTH - 20, 4, close);
        if (chosen < 0) {
            int at = TOP + 4;
            for (String line : board.wrap(language.tr(begun.isEmpty() ? "Nobody asked for anything yet" : "All the tasks are done"), WIDE)) {
                board.text(line, RIGHT, at, WIDE, 8, GuiColors.LABEL, 0);
                at += LINE;
            }
            return;
        }
        Tasks.Task task = tasks.get(chosen);
        float at = TOP + 2;
        board.clip(RIGHT - 2, TOP, WIDE + 4, HEIGHT - TOP - PAD);
        painter.shadow(false);
        for (String line : board.wrap(called(task), WIDE)) {
            board.text(line, RIGHT, at, WIDE, 8, GuiColors.DARK_BLUE, 0);
            at += LINE;
        }
        painter.shadow(true);
        at += 2;
        if (!task.text.isBlank()) for (String line : board.wrap(language.tr(task.text), WIDE)) {
            board.text(line, RIGHT, at, WIDE, 8, GuiColors.LABEL, 0);
            at += LINE;
        }
        at += 4;
        int step = step(chosen);
        // What comes after the one of now is a surprise. When there is a lot, the last ones matter.
        int last = step < 0 ? task.steps.size() : step;
        List<String[]> rows = new ArrayList<>();
        for (int i = 1; i <= last; i++) {
            if (task.steps.get(i - 1).text.isBlank() && (!task.text.isBlank() || words(chosen, i).isBlank())) continue;
            List<String> lines = board.wrap(words(chosen, i), WIDE - 12);
            for (int k = 0; k < lines.size(); k++) rows.add(new String[] {lines.get(k), i == step ? "now" : "done", k == 0 ? "first" : ""});
        }
        boolean pays = task.coins > 0 || CrystalDepthsGame.item(task.item, texts.items) != null;
        int fits = Math.max(1, (int) ((HEIGHT - PAD - at - (pays ? 32 : 0)) / LINE));
        for (String[] row : rows.subList(Math.max(0, rows.size() - fits), rows.size())) {
            boolean now = row[1].equals("now");
            if (!row[2].isEmpty() && !now) board.picture("gui:icon/checkmark", RIGHT, at, 9, 8);
            if (!row[2].isEmpty() && now) board.text(">", RIGHT + 2, at, 8, 8, GuiColors.LABEL, 0);
            board.text(row[0], RIGHT + 12, at, WIDE - 12, 8, now ? GuiColors.LABEL : GuiColors.DARK_GRAY, 0);
            at += LINE;
        }
        board.unclip();
        if (!pays) return;
        float low = HEIGHT - PAD - 18;
        board.text(language.tr("Reward"), RIGHT, low - 10, WIDE, 8, GuiColors.LABEL, 0);
        float to = RIGHT;
        if (task.coins > 0) {
            String coins = "" + task.coins;
            board.item(Ware.of(texts.rules.coin()), 1, to, low);
            board.text(coins, to + 18, low, 50, 16, GuiColors.LABEL, 0);
            to += 24 + board.wide(coins);
        }
        Ware ware = CrystalDepthsGame.item(task.item, texts.items);
        if (ware == null) return;
        board.item(ware, task.count, to, low);
        board.text(cut(texts.name(ware), RIGHT + WIDE - to - 20), to + 19, low, RIGHT + WIDE - to - 19, 16, GuiColors.LABEL, 0);
        if (board.over(to, low, 18, 18)) board.tooltip(texts, ware, "");
    }

    private String cut(String text, float wide) {
        if (board.wide(text) <= wide) return text;
        String cut = text;
        while (!cut.isEmpty() && board.wide(cut + "...") > wide) cut = cut.substring(0, cut.offsetByCodePoints(cut.length(), -1));
        return cut.strip() + "...";
    }

    /** What there is to do, at the right side of the screen under {@code top}. {@code letters} is the size of a pixel of its letters. {@code beside} is the box with the keys, or null: when they would touch it goes at its left. Returns where it ends. */
    float corner(UiPainter painter, float width, float top, float pixel, float letters, UiView.Rect beside) {
        right = width;
        int index = chosen();
        if (index < 0 || step(index) <= 0) return top;
        // Only when something changed, or each frame would put the same texts together again.
        if (cornerText == null || !language.code().equals(spoken) || index != writtenFor || written != step(index) * 10_000f + count(index) || writtenAt != Math.round(letters * 16)) {
            writtenFor = index;
            written = step(index) * 10_000f + count(index);
            writtenAt = Math.round(letters * 16);
            spoken = language.code();
            List<String> name = Skin.wrap(painter, called(tasks.get(index)), Board.TEXT * letters, CORNER * letters - 6 * letters);
            title = name.size() > 1 ? name.getFirst() + "..." : name.getFirst();
            cornerText = words(index, step(index));
            corner = Skin.wrap(painter, cornerText, Board.TEXT * letters, CORNER * letters);
            if (corner.size() > CORNER_LINES) {
                List<String> first = new ArrayList<>(corner.subList(0, CORNER_LINES));
                String last = first.getLast();
                // The dots need their own place, or the line is wider than its box and starts to slide.
                while (!last.isEmpty() && painter.textWidth(last + "...", Board.TEXT * letters, false) > CORNER * letters) last = last.substring(0, last.offsetByCodePoints(last.length(), -1));
                first.set(CORNER_LINES - 1, last.strip() + "...");
                corner = first;
            }
        }
        // The two lines are those of the keys that go under it.
        if (beside != null && top + (10 + 9 * corner.size() + 20) * letters + 3 * pixel > beside.y()) right = beside.x();
        float wide = CORNER * letters, x = right - 4 * pixel - wide, at = top;
        painter.text(title, x, at, wide, 8 * letters, Board.TEXT * letters, GuiColors.YELLOW, false, 2, 1);
        at += 10 * letters;
        for (String line : corner) {
            painter.text(line, x, at, wide, 8 * letters, Board.TEXT * letters, GuiColors.WHITE, false, 2, 1);
            at += 9 * letters;
        }
        return at + 3 * pixel;
    }

    /** Whether the team has or had one. */
    boolean any() {
        know();
        for (int i = 0; i < tasks.size(); i++) if (step(i) != 0) return true;
        return false;
    }
}
