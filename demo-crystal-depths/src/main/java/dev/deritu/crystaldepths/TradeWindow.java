package dev.deritu.crystaldepths;

import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.UiPainter;
import java.util.List;

/** The window of a villager, with the places and the pictures of the one of Minecraft. The offers come from the level, and how many are left from the server. */
final class TradeWindow {
    private static final int WIDTH = 276, HEIGHT = 166, ROW = 20;
    private Goods coin() {
        return texts.rules.coin();
    }

    private static final String LOOK = "gui:container/villager/";

    final Board board = new Board();
    private final ClientBag bag;
    private final ItemTexts texts;
    private final Language language;
    private final Runnable close;
    private Merchant merchant = new Merchant();
    private List<Trades.Offer> offers = List.of();
    /** The number of the villager in the level, and the offer that is seen in the slots. */
    private int number, chosen;

    TradeWindow(ClientBag bag, ItemTexts texts, Language language, Runnable close) {
        this.bag = bag;
        this.texts = texts;
        this.language = language;
        this.close = close;
    }

    void open(Merchant merchant, int number) {
        this.merchant = merchant.checked();
        this.number = number;
        offers = Trades.of(merchant, bag.items);
        chosen = 0;
    }

    private boolean can(int offer) {
        Trades.Offer o = offers.get(offer);
        return bag.stock(offer) > 0 && (o.buys() ? bag.count(o.ware()) >= o.many() : bag.coins() >= o.coins());
    }

    private void take(int offer) {
        // The server decides, but what surely cannot be is not even asked for.
        if (can(offer)) bag.trade(number, offer);
        else board.sounds.accept("refuse");
    }

    /** Two quick clicks on an offer take it, as well as one on what it gives. */
    void click(float x, float y, boolean shift, boolean twice) {
        int before = chosen;
        pressed = -1;
        board.click(x, y);
        if (pressed >= 0 && (shift || twice && pressed == before)) take(pressed);
    }

    private int pressed = -1;

    private void coins(int many, float x, float y) {
        board.item(Ware.of(coin()), many, x, y);
    }

    void draw(UiPainter painter, float width, float height, float pixel, float mouseX, float mouseY) {
        board.begin(painter, width, height, pixel, WIDTH, HEIGHT, mouseX, mouseY);
        board.container("gui:container/villager", WIDTH, HEIGHT);
        board.text(texts.merchant(merchant), 107, 5, 150, 10, GuiColors.LABEL, 1);
        board.text(texts.trades(), 5, 5, 95, 10, GuiColors.LABEL, 1);
        board.text(language.tr("Bag"), 107, 73, 60, 8, GuiColors.LABEL, 0);
        board.text(texts.purse(bag.coins()), 107, 20, 162, 8, GuiColors.LABEL, 1);
        board.close(256, 5, close);
        Runnable tip = null;
        for (int i = 0; i < offers.size(); i++) {
            int offer = i;
            Trades.Offer o = offers.get(i);
            float y = 18 + i * ROW;
            boolean over = board.row("offer " + (i + 1), 5, y, 88, ROW, i == chosen, () -> pressed = chosen = offer);
            if (o.buys()) board.item(o.ware(), o.many(), 10, y + 2);
            else coins(o.coins(), 10, y + 2);
            board.picture(LOOK + (bag.stock(i) > 0 ? "trade_arrow" : "trade_arrow_out_of_stock"), 60, y + 5, 10, 9);
            if (o.buys()) coins(o.coins(), 73, y + 2);
            else board.item(o.ware(), o.many(), 73, y + 2);
            if (over) tip = () -> tooltip(offer);
        }
        if (!offers.isEmpty()) {
            Trades.Offer o = offers.get(chosen);
            boolean can = can(chosen);
            Ware pays = o.buys() ? o.ware() : Ware.of(coin()), gets = o.buys() ? Ware.of(coin()) : o.ware();
            if (board.slot("pays", pays, o.buys() ? o.many() : o.coins(), null, 135, 36, () -> {})) tip = () -> tooltip(chosen);
            // The second slot of Minecraft stays empty: here nothing costs two things.
            if (board.slot("gets", can ? gets : null, o.buys() ? o.coins() : o.many(), null, 219, 36, () -> take(chosen))) tip = () -> tooltip(chosen);
            if (!can) board.picture(LOOK + "out_of_stock", 182, 35, 28, 21);
        }
        for (int slot = 0; slot < Orders.BAG; slot++) {
            int row = slot / Orders.HANDS, at = slot;
            if (slot >= texts.rules.slots) {
                board.gone(107 + slot % Orders.HANDS * Board.SLOT, row == 0 ? 141 : 83 + (row - 1) * Board.SLOT);
                continue;
            }
            boolean over = board.slot("slot " + slot, bag.ware(slot), bag.many(slot), null, 107 + slot % Orders.HANDS * Board.SLOT, row == 0 ? 141 : 83 + (row - 1) * Board.SLOT, () -> {});
            if (over && bag.ware(slot) != null) tip = () -> board.tooltip(texts, bag.ware(at), texts.sells(bag.ware(at)));
        }
        if (tip != null) tip.run();
    }

    private void tooltip(int offer) {
        Trades.Offer o = offers.get(offer);
        int left = bag.stock(offer);
        String last = left == 0 ? language.tr("Out of stock") : o.buys() ? texts.coins("Pays {0} coins for {1}  -  Left: {2}", 0, o.coins(), o.many(), left) : texts.coins("Costs {0} coins  -  Left: {1}", 0, o.coins(), left);
        board.tooltip(texts, o.ware(), last);
    }
}
