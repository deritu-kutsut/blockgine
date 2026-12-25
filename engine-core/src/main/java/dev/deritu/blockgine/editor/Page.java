package dev.deritu.blockgine.editor;

import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.Skin;
import dev.deritu.blockgine.ui.UiPainter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/** What takes the place of the scene in the editor: a list on the left, a drawing that moves in the middle, and the values of what is chosen on the right. */
abstract class Page {
    /** In thirds of a pixel of Minecraft, as the other panels. */
    static final float TEXT = 30, ROW = 36, PAD = 9, GAP = 6, WORDS = 30;

    final EditorView view;
    /** Where the drawing is, and how far the values were moved. */
    float moveX, moveY;
    private float scroll, most;
    // The panel of the values, while it is drawn.
    private UiPainter painter;
    private float x, y, w, start, limit;

    Page(EditorView view) {
        this.view = view;
    }

    /** False when an undo or somebody took it away. */
    abstract boolean there();

    abstract void draw(UiPainter painter, float bar, float side);

    /** Returns false for the keys that are of the editor. */
    abstract boolean key(String key, boolean control);

    boolean key(String key, boolean control, boolean shift) {
        return key(key, control);
    }

    /** Whether it is about something of the whole game, in a scene of its own that the editor has open meanwhile. */
    boolean apart() {
        return false;
    }

    /** What the signals call what it changes, when {@link #apart}. */
    String document() {
        return "";
    }

    /** Writes it, when {@link #apart}. Returns false when it failed already. */
    boolean save() {
        return false;
    }

    /** The left button on the middle of the page. Returns false to move the drawing. */
    boolean press(boolean shift) {
        return false;
    }

    /** The pointer moved. */
    void drag() {}

    void release() {}

    /** Whether something is being dragged, and no key may change it now. */
    boolean dragging() {
        return false;
    }

    /** The wheel over the middle. Returns false to move the drawing. */
    boolean wheel(float amount) {
        return false;
    }

    /** Files dropped on the window. */
    boolean drop(List<java.nio.file.Path> files) {
        return false;
    }

    /** What one of the choices of a value is called, and its picture, or null for what the game says. */
    String name(String choice) {
        return null;
    }

    String picture(String choice) {
        return null;
    }

    void pan(float dx, float dy) {
        moveX += dx;
        moveY += dy;
    }

    void scroll(float amount) {
        scroll = Math.clamp(scroll - amount * 3 * (ROW + GAP) * view.unit(), 0, most);
    }

    void toTheTop() {
        scroll = most = 0;
    }

    void change(Runnable change) {
        view.editor().change(change);
    }

    // ---- The values ----

    void values(UiPainter painter, String title, float x, float top, float w, float bottom) {
        this.painter = painter;
        this.x = x;
        this.w = w;
        float unit = view.unit();
        view.heading(painter, fit(painter, title, w), x, top, w);
        start = top + (ROW + GAP) * unit;
        limit = bottom - GAP * unit;
        // What is chosen now may be shorter.
        scroll = Math.clamp(scroll, 0, most);
        y = start - scroll;
    }

    void end() {
        most = Math.max(0, y + scroll - limit);
        view.offer(painter, x, w, ROW * view.unit());
    }

    void value(EditorView.Property property) {
        y = view.rows(painter, List.of(property), x, y, w, ROW * view.unit(), GAP * view.unit(), start, limit);
    }

    void text(String key, String label, int most, Supplier<String> get, Consumer<String> set) {
        choice(key, label, most, List.of(), get, set);
    }

    void choice(String key, String label, int most, List<String> choices, Supplier<String> get, Consumer<String> set) {
        value(new EditorView.Property(key, label, get, text -> {
            set.accept(CutsceneView.cut(text, most));
            return true;
        }, 0, choices));
    }

    void signal(String key, Signals.Way way, int most, Supplier<String> get, Consumer<String> set) {
        signal(key, "Signal", way, most, get, set);
    }

    /** A signal of the level or of the game, or a new one. */
    void signal(String key, String label, Signals.Way way, int most, Supplier<String> get, Consumer<String> set) {
        value(view.signal(key, label, way, get, text -> set.accept(CutsceneView.cut(text, most))));
    }

    /** Some that are known, and any other that is written. {@code unknown} is said under one that is not among them. */
    void known(String key, String label, int most, List<String> choices, String unknown, Supplier<String> get, Consumer<String> set) {
        value(new EditorView.Property(key, label, get, text -> {
            set.accept(CutsceneView.cut(text, most));
            return true;
        }, 0, choices, true));
        String now = get.get().strip();
        if (!now.isEmpty() && !now.startsWith("#") && choices.stream().noneMatch(now::equalsIgnoreCase)) note(view.tr(unknown), GuiColors.YELLOW);
    }

    void number(String key, String label, int least, int most, Supplier<Integer> get, Consumer<Integer> set) {
        value(EditorView.number(key, label, () -> (float) get.get(), v -> set.accept(Math.clamp(Math.round(v), least, most)), 1));
    }

    void yes(String key, String label, Supplier<Boolean> get, Consumer<Boolean> set) {
        value(new EditorView.Property(key, label, () -> "" + get.get(), text -> {
            set.accept(text.equals("true"));
            return true;
        }, -1));
    }

    /** What {@link #pick} offers, which is in the language of the author already. */
    final java.util.Set<String> ready = new java.util.HashSet<>();

    /** One of a few things, which are offered with their names. */
    void pick(String key, String label, String[] names, int now, IntConsumer set) {
        List<String> all = Arrays.stream(names).map(name -> view.tr(name)).toList();
        ready.addAll(all);
        value(new EditorView.Property(key, label, () -> all.get(now), text -> {
            int index = all.indexOf(text);
            if (index < 0) return false;
            if (index != now) set.accept(index);
            return true;
        }, 0, all, true));
    }

    /** The head of a part, with a button to take it away when {@code remove} is not null. {@code named} is for that button. */
    void part(String shown, String named, Runnable remove) {
        float unit = view.unit(), row = ROW * unit;
        if (EditorView.inside(y, row, start, limit)) {
            painter.rect(x, y, w, view.edge(), 0, GuiColors.DARK_GRAY);
            painter.text(shown, x, y + GAP * unit, w - row, row, TEXT * unit, GuiColors.YELLOW, false, 0, 1);
            if (remove != null) view.cross(painter, named, x + w - row, y + GAP * unit, row, row - GAP * unit, remove);
        }
        y += row + 2 * GAP * unit;
    }

    void button(String label, Runnable action) {
        float unit = view.unit(), row = ROW * unit;
        if (EditorView.inside(y, row, start, limit)) view.button(painter, label, x, y, w, row, false, action);
        y += row + GAP * unit;
    }

    void note(String text, int color) {
        float unit = view.unit(), line = WORDS * unit;
        for (String part : Skin.wrap(painter, text, TEXT * unit, w)) {
            if (EditorView.inside(y, line, start, limit)) painter.text(part, x, y, w, line, TEXT * unit, color, false, 0, 1);
            y += line;
        }
        y += GAP * unit;
    }

    /** A note that does something when it is pressed. */
    void link(String label, String text, int color, Runnable action) {
        float unit = view.unit(), line = WORDS * unit;
        List<String> lines = Skin.wrap(painter, text, TEXT * unit, w - 6 * unit);
        float top = Math.max(start, y), bottom = Math.min(limit, y + lines.size() * line);
        if (bottom > top) {
            if (view.pointed(x, top, w, bottom - top)) Skin.framed(painter, x, top, w, bottom - top, view.edge(), GuiColors.DARK_GRAY, GuiColors.BLACK);
            view.hot(label, x, top, w, bottom - top, action);
        }
        for (String part : lines) {
            if (EditorView.inside(y, line, start, limit)) painter.text(part, x + 3 * unit, y, w - 6 * unit, line, TEXT * unit, color, false, 0, 1);
            y += line;
        }
        y += GAP * unit;
    }

    /** Two buttons, one next to the other. */
    void buttons(String one, Runnable does, String other, Runnable doesOther) {
        float unit = view.unit(), row = ROW * unit, half = (w - GAP * unit) / 2;
        if (EditorView.inside(y, row, start, limit)) {
            view.button(painter, one, x, y, half, row, false, does);
            view.button(painter, other, x + half + GAP * unit, y, half, row, false, doesOther);
        }
        y += row + GAP * unit;
    }

    // ---- Tools ----

    /** The list on the left under {@code y}. */
    void list(UiPainter painter, float x, float y, float w, float bottom, List<String> labels, List<String> shown, int chosen, IntConsumer choose) {
        float unit = view.unit(), row = ROW * unit;
        int rows = Math.max(1, (int) ((bottom - y - GAP * unit) / row)), all = shown.size(), first = view.scrolled(all, rows, row);
        for (int i = first; i < Math.min(all, first + rows); i++) {
            int index = i;
            view.line(painter, labels.get(i), fit(painter, shown.get(i), w - 12 * unit), x, y + (i - first) * row, w, row, 0, i == chosen, () -> choose.accept(index));
        }
        view.bar(painter, x + w + PAD * unit - 6 * unit, y, rows * row, first, rows, all);
    }

    /** The bottom of the page: what the keys do, or what the editor has to say. */
    void hint(UiPainter painter, String hint, float x, float w) {
        float unit = view.unit(), line = WORDS * unit;
        boolean told = view.told();
        List<String> lines = Skin.wrap(painter, told ? view.message() : hint, TEXT * unit, w - 12 * unit);
        float top = view.height() - lines.size() * line - 3 * unit;
        painter.rect(x, top, w, view.height() - top, 0, GuiColors.SHADE);
        for (int i = 0; i < lines.size(); i++) painter.text(lines.get(i), x + 6 * unit, top + 3 * unit + i * line, w - 12 * unit, line, TEXT * unit, told ? GuiColors.YELLOW : GuiColors.GRAY, false, 1, 0);
    }

    /** At most so many lines, and the last one says that there is more. */
    List<String> lines(UiPainter painter, String text, float width, int most) {
        List<String> lines = new ArrayList<>(Skin.wrap(painter, text, TEXT * view.unit(), width));
        if (lines.size() <= most) return lines;
        lines = lines.subList(0, most);
        lines.set(most - 1, fit(painter, lines.get(most - 1) + "\u2026", width));
        return lines;
    }

    /** The beginning of a text that is too long. */
    String fit(UiPainter painter, String text, float width) {
        float size = TEXT * view.unit();
        if (painter.textWidth(text, size, false) <= width) return text;
        int end = text.length();
        while (end > 1 && painter.textWidth(text.substring(0, end) + "\u2026", size, false) > width) end = text.offsetByCodePoints(end, -1);
        return text.substring(0, end).stripTrailing() + "\u2026";
    }

    static <T> void swap(List<T> list, int one, int other) {
        if (one < 0 || other < 0 || one >= list.size() || other >= list.size()) return;
        T held = list.get(one);
        list.set(one, list.get(other));
        list.set(other, held);
    }
}
