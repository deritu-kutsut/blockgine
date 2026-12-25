package dev.deritu.blockgine.editor;

import java.util.ArrayDeque;

/** A text of several lines while somebody writes it: where the cursor is, what is chosen, and the steps back. It knows nothing of the screen. */
final class TextArea {
    private static final int MAX_STEPS = 200;
    /** What the tabulator writes, and what a line gets after one that opens something. */
    private static final String TAB = "  ";

    private record Step(String text, int cursor, int anchor) {}

    private final int limit;
    private String text = "";
    /** The cursor, and the other end of what is chosen. They are the same when nothing is. */
    private int cursor, anchor;
    /** The column where going up and down began, or -1. */
    private int column = -1;
    private final ArrayDeque<Step> back = new ArrayDeque<>(), ahead = new ArrayDeque<>();
    /** Where the letters that are being written go on, or -1. They are one step together. */
    private int writing = -1;

    TextArea(String text, int limit) {
        this.limit = limit;
        this.text = clean(text);
        if (this.text.length() > limit) this.text = this.text.substring(0, limit);
    }

    /** Lines end in one letter, and nothing is there that cannot be seen. */
    static String clean(String text) {
        return text.replace("\r\n", "\n").replace('\r', '\n').replace("\t", TAB).replaceAll("[\\p{Cntrl}&&[^\n]]|\u00A7", "");
    }

    String text() {
        return text;
    }

    int cursor() {
        return cursor;
    }

    int from() {
        return Math.min(cursor, anchor);
    }

    int to() {
        return Math.max(cursor, anchor);
    }

    String chosen() {
        return text.substring(from(), to());
    }

    String[] lines() {
        return text.split("\n", -1);
    }

    /** The line of a place, from 0. */
    int line(int at) {
        int line = 0;
        for (int i = 0; i < at; i++) if (text.charAt(i) == '\n') line++;
        return line;
    }

    /** Where a line begins. Those that are not there count as the closest one. */
    int start(int line) {
        int at = 0;
        for (int i = 0; i < line; i++) {
            int next = text.indexOf('\n', at);
            if (next < 0) break;
            at = next + 1;
        }
        return at;
    }

    private int end(int at) {
        int end = text.indexOf('\n', at);
        return end < 0 ? text.length() : end;
    }

    private int begin(int at) {
        return text.lastIndexOf('\n', at - 1) + 1;
    }

    // ---- The cursor ----

    void place(int at, boolean choose) {
        cursor = Math.clamp(at, 0, text.length());
        // Never between the two halves of a letter.
        if (cursor > 0 && cursor < text.length() && Character.isLowSurrogate(text.charAt(cursor)) && Character.isHighSurrogate(text.charAt(cursor - 1))) cursor--;
        if (!choose) anchor = cursor;
        column = writing = -1;
    }

    void left(boolean word, boolean choose) {
        if (!choose && cursor != anchor && !word) place(from(), false);
        else place(before(word), choose);
    }

    void right(boolean word, boolean choose) {
        if (!choose && cursor != anchor && !word) place(to(), false);
        else place(after(word), choose);
    }

    private int before(boolean word) {
        if (cursor == 0) return 0;
        int at = text.offsetByCodePoints(cursor, -1);
        if (!word) return at;
        while (at > 0 && Character.isWhitespace(text.charAt(at))) at--;
        boolean letters = letter(at);
        while (at > 0 && letter(at - 1) == letters && !Character.isWhitespace(text.charAt(at - 1))) at--;
        return at;
    }

    private int after(boolean word) {
        if (cursor == text.length()) return cursor;
        int at = text.offsetByCodePoints(cursor, 1);
        if (!word) return at;
        boolean letters = letter(cursor);
        if (!Character.isWhitespace(text.charAt(cursor))) while (at < text.length() && letter(at) == letters && !Character.isWhitespace(text.charAt(at))) at++;
        while (at < text.length() && Character.isWhitespace(text.charAt(at))) at++;
        return at;
    }

    private boolean letter(int at) {
        return Character.isLetterOrDigit(text.charAt(at)) || text.charAt(at) == '_';
    }

    void vertical(int lines, boolean choose) {
        int line = line(cursor), wanted = column < 0 ? cursor - begin(cursor) : column, to = Math.clamp(line + lines, 0, line(text.length()));
        int start = start(to);
        // Past the first or the last line it goes to the end of it.
        if (line + lines < 0) place(0, choose);
        else if (line + lines > to) place(text.length(), choose);
        else place(Math.min(start + wanted, end(start)), choose);
        column = wanted;
    }

    /** First to where the letters of the line begin, and then to the line itself. */
    void home(boolean all, boolean choose) {
        int begin = begin(cursor), letters = begin;
        while (letters < text.length() && text.charAt(letters) == ' ') letters++;
        place(all ? 0 : cursor == letters ? begin : letters, choose);
    }

    void end(boolean all, boolean choose) {
        place(all ? text.length() : end(cursor), choose);
    }

    void all() {
        place(0, false);
        place(text.length(), true);
    }

    void word() {
        if (text.isEmpty()) return;
        int from = Math.min(cursor, text.length() - 1), to = from;
        if (!letter(from)) return;
        while (from > 0 && letter(from - 1)) from--;
        while (to < text.length() && letter(to)) to++;
        place(from, false);
        place(to, true);
    }

    // ---- Changes ----

    private void remember() {
        back.push(new Step(text, cursor, anchor));
        if (back.size() > MAX_STEPS) back.removeLast();
        ahead.clear();
    }

    /** Puts something in the place of what is chosen. False when it does not fit. */
    boolean insert(String added) {
        String clean = clean(added);
        int from = from(), to = to();
        if (text.length() - (to - from) + clean.length() > limit) return false;
        if (clean.isEmpty() && from == to) return true;
        boolean goesOn = clean.length() == 1 && !clean.isBlank() && writing == from && from == to;
        if (!goesOn) remember();
        text = text.substring(0, from) + clean + text.substring(to);
        place(from + clean.length(), false);
        if (clean.length() == 1) writing = cursor;
        return true;
    }

    /** A new line, as far to the right as this one, or a step more after one that opens something. */
    boolean enter() {
        String line = text.substring(begin(from()), from()), first = line.strip().split("[ (]", 2)[0];
        int spaces = 0;
        while (spaces < line.length() && line.charAt(spaces) == ' ') spaces++;
        boolean opens = java.util.Set.of("on", "every", "function", "if", "else", "while", "for").contains(first);
        return insert("\n" + " ".repeat(spaces) + (opens ? TAB : ""));
    }

    void erase(boolean ahead, boolean word) {
        if (cursor == anchor) {
            // At the beginning of a line a whole step of its spaces goes at once.
            int begin = begin(cursor), in = cursor - begin;
            if (!ahead && !word && in >= 2 && in % 2 == 0 && text.substring(begin, cursor).isBlank()) anchor = cursor - 2;
            else anchor = ahead ? after(word) : before(word);
        }
        if (cursor != anchor) insert("");
    }

    /** Moves the chosen lines a step to the right, or to the left. Without several of them it only writes the spaces. */
    boolean tab(boolean left) {
        if (!left && chosen().indexOf('\n') < 0) return insert(TAB);
        int first = line(from()), last = line(to()), from = start(first), to = end(Math.max(from, to() > from() && to() == start(last) ? to() - 1 : to()));
        String moved = left ? text.substring(from, to).replaceAll("(?m)^ {1,2}", "") : TAB + text.substring(from, to).replace("\n", "\n" + TAB);
        if (moved.length() == to - from) return true;
        if (text.length() - (to - from) + moved.length() > limit) return false;
        remember();
        text = text.substring(0, from) + moved + text.substring(to);
        if (first == last) {
            place(from + moved.length(), false);
        } else {
            place(from, false);
            place(from + moved.length(), true);
        }
        return true;
    }

    boolean undo() {
        return travel(back, ahead);
    }

    boolean redo() {
        return travel(ahead, back);
    }

    private boolean travel(ArrayDeque<Step> from, ArrayDeque<Step> to) {
        if (from.isEmpty()) return false;
        to.push(new Step(text, cursor, anchor));
        Step step = from.pop();
        text = step.text;
        place(step.anchor, false);
        place(step.cursor, true);
        return true;
    }
}
