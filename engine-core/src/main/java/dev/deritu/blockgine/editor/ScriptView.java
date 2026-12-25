package dev.deritu.blockgine.editor;

import dev.deritu.blockgine.logic.Script;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.script.Program;
import dev.deritu.blockgine.script.ScriptException;
import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.Skin;
import dev.deritu.blockgine.ui.UiPainter;
import java.util.List;
import java.util.Set;

/** Where a script is written, over the scene: its lines with their numbers, the cursor, what is chosen, and the first mistake at its line. */
final class ScriptView {
    private static final float TEXT = 30, ROW = 33;
    private static final Set<String> WORDS = Set.of("let", "on", "every", "function", "end", "if", "else", "while", "for", "in", "from", "to", "step", "break", "continue", "return", "wait", "send", "and", "or", "not",
            "true", "false", "nothing", "start", "signal", "seconds", "second");

    /** The entity whose script it is. Its number, because after a step back the entity is another object. */
    final int entity;
    final TextArea area;
    private final EditorView view;
    /** The text for which {@link #mistake} is. */
    private String checked;
    private ScriptException mistake;
    private float x, y, width, height, left, unit = 1, scrollX;
    private int first, rows = 1;
    /** The cursor moved, so it has to be seen. */
    private boolean follow = true;
    private boolean choosing;
    private float pressedAt = -1, pressedX, pressedY;

    ScriptView(EditorView view, int entity, String text) {
        this.view = view;
        this.entity = entity;
        area = new TextArea(text, Program.MAX_SOURCE);
    }

    ScriptException mistake() {
        if (area.text().equals(checked)) return mistake;
        checked = area.text();
        try {
            Program.of(checked);
            mistake = null;
        } catch (ScriptException e) {
            mistake = e;
        }
        return mistake;
    }

    /** Whether the scene does not have it yet. */
    boolean changed(Scene scene) {
        Entity of = scene.entity(entity);
        return of != null && of.get(Script.class) != null && !area.text().equals(of.get(Script.class).text);
    }

    /** Shows a line, from 1. */
    void show(int line) {
        area.place(area.start(line - 1), false);
        follow = true;
    }

    // ---- What the player does ----

    void key(String key, boolean control, boolean shift) {
        follow = true;
        switch (key) {
            case "key.left" -> area.left(control, shift);
            case "key.right" -> area.right(control, shift);
            case "key.up" -> area.vertical(-1, shift);
            case "key.down" -> area.vertical(1, shift);
            case "key.pageup" -> area.vertical(1 - rows, shift);
            case "key.pagedown" -> area.vertical(rows - 1, shift);
            case "key.home" -> area.home(control, shift);
            case "key.end" -> area.end(control, shift);
            case "key.enter" -> fits(area.enter());
            case "key.tab" -> fits(area.tab(shift));
            case "key.backspace" -> area.erase(false, control);
            case "key.delete" -> area.erase(true, control);
            default -> {
                if (control) command(key, shift);
            }
        }
    }

    private void command(String key, boolean shift) {
        switch (key) {
            case "key.a" -> area.all();
            case "key.c", "key.x" -> {
                if (area.chosen().isEmpty()) return;
                view.copied(area.chosen());
                if (key.equals("key.x")) area.insert("");
            }
            case "key.v" -> fits(area.insert(view.copied()));
            case "key.z" -> travel(!shift);
            case "key.y" -> travel(false);
            default -> { }
        }
    }

    void travel(boolean back) {
        follow = true;
        if (!(back ? area.undo() : area.redo())) view.message(view.tr(back ? "Nothing to undo" : "Nothing to redo"));
    }

    void typed(String text) {
        follow = true;
        fits(area.insert(text));
    }

    private void fits(boolean did) {
        if (!did) view.message(view.tr("A script has at most {0} letters", Program.MAX_SOURCE));
    }

    /** Returns false when it was not on the text. */
    boolean press(UiPainter painter, float px, float py, boolean shift, float time) {
        if (painter == null || !(px >= x && px < x + width && py >= y && py < y + height)) return false;
        boolean twice = time - pressedAt < 0.4f && Math.hypot(px - pressedX, py - pressedY) < 6 * unit;
        pressedAt = twice ? -1 : time;
        pressedX = px;
        pressedY = py;
        area.place(at(painter, px, py), shift);
        if (twice) area.word();
        choosing = !twice;
        follow = true;
        return true;
    }

    void drag(UiPainter painter, float px, float py) {
        if (!choosing || painter == null || Math.hypot(px - pressedX, py - pressedY) < 3 * unit) return;
        area.place(at(painter, px, py), true);
        follow = true;
    }

    void release() {
        choosing = false;
    }

    void scroll(float amount) {
        first = Math.max(0, first - Math.round(amount * 3));
    }

    /** The place of the text under a point of the screen. */
    private int at(UiPainter painter, float px, float py) {
        int start = area.start(Math.max(0, first + (int) Math.floor((py - y - 6 * unit) / (ROW * unit))));
        String text = area.text(), line = text.substring(start, text.indexOf('\n', start) < 0 ? text.length() : text.indexOf('\n', start));
        float wanted = px - left + scrollX, before = 0;
        for (int i = 0; i < line.length(); ) {
            int next = line.offsetByCodePoints(i, 1);
            float after = before + width(painter, line.substring(i, next));
            if (wanted < (before + after) / 2) return start + i;
            before = after;
            i = next;
        }
        return start + line.length();
    }

    private float width(UiPainter painter, String text) {
        return text.isEmpty() ? 0 : painter.textWidth(text, TEXT * unit, false);
    }

    // ---- What is seen ----

    void draw(UiPainter painter, float x, float y, float width, float height, float unit, float time, float mouseX, float mouseY) {
        this.unit = unit;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        float row = ROW * unit, edge = view.edge(), pad = 6 * unit;
        Skin.field(painter, x, y, width, height, edge, true);
        String[] lines = area.lines();
        String text = area.text();
        rows = Math.max(1, (int) ((height - 2 * pad) / row));
        float numbers = width(painter, "0".repeat(Math.max(2, ("" + lines.length).length()))) + 2 * pad, room = width - numbers - 3 * pad;
        left = x + numbers + pad;
        int cursorLine = area.line(area.cursor()), start = area.start(cursorLine);
        float cursorX = width(painter, text.substring(start, area.cursor()));
        if (follow) {
            first = Math.clamp(first, Math.max(0, cursorLine - rows + 1), cursorLine);
            scrollX = Math.clamp(scrollX, Math.max(0, cursorX - room + 24 * unit), Math.max(0, cursorX - 24 * unit));
            follow = false;
        }
        first = Math.clamp(first, 0, Math.max(0, lines.length - rows));
        ScriptException wrong = mistake();
        int from = area.start(first);
        painter.clip(x + edge, y + edge, width - 2 * edge, height - 2 * edge);
        painter.rect(x + edge, y + edge, numbers - edge, height - 2 * edge, 0, GuiColors.POPUP);
        for (int i = first; i < Math.min(lines.length, first + rows + 1); i++) {
            float at = y + pad + (i - first) * row;
            boolean bad = wrong != null && wrong.line == i + 1;
            if (bad) painter.rect(x + edge, at, width - 2 * edge, row, 0, GuiColors.alpha(GuiColors.RED, 0x50));
            String number = "" + (i + 1);
            painter.text(number, x + pad, at, numbers - 2 * pad, row, TEXT * unit, bad ? GuiColors.RED : i == cursorLine ? GuiColors.WHITE : GuiColors.GRAY, false, 2, 1);
        }
        painter.unclip();
        painter.clip(left - unit, y + edge, room + pad, height - 2 * edge);
        for (int i = first; i < Math.min(lines.length, first + rows + 1); i++) {
            float at = y + pad + (i - first) * row, origin = left - scrollX;
            String line = lines[i];
            int chosen = Math.max(area.from(), from), until = Math.min(area.to(), from + line.length());
            if (area.from() < area.to() && area.from() <= from + line.length() && area.to() >= from && chosen <= until) {
                float begins = width(painter, line.substring(0, chosen - from)), ends = width(painter, line.substring(0, until - from));
                // The end of a line is chosen too when the next one is.
                if (area.to() > from + line.length()) ends += 12 * unit;
                painter.rect(origin + begins, at, ends - begins, row, 0, GuiColors.BLUE);
            }
            coloured(painter, line, origin, at, row);
            if (i == cursorLine && time % 1 < 0.5f) painter.rect(origin + cursorX - unit, at + 2 * unit, Math.max(1, edge), row - 4 * unit, 0, GuiColors.WHITE);
            from += line.length() + 1;
        }
        painter.unclip();
        if (lines.length > rows) Skin.scroller(painter, x + width - edge - 6 * unit, y + edge, 6 * unit, height - 2 * edge, (float) first / lines.length, (float) rows / lines.length);
    }

    private void coloured(UiPainter painter, String line, float origin, float at, float row) {
        float from = origin;
        // A line may have all the letters of the script, so nothing here looks at it more than once.
        for (int i = 0, next; i < line.length() && from <= x + width; i = next) {
            next = part(line, i);
            String part = line.substring(i, next);
            float begins = from, wide = width(painter, part);
            from += wide;
            if (part.isBlank() || from < x) continue;
            int color = part.startsWith("#") ? GuiColors.GRAY : part.startsWith("\"") ? GuiColors.GREEN : WORDS.contains(part) ? GuiColors.YELLOW
                    : Program.builtin(part) ? GuiColors.AQUA : GuiColors.WHITE;
            // Some more room than it needs, or the painter would make a text that is too long go to and fro.
            painter.text(part, begins, at, wide + 30 * unit, row, TEXT * unit, color, false, 0, 1);
        }
    }

    /** Where the part of a line that begins at a place ends: a text, a remark, a word, or anything else. */
    static int part(String line, int from) {
        char first = line.charAt(from);
        int i = from + 1;
        if (first == '#') return line.length();
        if (first == '"') {
            while (i < line.length() && line.charAt(i) != '"') i += line.charAt(i) == '\\' ? 2 : 1;
            return Math.min(line.length(), i + 1);
        }
        boolean word = letter(first);
        while (i < line.length() && (word ? letter(line.charAt(i)) || Character.isDigit(line.charAt(i)) : !letter(line.charAt(i)) && line.charAt(i) != '"' && line.charAt(i) != '#')) i++;
        return i;
    }

    private static boolean letter(char c) {
        return Character.isLetter(c) || c == '_';
    }

    /** What is wrong, or where the cursor is. */
    List<String> state(UiPainter painter, float room) {
        ScriptException wrong = mistake();
        int line = area.line(area.cursor());
        return Skin.wrap(painter, wrong == null ? view.tr("Line {0}, letter {1}   Nothing wrong in how it is written", line + 1, area.cursor() - area.start(line) + 1)
                : view.tr("Line {0}: {1}", wrong.line, view.tr(wrong.text, wrong.values)), TEXT * unit, room);
    }
}
