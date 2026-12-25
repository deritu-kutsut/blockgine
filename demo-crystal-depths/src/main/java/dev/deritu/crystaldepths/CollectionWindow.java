package dev.deritu.crystaldepths;

import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.UiPainter;
import java.util.List;

/** Every item of Minecraft, and which ones the player already had. The others are dark but keep their name, to know what to look for. */
final class CollectionWindow {
    private static final int COLUMNS = 9, ROWS = 5;
    static final int MAX_SEARCH = 40;
    /** The size of the window of the creative inventory, and of its tabs, which go over and under it. */
    private static final int WIDTH = 195, HEIGHT = 136, TAB = 27, TAB_HIGH = 32, TABS = 7, ABOVE = 5;
    /** Where its scroller goes up and down. */
    private static final int TRACK = 17, TRACK_HIGH = 112, HANDLE = 15;
    /** Over the items that nobody had yet: the colour of the slot, which hides most of them. */
    private static final int MISSING = GuiColors.alpha(GuiColors.SLOT, 0xB0);
    final Board board = new Board();
    private final ItemTexts texts;
    private final Language language;
    private final Runnable close;
    private final Collection found;
    private final OwnItems own;
    private String search = "";
    /** Null for all. The keys are the ones of the game on screen, with all that somebody made for it, because Minecraft has none. */
    private Goods.Use use;
    private List<Goods> shown = List.of();
    /** The row at the top, and whether it follows the pointer. */
    private int first;
    private boolean dragging;
    /** For who has no keyboard. */
    Runnable write = () -> { };

    CollectionWindow(Collection found, OwnItems own, ItemTexts texts, Language language, Runnable close) {
        this.found = found;
        this.own = own;
        this.texts = texts;
        this.language = language;
        this.close = close;
    }

    void open() {
        use = null;
        dragging = false;
        search("");
    }

    String search() {
        return search;
    }

    void search(String text) {
        search = text;
        first = 0;
        shown = use == Goods.Use.KEY ? texts.find(search, own.all()) : texts.find(search, use);
    }

    void typed(String text) {
        if (search.length() < MAX_SEARCH) search(search + text);
    }

    void backspace() {
        if (!search.isEmpty()) search(search.substring(0, search.offsetByCodePoints(search.length(), -1)));
    }

    /** Returns false at the end. */
    boolean further(int step) {
        int before = first;
        scroll(step);
        return first != before;
    }

    void scroll(int rows) {
        first = Math.clamp(first + rows, 0, most());
    }

    /** The last row that can be the one at the top. */
    private int most() {
        return Math.max(0, (shown.size() + COLUMNS - 1) / COLUMNS - ROWS);
    }

    void click(float x, float y) {
        board.click(x, y);
        pointer(y);
    }

    /** The handle has its middle under the pointer. */
    void pointer(float y) {
        if (dragging) first = Math.clamp(Math.round((board.down(y) - TRACK - 1 - HANDLE / 2f) / (TRACK_HIGH - HANDLE - 2) * most()), 0, most());
    }

    void released() {
        dragging = false;
    }

    /** What the search and the filter leave. */
    List<Goods> shown() {
        return shown;
    }

    private boolean has(Goods goods) {
        return goods.own == null ? found.has(goods) : own.got(goods) > 0;
    }

    private String name(Goods.Use use) {
        return switch (use) {
            case null -> language.tr("All");
            case WEAPON -> language.tr("Weapons");
            case BOW -> language.tr("Bows");
            case THROW -> language.tr("To throw");
            case EAT -> language.tr("Food");
            case DRINK -> language.tr("Drinks");
            case WEAR -> language.tr("To wear");
            case SHIELD -> language.tr("Shields");
            case TOTEM -> language.tr("Totems");
            case KEY -> language.tr("This game");
        };
    }

    /** What the tab of each kind shows. */
    private static Goods sign(Goods.Use use) {
        return Goods.of(switch (use) {
            case null -> "compass";
            case WEAPON -> "iron_sword";
            case BOW -> "bow";
            case THROW -> "snowball";
            case EAT -> "golden_apple";
            case DRINK -> "potion";
            case WEAR -> "iron_chestplate";
            case SHIELD -> "shield";
            case TOTEM -> "totem_of_undying";
            case KEY -> "trial_key";
        });
    }

    /**
     * One of the tabs around the window, as in the creative inventory: five kinds over it, the others under it, and all of them in the corner of the
     * search. Returns whether the pointer is on it.
     */
    private boolean tab(UiPainter painter, Goods.Use wanted) {
        boolean chosen = use == wanted, above = wanted == null || wanted.ordinal() < ABOVE;
        int column = wanted == null ? TABS - 1 : wanted.ordinal() % ABOVE;
        float x = wanted == null ? WIDTH - TAB + 1 : column * TAB, y = above ? 4 - TAB_HIGH : HEIGHT - 4;
        String look = "gui:container/creative_inventory/tab_" + (above ? "top" : "bottom") + (chosen ? "_selected_" : "_unselected_") + (column + 1);
        if (painter.has(look)) board.picture(look, x, y, 26, TAB_HIGH);
        else board.rect(x, y + 2, 26, 28, chosen ? GuiColors.WINDOW : GuiColors.SLOT);
        board.icon(sign(wanted), x + 5, y + (above ? 9 : 7));
        return board.hot(wanted == null ? "All" : wanted.name(), x, above ? y : HEIGHT, 26, TAB_HIGH - 4, "click", () -> {
            use = wanted;
            search(search);
        });
    }

    void draw(UiPainter painter, float width, float height, float pixel, float mouseX, float mouseY) {
        board.begin(painter, width, height, pixel, WIDTH, HEIGHT, mouseX, mouseY);
        String tip = null;
        // The chosen one goes over the edge of the window, and the others under it.
        if (use != null && tab(painter, null)) tip = name(null);
        for (Goods.Use each : Goods.Use.values()) if (each != use && (each != Goods.Use.KEY || !own.all().isEmpty()) && tab(painter, each)) tip = name(each);
        board.window(0, 0, WIDTH, HEIGHT);
        if (tab(painter, use)) tip = name(use);
        board.text(use == null ? language.tr("Collection") : name(use), 8, 6, 70, 8, GuiColors.LABEL, 0);
        board.field(80, 4, 90, 12);
        board.hot("Search", 80, 4, 90, 12, "", write);
        board.text(search.isEmpty() ? language.tr("Write to search") : search + "_", 82, 6, 86, 8, search.isEmpty() ? GuiColors.GRAY : GuiColors.WHITE, 0);
        board.close(175, 3, close);
        Goods over = null;
        for (int i = 0; i < COLUMNS * ROWS; i++) {
            Goods goods = first * COLUMNS + i < shown.size() ? shown.get(first * COLUMNS + i) : null;
            float x = 8 + i % COLUMNS * Board.SLOT, y = 17 + i / COLUMNS * Board.SLOT;
            if (goods == null) {
                board.empty(x, y);
                continue;
            }
            if (board.slot("item " + goods.number, goods, 1, null, x, y, () -> {})) over = goods;
            if (!has(goods)) board.rect(x + 1, y + 1, 16, 16, MISSING);
        }
        if (shown.isEmpty()) board.text(language.tr("No item is called like that"), 8, 56, COLUMNS * Board.SLOT, 12, GuiColors.WHITE, 1);
        int rows = most() + ROWS;
        board.scroller(174, TRACK, 14, TRACK_HIGH, (float) first / rows, (float) ROWS / rows);
        board.drag("Scroller", 174, TRACK, 14, TRACK_HIGH, () -> dragging = true);
        board.text(language.tr("{0} of {1} found", use == Goods.Use.KEY ? own.count() : found.count(), use == Goods.Use.KEY ? own.all().size() : Goods.all().size()), 8, 116, 162, 8, GuiColors.LABEL, 0);
        if (over != null) board.tooltip(texts, over, !has(over) ? language.tr("Not found yet") : over.own != null ? language.tr("Got {0} times", own.got(over)) : !texts.rules.coins ? null : texts.coins("Sells for {0} coins", 0, Powers.price(over)));
        else if (tip != null) board.tooltip(tip);
    }
}
