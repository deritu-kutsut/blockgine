package dev.deritu.crystaldepths;

import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.input.InputMap;
import dev.deritu.blockgine.input.Keys;
import dev.deritu.blockgine.input.Pad;
import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.Skin;
import dev.deritu.blockgine.ui.UiPainter;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/** The options that need a list: the controls, as the key binds of Minecraft, the volumes and what helps to see and to play. */
final class SettingsWindow {
    enum Page { NONE, CONTROLS, SOUNDS, ACCESS, REPORT }

    /** Rows of a page. The texts are already in the language of the player. */
    private sealed interface Row {}

    private record Title(String text) implements Row {}

    private record Key(String action) implements Row {}

    private record Slide(String name, String text, IntSupplier value, IntConsumer set) implements Row {}

    private record Choice(String name, String text, Supplier<String> value, Runnable next, String tip) implements Row {}

    private static final int HEADER = 33, FOOTER = 33, ROW = 22, WIDTH = 306, KEYS = 112, KEY = 74, PADS = 188, PAD = 68, RESET = 258, RESET_WIDE = 48, VALUES = 156, VALUE = 150, TOP = 4;
    private static final int UNDER = 30;

    final Board board = new Board();
    private final Language language;
    /** The game whose controls are shown, and who writes them down. */
    private final Supplier<InputMap> input;
    private final Runnable kept;
    private Page page = Page.NONE;
    private final List<Row> rows = new ArrayList<>();
    private float moved, listHigh = 1;
    /** The action that waits for a key or a button, or null. */
    private String waiting;
    private boolean ofPad, sure;
    private boolean scrolling;
    /** What follows the pointer while a slider is held. */
    private Consumer<Float> sliding;
    /** Of the report: what writes it, how that goes, and what opens its folder, or null. */
    private Runnable save;
    private Supplier<String> state;
    private Supplier<Runnable> folder;

    SettingsWindow(Language language, Supplier<InputMap> input, Runnable kept) {
        this.language = language;
        this.input = input;
        this.kept = kept;
    }

    boolean isOpen() {
        return page != Page.NONE;
    }

    Page page() {
        return page;
    }

    private String tr(String text, Object... values) {
        return language.tr(text, values);
    }

    void close() {
        page = Page.NONE;
        waiting = null;
        released();
    }

    private void open(Page page) {
        this.page = page;
        moved = 0;
        waiting = null;
        sure = false;
        rows.clear();
        // Until it is drawn nothing can be chosen.
        board.forget();
    }

    /** What the report has and what it never has is read before it is made. */
    void openReport(Runnable save, Supplier<String> state, Supplier<Runnable> folder) {
        open(Page.REPORT);
        this.save = save;
        this.state = state;
        this.folder = folder;
    }

    void openControls() {
        openControls(Pad.Trouble.NONE);
    }

    void openControls(Pad.Trouble trouble) {
        open(Page.CONTROLS);
        if (trouble == Pad.Trouble.UNKNOWN) {
            rows.add(new Title(tr("A controller is connected that the engine does not know")));
            rows.add(new Title(tr("If it has a switch with X and D, choose X. If not, use the keys")));
        } else if (trouble == Pad.Trouble.CLOSED) {
            rows.add(new Title(tr("Gamepads cannot be read on this computer now")));
            rows.add(new Title(tr("Connect yours, and close and open Minecraft")));
        }
        InputMap input = this.input.get();
        input.renamed();
        // The groups in the order of their first action, and those without one at the end.
        List<String> groups = new ArrayList<>(), actions = input.actions();
        for (String action : actions) if (!input.group(action).isEmpty() && !groups.contains(input.group(action))) groups.add(input.group(action));
        groups.add("");
        for (String group : groups) {
            boolean first = true;
            for (String action : actions) {
                if (!input.group(action).equals(group)) continue;
                if (first) rows.add(new Title(group.isEmpty() ? groups.size() == 1 ? tr("Controls") : tr("Others") : tr(group)));
                first = false;
                rows.add(new Key(action));
            }
        }
    }

    /** {@code changed} hears each change, and {@code done} the last one of a slider. */
    void openSounds(Comfort comfort, Runnable changed) {
        open(Page.SOUNDS);
        volume("general", tr("General"), () -> comfort.general, value -> comfort.general = value, changed);
        volume("music", tr("Music"), () -> comfort.music, value -> comfort.music = value, changed);
        volume("effects", tr("Effects"), () -> comfort.effects, value -> comfort.effects = value, changed);
        volume("voices", tr("Voices of the mobs"), () -> comfort.voices, value -> comfort.voices = value, changed);
        volume("windows", tr("Windows and buttons"), () -> comfort.windows, value -> comfort.windows = value, changed);
        rows.add(new Title(tr("The sliders of Minecraft go on top of these")));
    }

    private void volume(String name, String text, IntSupplier value, IntConsumer set, Runnable changed) {
        rows.add(new Slide(name, text, value, next -> {
            int checked = Math.clamp(next, 0, 100);
            if (checked == value.getAsInt()) return;
            set.accept(checked);
            changed.run();
        }));
    }

    void openAccess(Comfort comfort, Runnable changed) {
        open(Page.ACCESS);
        rows.add(new Title(tr("To see")));
        choice("contrast", tr("High contrast"), () -> onOff(comfort.contrast), () -> comfort.contrast = !comfort.contrast, tr("Danger marks get edges of black and white, and enemies a ring under them"), changed);
        choice("safe", tr("Colours"), () -> comfort.safe ? tr("Easy to tell apart") : tr("Minecraft's"), () -> comfort.safe = !comfort.safe, tr("Players, enemies and danger do not depend on red and green"), changed);
        choice("texts", tr("Texts of the match"), () -> comfort.texts == 0 ? tr("Normal") : comfort.texts == 1 ? tr("Large") : tr("Larger"), () -> comfort.texts = (comfort.texts + 1) % (Comfort.LARGEST + 1), null, changed);
        choice("shake", tr("Shake of the camera"), () -> part(comfort.shake), () -> comfort.shake = less(comfort.shake), null, changed);
        choice("flashes", tr("Flashes of blows and lightning"), () -> part(comfort.flashes), () -> comfort.flashes = less(comfort.flashes), null, changed);
        choice("wind", tr("Plants move in the wind"), () -> onOff(!comfort.still), () -> comfort.still = !comfort.still, null, changed);
        rows.add(new Title(tr("To play")));
        choice("once", tr("Attack again and again"), () -> onOff(!comfort.once), () -> comfort.once = !comfort.once, tr("While its key is held. Without it each press is one attack"), changed);
        choice("attack", tr("Key to attack"), () -> stays(comfort.attackStays), () -> comfort.attackStays = !comfort.attackStays, tr("With Press, one press starts it and the next one stops it"), changed);
        choice("help", tr("Key to raise a companion"), () -> stays(comfort.helpStays), () -> comfort.helpStays = !comfort.helpStays, null, changed);
        choice("list", tr("Key of the list of players"), () -> stays(comfort.listStays), () -> comfort.listStays = !comfort.listStays, null, changed);
    }

    private void choice(String name, String text, Supplier<String> value, Runnable next, String tip, Runnable changed) {
        rows.add(new Choice(name, text, value, () -> {
            next.run();
            changed.run();
        }, tip));
    }

    private String onOff(boolean on) {
        return on ? tr("Yes") : tr("No");
    }

    private String part(int choice) {
        return choice == Comfort.OFF ? tr("No") : choice == Comfort.LESS ? tr("Less") : tr("Full");
    }

    /** From full to less, off and full again. */
    private static int less(int choice) {
        return choice == Comfort.OFF ? Comfort.FULL : choice - 1;
    }

    private String stays(boolean stays) {
        return stays ? tr("Press") : tr("Hold");
    }

    // ---- To choose a key ----

    boolean waiting() {
        return waiting != null;
    }

    /** What was pressed while an action waits. One of the other kind only means that the player changed their mind. */
    void give(String pressed) {
        if (waiting == null) return;
        // With Shift it is the same key, and the match never hears the other name.
        if (pressed.equals(DepthsApp.BACK_TAB)) pressed = "key.tab";
        if (Keys.valid(pressed) && Keys.ofPad(pressed) == ofPad) choose(pressed);
        waiting = null;
    }

    /** Escape leaves the action without a key, as in Minecraft. */
    void unbind() {
        if (waiting != null) choose("");
        waiting = null;
    }

    /** The same without waiting, for who only has a gamepad: {@code name} is the one of the button in the window. */
    boolean unbind(String name) {
        if (page != Page.CONTROLS || !name.startsWith("key:") && !name.startsWith("pad:")) return false;
        waiting = name.substring(4);
        ofPad = name.startsWith("pad:");
        unbind();
        return true;
    }

    private void choose(String chosen) {
        input.get().choose(waiting, ofPad, chosen);
        kept.run();
        board.sounds.accept("click");
    }

    private void ask(String action, boolean pad) {
        waiting = action;
        ofPad = pad;
        sure = false;
    }

    private void reset(String action) {
        input.get().choose(action, false, null);
        input.get().choose(action, true, null);
        kept.run();
    }

    private boolean changed(String action) {
        return input.get().chosen(action, false) != null || input.get().chosen(action, true) != null;
    }

    private void resetAll() {
        if (!sure) {
            sure = true;
            return;
        }
        sure = false;
        for (String action : input.get().actions()) {
            input.get().choose(action, false, null);
            input.get().choose(action, true, null);
        }
        kept.run();
    }

    // ---- On the screen ----

    private float all() {
        return rows.size() * ROW + 2 * TOP;
    }

    private void move(float pixels) {
        moved = Math.clamp(moved + pixels, 0, Math.max(0, all() - listHigh));
    }

    /** Up is more than 0. */
    void scroll(float steps) {
        move(-steps * ROW);
    }

    void click(float x, float y) {
        waiting = null;
        board.click(x, y);
        pointer(x, y);
    }

    void pointer(float x, float y) {
        if (scrolling) moved = Math.clamp((board.down(y) - HEADER) / listHigh * all() - listHigh / 2, 0, Math.max(0, all() - listHigh));
        if (sliding != null) sliding.accept(x);
    }

    /** Whether a slider is held by the mouse. */
    boolean holds() {
        return sliding != null;
    }

    void released() {
        scrolling = false;
        sliding = null;
    }

    void draw(UiPainter painter, float width, float height, float pixel, float mouseX, float mouseY) {
        int wide = (int) (width / pixel), high = (int) (height / pixel), left = (wide - WIDTH) / 2;
        painter.blur();
        board.under(painter, width, height, pixel, wide, high, -1, mouseX, mouseY);
        if (!Skin.draw(painter, "gui:inworld_menu_background", 0, 0, width, height)) painter.rect(0, 0, width, height, 0, GuiColors.SHADE);
        listHigh = high - HEADER - FOOTER;
        move(0);
        board.text(page == Page.CONTROLS ? tr("Controls") : page == Page.SOUNDS ? tr("Sounds") : page == Page.REPORT ? tr("Save a report") : tr("Accessibility"), left, 12, WIDTH, 8, GuiColors.WHITE, 1);
        Skin.draw(painter, "gui:inworld_menu_list_background", 0, HEADER * pixel, width, listHigh * pixel);
        String tip = null;
        board.clip(0, HEADER, wide, listHigh);
        board.view(HEADER, listHigh);
        for (int i = 0; i < rows.size(); i++) {
            float y = HEADER + TOP + i * ROW - (int) moved;
            int at = i;
            // Whole on the screen, with the title over the first one.
            Runnable show = () -> moved = Math.clamp(moved, Math.max(0, (at + 1) * ROW + 2 * TOP - listHigh), Math.max(0, (at - 1) * ROW));
            String said = switch (rows.get(i)) {
                case Title title -> {
                    board.text(title.text, left, y + 8, WIDTH, 8, GuiColors.WHITE, 1);
                    yield null;
                }
                case Key key -> key(key.action, left, y, show);
                case Slide slide -> slide(painter, slide, left, y, show, pixel);
                case Choice choice -> {
                    board.text(choice.text, left, y + 6, VALUES - 6, 8, GuiColors.WHITE, 0);
                    boolean over = board.listed("choice:" + choice.name, left + VALUES, y, VALUE, 20, "click", choice.next, null, show);
                    button(left + VALUES, y, VALUE, choice.value.get(), GuiColors.WHITE, true, over);
                    yield over ? choice.tip : null;
                }
            };
            if (said != null) tip = said;
        }
        if (page == Page.REPORT) report(left);
        board.unclip();
        Skin.draw(painter, "gui:inworld_header_separator", 0, (HEADER - 2) * pixel, width, 2 * pixel);
        Skin.draw(painter, "gui:inworld_footer_separator", 0, (high - FOOTER) * pixel, width, 2 * pixel);
        if (all() > listHigh) {
            board.scroll(left + WIDTH + 2, HEADER, 5, listHigh, moved / all(), listHigh / all());
            board.drag("Scroller", left + WIDTH + 1, HEADER, 7, listHigh, () -> scrolling = true);
        }
        float y = high - UNDER;
        if (page == Page.CONTROLS) {
            wide(left, y, "Reset keys", sure ? tr("Press again to reset all") : tr("Reset keys"), this::resetAll);
            wide(left + 156, y, "Done", tr("Done"), this::close);
        } else if (page == Page.REPORT) {
            Runnable show = folder.get();
            if (show != null) wide(left, y, "Open the folder", tr("Open the folder"), show);
            else wide(left, y, "Save the report", tr("Save the report"), save);
            wide(left + 156, y, "Done", tr("Done"), this::close);
        } else wide(left + 78, y, "Done", tr("Done"), this::close);
        if (tip != null && waiting == null) board.tooltip(tip);
    }

    private void report(float left) {
        float y = HEADER + 6;
        for (String part : List.of(tr("For whoever tries the engine: a text file for you to read, and to give to who asked for it. Nothing is sent."),
                tr("It has the versions, the system and the graphics card, your options, what was played last and how it went, and the last errors of the engine."),
                tr("It never has your name or the names of others, folders with your name, addresses, invitations, keys or the chat."))) {
            for (String line : board.wrap(part, WIDTH)) {
                board.text(line, left, y, WIDTH, 8, GuiColors.WHITE, 0);
                y += 10;
            }
            y += 6;
        }
        for (String line : board.wrap(state.get(), WIDTH)) {
            board.text(line, left, y, WIDTH, 8, GuiColors.YELLOW, 0);
            y += 10;
        }
    }

    private void wide(float x, float y, String label, String text, Runnable action) {
        boolean over = board.hot(label, x, y, 150, 20, "click", action);
        button(x, y, 150, text, GuiColors.WHITE, true, over);
    }

    private void button(float x, float y, float w, String text, int color, boolean can, boolean over) {
        board.plain(x, y, w, 20, can, over);
        board.text(text, x + 3, y + 6, w - 6, 8, color, 1);
    }

    /** As a row of the key binds of Minecraft, with one button more. Returns what is said next to the pointer, or null. */
    private String key(String action, float x, float y, Runnable show) {
        InputMap input = this.input.get();
        board.text(tr(input.title(action)), x, y + 6, KEYS - 4, 8, GuiColors.WHITE, 0);
        String tip = null;
        for (int side = 0; side < 2; side++) {
            boolean pad = side == 1, waits = action.equals(waiting) && ofPad == pad;
            float at = x + (pad ? PADS : KEYS), w = pad ? PAD : KEY;
            List<String> rivals = input.rivals(action, pad);
            boolean over = board.listed((pad ? "pad:" : "key:") + action, at, y, w, 20, "click", () -> ask(action, pad), null, show);
            String text = input.label(action, pad);
            // The colours of Minecraft, which also puts marks on it for who does not see them.
            button(at, y, w, waits ? "> " + text + " <" : rivals.isEmpty() ? text : "[ " + text + " ]", waits ? GuiColors.YELLOW : rivals.isEmpty() ? GuiColors.WHITE : GuiColors.RED, true, over || waits);
            if (!rivals.isEmpty() && !waits) board.rect(at - 3, y, 2, 20, GuiColors.RED);
            if (over && !rivals.isEmpty()) tip = tr("Also used for: {0}", String.join(", ", rivals.stream().map(rival -> tr(input.title(rival))).toList()));
        }
        boolean can = changed(action), over = can && board.listed("reset:" + action, x + RESET, y, RESET_WIDE, 20, "click", () -> reset(action), null, show);
        button(x + RESET, y, RESET_WIDE, tr("Default"), can ? GuiColors.WHITE : GuiColors.GRAY, can, over);
        return tip;
    }

    private String slide(UiPainter painter, Slide slide, float x, float y, Runnable show, float pixel) {
        int value = slide.value.getAsInt();
        float w = 240, from = x + (WIDTH - w) / 2;
        Board.Area area = board.area(from, y, w, 20);
        // The middle of the handle goes with the pointer.
        float half = 4 * pixel;
        boolean over = board.listed("slide:" + slide.name, from, y, w, 20, "", () -> sliding = to -> slide.set.accept(Math.round(Math.clamp((to - area.x() - half) / (area.width() - 2 * half), 0, 1) * 100 / Comfort.STEP) * Comfort.STEP),
                step -> slide.set.accept(slide.value.getAsInt() + step * Comfort.STEP), show);
        board.slider(from, y, w, 20, value / 100f, over);
        board.text(slide.text + ": " + value + "%", from + 4, y + 6, w - 8, 8, GuiColors.WHITE, 1);
        return null;
    }
}
