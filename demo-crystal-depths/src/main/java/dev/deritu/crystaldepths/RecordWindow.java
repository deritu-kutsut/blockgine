package dev.deritu.crystaldepths;

import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.UiPainter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The statistics of this player on the whole screen, as Minecraft shows them: a tab for each kind, and rows to go through. */
final class RecordWindow {
    private static final int TABS = 5, HEADER = 24, FOOTER = 33, WIDTH = 280, ROW = 14, ITEM = 20, TOP = 4;
    /** Every second row, as in Minecraft. */
    private static final int DIM = 0xFFBABABA;

    /** {@code goods} is null in the rows of only text. The cells go from the right, where the last one ends. */
    private record Row(Goods goods, String name, List<String> cells) {}

    final Board board = new Board();
    private final Records records;
    private final ItemTexts texts;
    private final Language language;
    private final Runnable close;
    private final List<Row> rows = new ArrayList<>();
    /** The names of the columns, or nothing. */
    private Row header;
    private int tab;
    /** In pixels of Minecraft. */
    private float moved;
    private boolean dragging;
    private float listHigh = 1;

    RecordWindow(Records records, ItemTexts texts, Language language, Runnable close) {
        this.records = records;
        this.texts = texts;
        this.language = language;
        this.close = close;
    }

    void open() {
        choose(0);
    }

    private String name(int tab) {
        return switch (tab) {
            case 0 -> language.tr("General");
            case 1 -> language.tr("Depths");
            case 2 -> language.tr("Enemies");
            case 3 -> language.tr("Items");
            default -> language.tr("Heroes");
        };
    }

    private void choose(int tab) {
        this.tab = tab;
        moved = 0;
        dragging = false;
        header = null;
        rows.clear();
        switch (tab) {
            case 0 -> general();
            case 1 -> {
                header = new Row(null, language.tr("Depth"), List.of(language.tr("Best time"), language.tr("Cleared"), language.tr("Falls")));
                records.depths().forEach((depth, one) -> {
                    String name = language.tr("Depth {0}", depth + 1);
                    rows.add(new Row(null, name, List.of(one.best > 0 ? clock(one.best) : "-", "" + one.cleared, "" + one.falls)));
                    // Those of the other difficulties go under it.
                    for (Difficulty on : Difficulty.values()) if (on != Difficulty.NORMAL && one.best(on) > 0) rows.add(new Row(null, "    " + language.tr(on.title), List.of(clock(one.best(on)), "", "")));
                });
            }
            case 2 -> Records.sorted(records.enemies()).forEach(one -> rows.add(new Row(null, one.getKey().equals(Records.OTHER) ? language.tr("Enemies of other games") : texts.mob(one.getKey()), List.of(whole(one.getValue())))));
            case 3 -> Records.sorted(records.items()).forEach(one -> rows.add(new Row(Goods.of(one.getKey()), texts.name(Goods.of(one.getKey())), List.of(whole(one.getValue())))));
            default -> {
                header = new Row(null, language.tr("Hero"), List.of(language.tr("Enemies"), language.tr("Cleared"), language.tr("Falls")));
                for (HeroKind kind : HeroKind.ALL) {
                    Records.Hero one = records.of(kind);
                    if (one != null) rows.add(new Row(Goods.of(kind.item), language.tr(kind.name), List.of(whole(one.kills), whole(one.cleared), whole(one.falls))));
                }
            }
        }
    }

    private void general() {
        row(language.tr("Time played"), clock(records.get(Tally.SECONDS)));
        row(language.tr("Times in the depths"), Tally.MATCHES);
        row(language.tr("Depths cleared"), Tally.CLEARED);
        row(language.tr("Deepest depth cleared"), records.deepest() == 0 ? "-" : "" + records.deepest());
        row(language.tr("Enemies defeated"), Tally.KILLS);
        row(language.tr("Bosses defeated"), Tally.BOSSES);
        row(language.tr("Damage dealt"), Tally.DEALT);
        row(language.tr("Damage taken"), Tally.TAKEN);
        row(language.tr("Blows stopped with a shield"), Tally.BLOCKED);
        row(language.tr("Deaths"), Tally.DEATHS);
        row(language.tr("Saved by a totem"), Tally.TOTEMS);
        row(language.tr("Items picked up"), Tally.FOUND);
        row(language.tr("Hidden treasures"), Tally.TREASURES);
        row(language.tr("Trades with villagers"), Tally.DEALS);
        row(language.tr("Coins for items sold from the bag"), Tally.SOLD);
        row(language.tr("Most coins at once"), Tally.COINS);
        row(language.tr("Items enchanted"), Tally.ENCHANTED);
        row(language.tr("Upgrades of the shrines"), Tally.OFFERINGS);
        row(language.tr("Highest level in one run"), Tally.LEVEL);
        row(language.tr("Levels of your games won"), Tally.OWN);
    }

    private void row(String name, String value) {
        rows.add(new Row(null, name, List.of(value)));
    }

    private void row(String name, Tally tally) {
        row(name, whole(records.get(tally)));
    }

    /** With a space between the thousands, which every language understands. */
    private static String whole(double number) {
        return String.format(Locale.ROOT, "%,d", Math.round(number)).replace(',', ' ');
    }

    static String clock(double seconds) {
        long all = (long) seconds;
        return all < 3600 ? all / 60 + ":" + String.format(Locale.ROOT, "%02d", all % 60) : all / 3600 + ":" + String.format(Locale.ROOT, "%02d:%02d", all / 60 % 60, all % 60);
    }

    /** What is on the screen, for the tests: the name of each row and what it says. */
    Map<String, List<String>> rows() {
        Map<String, List<String>> all = new java.util.LinkedHashMap<>();
        for (Row row : rows) all.put(row.name, row.cells);
        return all;
    }

    private int high() {
        return tab >= 3 ? ITEM : ROW;
    }

    private float all() {
        return rows.size() * high() + (header == null ? 0 : ROW) + 2 * TOP;
    }

    /** Returns whether there was somewhere to go. */
    boolean move(float pixels) {
        float before = moved;
        moved = Math.clamp(moved + pixels, 0, Math.max(0, all() - listHigh));
        return moved != before;
    }

    void scroll(float steps) {
        move(steps * ROW * 2);
    }

    void click(float x, float y) {
        board.click(x, y);
        pointer(y);
    }

    void pointer(float y) {
        if (dragging) moved = Math.clamp((board.down(y) - HEADER) / listHigh * all() - listHigh / 2, 0, Math.max(0, all() - listHigh));
    }

    void released() {
        dragging = false;
    }

    /** Left, right and Tab go through the tabs, and up and down through the rows. */
    void key(String key) {
        switch (key) {
            case "key.up" -> move(-ROW);
            case "key.down" -> move(ROW);
            case "key.left", "key.right", "key.tab" -> {
                choose(Math.floorMod(tab + (key.equals("key.left") ? -1 : 1), TABS));
                board.sounds.accept("click");
            }
            default -> { }
        }
    }

    void draw(UiPainter painter, float width, float height, float pixel, float x, float y) {
        int wide = (int) (width / pixel), high = (int) (height / pixel);
        board.begin(painter, width, height, pixel, wide, high, x, y);
        listHigh = high - HEADER - FOOTER;
        moved = Math.clamp(moved, 0, Math.max(0, all() - listHigh));
        if (board.has("gui:inworld_menu_list_background")) board.picture("gui:inworld_menu_list_background", 0, HEADER, wide, listHigh);
        rows(wide);
        if (board.has("gui:inworld_header_separator")) board.picture("gui:inworld_header_separator", 0, HEADER - 2, wide, 2);
        if (board.has("gui:inworld_footer_separator")) board.picture("gui:inworld_footer_separator", 0, high - FOOTER, wide, 2);
        int each = Math.min(400, wide) / TABS / 2 * 2, left = (wide - each * TABS) / 2;
        for (int i = 0; i < TABS; i++) tab(i, left + i * each, each);
        if (all() > listHigh) {
            board.scroll(wide / 2f + WIDTH / 2f + 4, HEADER, 6, listHigh, moved / all(), listHigh / all());
            board.drag("Scroller", wide / 2f + WIDTH / 2f + 2, HEADER, 10, listHigh, () -> dragging = true);
        }
        board.row("Done", (wide - 200) / 2f, high - 26, 200, 20, false, close);
        board.text(language.tr("Done"), (wide - 200) / 2f, high - 26 + 6, 200, 8, GuiColors.WHITE, 1);
    }

    private void tab(int number, float x, float w) {
        boolean over = board.hot("Tab " + (number + 1), x, 0, w, HEADER, "click", () -> choose(number)), selected = number == tab;
        String look = "gui:widget/tab" + (selected ? "_selected" : "") + (over ? "_highlighted" : "");
        if (board.has(look)) board.picture(look, x, 0, w, HEADER);
        else board.rect(x + 1, selected ? 0 : 3, w - 2, HEADER, selected ? GuiColors.BLACK : GuiColors.BUTTON);
        board.text(name(number), x + 4, selected ? 8 : 11, w - 8, 8, GuiColors.WHITE, 1);
        // The line under the name of the one that is open.
        float line = Math.min(board.wide(name(number)), w - 8);
        if (selected) board.rect(x + (w - line) / 2, HEADER - 5, line, 1, GuiColors.WHITE);
    }

    private void rows(int wide) {
        float x = (wide - WIDTH) / 2f, y = HEADER + TOP - (int) moved;
        board.clip(0, HEADER, wide, listHigh);
        if (rows.isEmpty()) board.text(language.tr("Nothing yet"), x, HEADER + listHigh / 2 - 4, WIDTH, 8, GuiColors.WHITE, 1);
        if (header != null && !rows.isEmpty()) {
            cells(header, x, y + 3, GuiColors.YELLOW);
            y += ROW;
        }
        int step = high();
        for (int i = 0; i < rows.size(); i++) {
            float top = y + i * step;
            if (top + step < HEADER || top > HEADER + listHigh) continue;
            Row row = rows.get(i);
            if (row.goods != null) board.slot("item " + row.goods.number, row.goods, 1, null, x, top + 1, () -> { });
            cells(row, x, top + (step - 8) / 2f, i % 2 == 0 ? GuiColors.WHITE : DIM);
        }
        board.unclip();
    }

    private void cells(Row row, float x, float y, int color) {
        int many = row.cells.size(), cell = many == 1 ? 80 : 62;
        float from = row.goods == null ? x + 2 : x + 24;
        board.text(row.name, from, y, x + WIDTH - many * cell - 6 - from, 8, color, 0);
        for (int i = 0; i < many; i++) board.text(row.cells.get(i), x + WIDTH - (many - i) * cell - 4, y, cell - 4, 8, color, 2);
    }
}
