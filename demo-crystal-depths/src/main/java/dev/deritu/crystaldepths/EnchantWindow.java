package dev.deritu.crystaldepths;

import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.Skin.Line;
import dev.deritu.blockgine.ui.UiPainter;
import java.util.ArrayList;
import java.util.List;

/** The window of an enchanting table, with the places and the pictures of the one of Minecraft. The item stays in its slot of the bag: it is only shown here. */
final class EnchantWindow {
    private static final int NONE = -1, WIDTH = 176, HEIGHT = 166, ROW = 19;
    private static final String LOOK = "gui:container/enchanting_table/";
    private static final Ware LAPIS = Ware.of(Enchanting.LAPIS);

    final Board board = new Board();
    private final ClientBag bag;
    private final ItemTexts texts;
    private final Language language;
    private final Runnable close;
    private Enchanter table = new Enchanter();
    /** The number of the table in the level, and the slot of the item. */
    private int number, slot = NONE;

    EnchantWindow(ClientBag bag, ItemTexts texts, Language language, Runnable close) {
        this.bag = bag;
        this.texts = texts;
        this.language = language;
        this.close = close;
    }

    void open(Enchanter table, int number) {
        this.table = table.checked();
        this.number = number;
        // What is in the hand is what most come for.
        slot = Enchanting.takes(bag.ware(bag.held())) ? bag.held() : NONE;
    }

    private boolean can(int offer) {
        return bag.coins() >= texts.rules.enchants(offer, table.power) && bag.count(LAPIS) >= Enchanting.lapis(offer);
    }

    private void press(int wanted) {
        if (Enchanting.takes(bag.ware(wanted))) slot = wanted;
        else if (bag.ware(wanted) != null) board.sounds.accept("refuse");
    }

    private void enchant(int offer) {
        if (can(offer)) bag.enchant(slot, number, offer);
        else board.sounds.accept("refuse");
    }

    void draw(UiPainter painter, float width, float height, float pixel, float mouseX, float mouseY) {
        // It may have been spent, or have its enchantments now. Those stay to be seen.
        Ware item = slot == NONE ? null : bag.ware(slot);
        if (item == null) slot = NONE;
        board.begin(painter, width, height, pixel, WIDTH, HEIGHT, mouseX, mouseY);
        board.container("gui:container/enchanting_table", WIDTH, HEIGHT);
        board.text(texts.enchant(), 8, 5, 50, 8, GuiColors.LABEL, 0);
        if (texts.rules.coins) board.text(texts.purse(bag.coins()), 60, 4, 92, 8, GuiColors.LABEL, 0);
        board.text(language.tr("Bag"), 8, 73, 60, 8, GuiColors.LABEL, 0);
        board.close(156, 1, close);
        Runnable tip = null;
        if (board.slot("item", item, 1, null, 14, 46, () -> slot = NONE)) {
            if (item != null) tip = () -> board.tooltip(texts, item, texts.sells(item));
            else tip = () -> board.tooltip(language.tr("Choose a weapon or an armor of the bag"));
        }
        int stones = bag.count(LAPIS);
        if (board.slot("lapis", stones == 0 ? null : LAPIS, stones, "gui:container/slot/lapis_lazuli", 34, 46, () -> {})) tip = () -> board.tooltip(language.tr("Lapis lazuli: villagers sell it, and markets have some"));
        for (int i = 0; i < Enchanting.OFFERS; i++) {
            int offer = i;
            Ware into = Enchanting.offer(table, bag.enchanted(), item, i);
            float y = 14 + i * ROW;
            if (into == null) {
                board.picture(LOOK + "enchantment_slot_disabled", 60, y, 108, ROW);
                continue;
            }
            boolean can = can(i), over = board.hot("offer " + (i + 1), 60, y, 108, ROW, "", () -> enchant(offer));
            board.picture(LOOK + "enchantment_slot" + (!can ? "_disabled" : over ? "_highlighted" : ""), 60, y, 108, ROW);
            board.picture(LOOK + "level_" + (i + 1) + (can ? "" : "_disabled"), 61, y + 1, 16, 16);
            // The first of them, as Minecraft does. The others are a surprise.
            Enchant first = into.enchants().getFirst();
            board.text(texts.enchant(first, into.level(first)), 78, y + 1, 90, 8, can ? GuiColors.WHITE : GuiColors.GRAY, 0);
            if (texts.rules.coins) board.text("" + texts.rules.enchants(i, table.power), 80, y + 10, 86, 8, can ? 0xFF80FF20 : 0xFF407F10, 2);
            if (over) tip = () -> tooltip(offer, first, into.level(first));
        }
        for (int at = 0; at < Orders.BAG; at++) {
            int row = at / Orders.HANDS, from = at;
            Ware there = bag.ware(at);
            if (at >= texts.rules.slots) {
                board.gone(7 + at % Orders.HANDS * Board.SLOT, row == 0 ? 141 : 83 + (row - 1) * Board.SLOT);
                continue;
            }
            boolean over = board.slot("slot " + at, at == slot ? null : there, bag.many(at), null, 7 + at % Orders.HANDS * Board.SLOT, row == 0 ? 141 : 83 + (row - 1) * Board.SLOT, () -> press(from));
            if (over && there != null) tip = () -> board.tooltip(texts, there, texts.sells(there));
        }
        if (tip != null) tip.run();
    }

    private void tooltip(int offer, Enchant first, int level) {
        int coins = texts.rules.enchants(offer, table.power), stones = Enchanting.lapis(offer);
        List<Line> lines = new ArrayList<>();
        lines.add(new Line(texts.clue(texts.enchant(first, level)), GuiColors.WHITE));
        lines.add(new Line(texts.lapis(stones), bag.count(LAPIS) < stones ? GuiColors.RED : GuiColors.GRAY));
        if (texts.rules.coins) lines.add(new Line(texts.coins("Costs {0} coins", 0, coins), bag.coins() < coins ? GuiColors.RED : GuiColors.GRAY));
        board.tooltip(lines);
    }
}
