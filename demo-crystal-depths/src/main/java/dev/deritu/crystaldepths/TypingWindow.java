package dev.deritu.crystaldepths;

import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.UiPainter;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Letters to choose with a gamepad, for every place where something is written. A real keyboard writes there too. */
final class TypingWindow {
    private static final int KEY = 20, WIDTH = 10 * KEY + 8, HEIGHT = 5 * KEY + 30, UNDER = 10;
    private static final String[] SMALL = {"1234567890", "qwertyuiop", "asdfghjkl-", "zxcvbnm.:/"}, LARGE = {"!?,;'\"()+=", "QWERTYUIOP", "ASDFGHJKL_", "ZXCVBNM@#&"};

    final Board board = new Board();
    private final Language language;
    /** What is in the clipboard, or null. */
    Supplier<String> pasted = () -> null;
    private String text = "";
    private int most;
    private boolean large;
    private Consumer<String> done;

    TypingWindow(Language language) {
        this.language = language;
    }

    /** {@code done} gets what was written. It is not called when the player goes back. */
    void open(String text, int most, Consumer<String> done) {
        this.text = text;
        this.most = most;
        this.done = done;
        large = false;
    }

    boolean isOpen() {
        return done != null;
    }

    void close() {
        done = null;
    }

    void finish() {
        Consumer<String> done = this.done;
        close();
        if (done != null) done.accept(text);
    }

    String text() {
        return text;
    }

    void write(String more) {
        if (text.length() + more.length() <= most) text += more;
        else board.sounds.accept("refuse");
    }

    void erase() {
        if (!text.isEmpty()) text = text.substring(0, text.offsetByCodePoints(text.length(), -1));
    }

    private void paste() {
        String more = pasted.get();
        if (more == null) return;
        // One line, and nothing that cannot be written.
        StringBuilder clean = new StringBuilder();
        more.strip().codePoints().filter(c -> !Character.isISOControl(c)).limit(most).forEach(clean::appendCodePoint);
        // A letter outside of the basic ones takes two places, and half of it is nothing.
        if (clean.length() > most) clean.setLength(Character.isHighSurrogate(clean.charAt(most - 1)) ? most - 1 : most);
        text = clean.toString();
    }

    private void key(String label, String shown, int column, int row, int many, Runnable action) {
        float x = 4 + column * KEY, y = 26 + row * KEY, w = many * KEY;
        board.row(label, x, y, w, KEY, false, action);
        board.text(shown, x + 2, y + 6, w - 4, 8, GuiColors.WHITE, 1);
    }

    void draw(UiPainter painter, float width, float height, float pixel, float mouseX, float mouseY) {
        board.under(painter, width, height, pixel, WIDTH, HEIGHT, UNDER, mouseX, mouseY);
        board.window(0, 0, WIDTH, HEIGHT);
        board.field(4, 4, WIDTH - 8, 18);
        // The end of a long one, which is where it is written.
        String shown = text + "_";
        while (shown.length() > 1 && board.wide(shown) > WIDTH - 18) shown = shown.substring(shown.offsetByCodePoints(0, 1));
        board.text(shown, 9, 9, WIDTH - 18, 8, GuiColors.WHITE, 0);
        String[] rows = large ? LARGE : SMALL;
        for (int row = 0; row < rows.length; row++) for (int i = 0; i < rows[row].length(); i++) {
            String letter = rows[row].substring(i, i + 1);
            key("Key " + (row * 10 + i), letter, i, row, 1, () -> write(letter));
        }
        key("Shift", language.tr("Shift"), 0, 4, 2, () -> large = !large);
        key("Space", language.tr("Space"), 2, 4, 2, () -> write(" "));
        key("Erase", language.tr("Erase"), 4, 4, 2, this::erase);
        key("Paste", language.tr("Paste"), 6, 4, 2, this::paste);
        key("Done", language.tr("Done"), 8, 4, 2, this::finish);
    }
}
