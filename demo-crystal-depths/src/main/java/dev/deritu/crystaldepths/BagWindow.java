package dev.deritu.crystaldepths;

import java.util.function.UnaryOperator;
import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.UiPainter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** Everything that the player carries and wears. It only asks: the slots change when the server says so. */
final class BagWindow {
    private static final int NONE = -1;
    /** The size of the inventory of Minecraft, and the box of the figure in it. */
    private static final int WIDTH = 176, HEIGHT = 166, FIGURE_WIDTH = 49, FIGURE_HEIGHT = 70;
    private static final Goods BOOK = Goods.of("knowledge_book"), HOPPER = Goods.of("hopper"), GOLD = Goods.of("gold_ingot");
    /** What Minecraft draws in the empty slots of what is worn. */
    private static final String[] EMPTY = {"helmet", "chestplate", "leggings", "boots", "shield"};

    final Board board = new Board();
    private final ClientBag bag;
    private final ItemTexts texts;
    private final Language language;
    private final Supplier<Map<String, Float>> stats;
    private final PlayerFigure figure;
    private final Runnable collection, close;
    /** The slot taken with a click, which the next click puts somewhere, and the one under the pointer. */
    private int picked = NONE, over = NONE;
    /** How the click that is running was made. */
    private boolean shift, twice;
    /** The key of an action, as it is called now. */
    UnaryOperator<String> label = action -> "";

    BagWindow(ClientBag bag, ItemTexts texts, Language language, Supplier<Map<String, Float>> stats, PlayerFigure figure, Runnable collection, Runnable close) {
        this.bag = bag;
        this.texts = texts;
        this.language = language;
        this.stats = stats;
        this.figure = figure;
        this.collection = collection;
        this.close = close;
    }

    void open() {
        picked = over = NONE;
    }

    void click(float x, float y, boolean shift, boolean twice) {
        this.shift = shift;
        this.twice = twice;
        // What is in the air falls outside of the window.
        if (!board.click(x, y) && picked != NONE && !board.inside(x, y)) bag.drop(picked);
    }

    /** One of what is under the pointer, or else of what was taken. */
    void drop() {
        int slot = over != NONE ? over : picked;
        if (slot != NONE) bag.drop(slot);
    }

    void sell() {
        sell(over != NONE ? over : picked);
    }

    private void sell(int slot) {
        if (slot == NONE || !texts.rules.coins) return;
        bag.sell(slot);
        if (picked == slot) picked = NONE;
    }

    private void press(int slot) {
        // Two quick clicks on different slots are a move, not a double click.
        if (shift || twice && picked == slot) {
            bag.use(slot);
            picked = NONE;
        } else if (picked == NONE) {
            if (bag.goods(slot) != null) picked = slot;
        } else {
            bag.move(picked, slot);
            picked = NONE;
        }
    }

    private void slot(int slot, float x, float y) {
        String empty = slot < Orders.WORN ? null : "gui:container/slot/" + EMPTY[slot - Orders.WORN];
        if (board.slot("slot " + slot, slot == picked ? null : bag.ware(slot), bag.many(slot), empty, x, y, () -> press(slot))) over = slot;
    }

    /** At the right of the window, as in Minecraft. */
    private void effects(Map<String, Float> now) {
        float y = 0, step = 33;
        int many = 0;
        for (Status status : Status.values()) if (StatusBar.level(now, status) > 0) many++;
        // One over another when there are many, or the last ones would be under the screen.
        if (many > 5) step = 132f / (many - 1);
        for (Status status : Status.values()) {
            int level = StatusBar.level(now, status);
            if (level == 0) continue;
            board.effect(status, texts.status(status, level), StatusBar.clock(StatusBar.seconds(now, status)), WIDTH + 2, y, 110);
            y += step;
        }
    }

    void draw(UiPainter painter, float width, float height, float pixel, float mouseX, float mouseY) {
        // It may have been spent while it was in the air.
        if (picked != NONE && bag.goods(picked) == null) picked = NONE;
        over = NONE;
        board.begin(painter, width, height, pixel, WIDTH, HEIGHT, mouseX, mouseY);
        board.window(0, 0, WIDTH, HEIGHT);
        String[] worn = {language.tr("Helmet"), language.tr("Chestplate"), language.tr("Leggings"), language.tr("Boots"), language.tr("Offhand")};
        for (int i = 0; i < worn.length; i++) {
            boolean hand = i == worn.length - 1;
            slot(Orders.WORN + i, hand ? 76 : 7, hand ? 61 : 7 + i * Board.SLOT);
        }
        board.sunken(25, 7, FIGURE_WIDTH + 2, FIGURE_HEIGHT + 2);
        Board.Area box = board.area(26, 8, FIGURE_WIDTH, FIGURE_HEIGHT);
        figure.draw(painter, box.x(), box.y(), box.width(), box.height(), pixel, mouseX, mouseY);
        for (int slot = 0; slot < texts.rules.slots; slot++) {
            int row = slot / Orders.HANDS;
            // Those at hand go under the others, as on the screen.
            slot(slot, 7 + slot % Orders.HANDS * Board.SLOT, row == 0 ? 141 : 83 + (row - 1) * Board.SLOT);
        }
        board.text(language.tr("Bag"), 80, 8, 74, 8, GuiColors.LABEL, 0);
        board.close(156, 6, close);
        Map<String, Float> now = stats.get();
        List<String> lines = new ArrayList<>(List.of(language.tr("Health: {0} / {1}", (int) Math.ceil(now.getOrDefault("health", 100f)), now.getOrDefault("maxHealth", 100f).intValue()),
                language.tr("Armor {0}", bag.armor())));
        if (texts.rules.energy) lines.add(1, texts.rules.energyName.isEmpty() ? language.tr("Mana: {0}", now.getOrDefault("mana", 100f).intValue()) : texts.energy() + ": " + now.getOrDefault("mana", 100f).intValue());
        if (texts.rules.oneHit) lines.removeFirst();
        if (texts.rules.coins) lines.add(texts.purse(now.getOrDefault("coins", 0f).intValue()));
        for (int i = 0; i < lines.size(); i++) board.text(lines.get(i), 80, 21 + i * 10, 89, 8, GuiColors.LABEL, 0);
        Ware taken = picked == NONE ? null : bag.ware(picked);
        effects(now);
        String tip = null;
        if (texts.rules.collection && board.button("Collection", BOOK, 103, 61, collection)) tip = language.tr("Collection");
        if (board.button("Drop", HOPPER, 126, 61, () -> bag.drop(picked == NONE ? bag.held() : picked))) tip = language.tr("Drop one  [{0}]", label.apply("drop"));
        if (texts.rules.coins && board.button("Sell", GOLD, 149, 61, () -> sell(picked))) tip = taken == null ? language.tr("Sell all  [{0}]", label.apply("sell")) : language.tr("Sell {0} for {1}  [{2}]", bag.many(picked), taken.price() * bag.many(picked), label.apply("sell"));
        if (taken != null) board.carried(taken, bag.many(picked));
        if (tip != null) board.tooltip(tip);
        else if (taken != null) return;
        else if (over != NONE && bag.goods(over) != null) board.tooltip(texts, bag.ware(over), texts.sells(bag.ware(over)));
        else if (over >= Orders.WORN) board.tooltip(worn[over - Orders.WORN]);
    }
}
