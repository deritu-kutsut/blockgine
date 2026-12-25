package dev.deritu.crystaldepths;

import dev.deritu.blockgine.input.Keys;
import dev.deritu.blockgine.input.InputMap;
import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.core.SaveStore;
import dev.deritu.blockgine.ui.UiPainter;
import dev.deritu.blockgine.ui.UiView;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/** Everything on screen about items: the slots at hand, the bag and the collection. The windows of what the player did open here too. */
final class ItemScreens {
    private enum Window { NONE, BAG, COLLECTION, TRADE, ENCHANT, FEATS, RECORDS, TALK, TASKS, TEAMS }

    final ItemTexts texts;
    final ClientBag bag;
    private final Hotbar hotbar;
    private final BagWindow window;
    private final CollectionWindow collection;
    private final TradeWindow trade;
    private final EnchantWindow enchant;
    private final FeatWindow feats;
    private final RecordWindow records;
    final TalkWindow talk;
    final TaskWindow tasks;
    final TeamWindow teams;
    final Deeds deeds;
    final StatusBar statuses = new StatusBar();
    private final Collection found;
    private final OwnItems own;
    private final Newcomers newcomers;
    private final Runnable changed;
    private final PlayerFigure figure;
    /** The number of the player in the match, which chooses a skin for who has none. */
    private final IntSupplier player;
    private final Supplier<Things.Skin> skin;
    private final Consumer<String> sounds;
    private Window open = Window.NONE;
    private boolean fromBag, keeps, begun;
    /** Fine wheels and touchpads send parts of a step. */
    private float wheel;
    private static final String[] SLOTS = {"item 1", "item 2", "item 3", "item 4", "item 5", "item 6", "item 7", "item 8", "item 9"};
    /** The keys of the player. */
    private InputMap input = DepthsApp.bind(new InputMap());

    /** {@code changed} hears each time that a window opens or closes, and {@code sounds} the names of the sounds that this makes. */
    ItemScreens(Language language, Supplier<Map<String, Float>> stats, Collection found, Runnable changed, Things things, IntSupplier player, Supplier<Things.Skin> skin, Consumer<String> sounds, SaveStore saves) {
        this.found = found;
        this.changed = changed;
        this.sounds = sounds;
        texts = new ItemTexts(language);
        bag = new ClientBag(stats);
        hotbar = new Hotbar(bag, texts);
        newcomers = new Newcomers(texts, language, sounds);
        figure = new PlayerFigure(things);
        this.player = player;
        this.skin = skin;
        window = new BagWindow(bag, texts, language, stats, figure, () -> openCollection(true), this::close);
        own = new OwnItems(saves);
        collection = new CollectionWindow(found, own, texts, language, this::back);
        trade = new TradeWindow(bag, texts, language, this::close);
        enchant = new EnchantWindow(bag, texts, language, this::close);
        deeds = new Deeds(saves, new FeatToast(language, sounds));
        feats = new FeatWindow(deeds.book, deeds.records, language, this::close);
        records = new RecordWindow(deeds.records, texts, language, this::close);
        talk = new TalkWindow(bag, language, stats);
        tasks = new TaskWindow(texts, language, stats, this::close);
        teams = new TeamWindow(bag, language, stats);
        talk.board.sounds = teams.board.sounds = tasks.board.sounds = window.board.sounds = feats.board.sounds = records.board.sounds = collection.board.sounds = trade.board.sounds = enchant.board.sounds = sounds;
    }

    void input(InputMap input) {
        this.input = input;
        window.label = input::label;
    }

    /** {@code write} is asked to write in the search of the collection with something else than a keyboard. */
    void write(Runnable write) {
        collection.write = write;
    }

    String search() {
        return collection.search();
    }

    void search(String text) {
        collection.search(text);
    }

    /** Whether the arrows go through what is in the window, which has no buttons for it. */
    boolean walks() {
        return open == Window.FEATS || open == Window.RECORDS;
    }

    /** Goes one step there. Returns false when there is nothing more to that side. */
    boolean step(int dx, int dy) {
        if (open == Window.FEATS) return feats.key(dx < 0 ? "key.left" : dx > 0 ? "key.right" : dy < 0 ? "key.up" : "key.down");
        if (open != Window.RECORDS) return false;
        if (dx != 0) return page(dx);
        return records.move(dy * 14);
    }

    /** The next page, or the one before. Returns false when the window has none. */
    boolean page(int step) {
        if (open == Window.FEATS) feats.turn(step);
        else if (open == Window.RECORDS) records.key(step < 0 ? "key.left" : "key.right");
        else return false;
        return true;
    }

    /** Whether the wheel moves something in the window, and not the item in the hand. */
    boolean scrolls() {
        return walks() || open == Window.COLLECTION || open == Window.TALK || open == Window.TASKS;
    }

    /** One row further in a list that only has buttons for what it shows. Returns false when there are no more. */
    boolean further(int step) {
        return open == Window.COLLECTION && collection.further(step);
    }

    /** The name of the open window. */
    String name() {
        return open.name();
    }

    boolean isOpen() {
        return open != Window.NONE;
    }

    private void show(Window next) {
        if (open == next) return;
        if (next == Window.BAG && open == Window.NONE) sounds.accept("bag open");
        if (next == Window.NONE && open == Window.BAG) sounds.accept("bag close");
        open = next;
        wheel = 0;
        changed.run();
    }

    void close() {
        show(Window.NONE);
    }

    /** The match is over, and with it what its game was like. */
    void end() {
        texts.rules = GameRules.USUAL;
        deeds.toasts.off = false;
    }

    /** Another match begins. {@code keeps} is false while a level is tried in the editor: anything can be placed there. */
    void begin(boolean keeps) {
        this.keeps = keeps;
        begun = false;
        bag.clear();
        newcomers.clear();
        talk.begin();
        tasks.begin();
        close();
    }

    /** This player got something that the match had not seen. It may be known here from another one. */
    void found(Goods goods) {
        if (keeps && goods != null && found.add(goods) && texts.rules.collection) newcomers.add(goods, found.count(), Goods.all().size());
    }

    /** This player got one more of something of the game. */
    void got(Goods goods) {
        if (goods != null && goods.own != null && own.add(goods) && keeps && texts.rules.collection) newcomers.add(goods, own.count(), own.all().size());
    }

    /** The match is of a game, with these items. {@code key} says which one, see {@link OwnItems}. */
    void game(String key, OwnLooks looks, GameRules rules) {
        texts.rules = rules;
        deeds.toasts.off = !rules.advancements;
        bag.items = texts.items = looks.items;
        figure.looks(looks);
        own.begin(key, looks.items, keeps);
    }

    private void openBag() {
        if (!texts.rules.bag()) return;
        window.open();
        show(Window.BAG);
    }

    /** The window of a villager. {@code number} is its place among those of the level, from 0. */
    void openTrade(Merchant merchant, int number) {
        trade.open(merchant, number);
        sounds.accept("trade open");
        show(Window.TRADE);
    }

    /** The same for an enchanting table. */
    void openEnchant(Enchanter table, int number) {
        enchant.open(table, number);
        sounds.accept("page");
        show(Window.ENCHANT);
    }

    /** {@code inMatch}: it opens from the bag and goes back to it. */
    void openCollection(boolean inMatch) {
        fromBag = inMatch;
        collection.open();
        show(Window.COLLECTION);
    }

    /** {@code game}: with the page of the game on screen, if it has one. */
    void openFeats(boolean game) {
        feats.open(game);
        sounds.accept("page");
        show(Window.FEATS);
    }

    void openRecords() {
        records.open();
        show(Window.RECORDS);
    }

    /** The conversation that the server has open for this player, once nothing else is on the screen. */
    void converse() {
        if (open == Window.NONE && talk.on()) show(Window.TALK);
    }

    /** The one of the teams, which is there while the match waits for them and when it is over. */
    void gather() {
        if (open == Window.NONE && teams.on()) show(Window.TEAMS);
    }

    /** Whether it is the one on screen. Nobody closes it: Escape is for the match. */
    boolean gathers() {
        return open == Window.TEAMS;
    }

    void openTasks() {
        tasks.open();
        sounds.accept("page");
        show(Window.TASKS);
    }

    /** Escape. */
    void back() {
        // It closes when the server knows.
        if (open == Window.TALK) {
            talk.leave();
            return;
        }
        if (open == Window.COLLECTION && fromBag) openBag();
        else close();
    }

    /** Returns false when the key is for the hero. An open window takes them all. */
    boolean key(String key, boolean repeat) {
        if (open == Window.COLLECTION) {
            if (key.equals("key.backspace")) collection.backspace();
            // Letters are for the search.
            if (Keys.ofPad(key) && input.is("bag", key)) close();
            return true;
        }
        if (open == Window.FEATS || open == Window.RECORDS) {
            if (input.is("advancements", key) && !repeat) close();
            else if (open == Window.FEATS) feats.key(key);
            else records.key(key);
            return true;
        }
        if (repeat) return isOpen();
        if (open == Window.TALK) {
            if (key.equals("key.enter") || input.is("interact", key)) talk.goOn();
            else if (key.matches("key\\.[1-4]")) talk.choose(key.charAt(4) - '1');
            return true;
        }
        if (open == Window.TEAMS) {
            if (key.equals("key.enter")) teams.enter();
            else if (key.matches("key\\.[1-4]")) teams.choose(key.charAt(4) - '0');
            return true;
        }
        if (open == Window.TASKS) {
            if (input.is("tasks", key) || input.is("bag", key)) close();
            return true;
        }
        if (input.is("bag", key) || input.is("interact", key) && (open == Window.TRADE || open == Window.ENCHANT)) {
            if (isOpen()) close();
            else openBag();
            return true;
        }
        if (open == Window.BAG && input.is("drop", key)) window.drop();
        else if (open == Window.BAG && input.is("sell", key)) window.sell();
        else for (int slot = 0; slot < SLOTS.length; slot++) {
            if (!input.is(SLOTS[slot], key)) continue;
            bag.hold(slot);
            return true;
        }
        if (open == Window.NONE && (input.is("item before", key) || input.is("item after", key))) {
            bag.hold(Math.floorMod(bag.held() + (input.is("item before", key) ? -1 : 1), bag.hands()));
            return true;
        }
        return isOpen();
    }

    void typed(String text) {
        if (open == Window.COLLECTION) collection.typed(text);
    }

    void scroll(float amount) {
        if (open == Window.TASKS) tasks.scroll(amount);
        if (open == Window.TASKS || open == Window.TALK || open == Window.TEAMS) return;
        if (open == Window.FEATS || open == Window.RECORDS) {
            if (open == Window.FEATS) feats.scroll(amount);
            else records.scroll(-amount);
            return;
        }
        wheel += amount;
        int steps = (int) wheel;
        wheel -= steps;
        if (steps == 0) return;
        if (open == Window.COLLECTION) collection.scroll(-steps);
        else bag.hold(Math.floorMod(bag.held() - steps, bag.hands()));
    }

    void click(float x, float y, boolean shift, boolean twice) {
        if (open == Window.BAG) window.click(x, y, shift, twice);
        else if (open == Window.COLLECTION) collection.click(x, y);
        else if (open == Window.TRADE) trade.click(x, y, shift, twice);
        else if (open == Window.ENCHANT) enchant.board.click(x, y);
        else if (open == Window.FEATS) feats.click(x, y);
        else if (open == Window.RECORDS) records.click(x, y);
        else if (open == Window.TALK) talk.board.click(x, y);
        else if (open == Window.TASKS) tasks.board.click(x, y);
        else if (open == Window.TEAMS) teams.board.click(x, y);
    }

    void pointer(float x, float y) {
        if (open == Window.COLLECTION) collection.pointer(y);
        if (open == Window.RECORDS) records.pointer(y);
        feats.pointer(x, y);
    }

    /** The button of the mouse is up again. */
    void released() {
        collection.released();
        feats.released();
        records.released();
    }

    void update(float seconds) {
        bag.update(seconds);
        statuses.update(seconds);
        talk.update(seconds);
        if (open == Window.TALK && !talk.on() || open == Window.TEAMS && !teams.on()) close();
        // Whoever was pushed away from it, or fell.
        if (open == Window.TRADE && !bag.near("trader") || open == Window.ENCHANT && !bag.near("table")) close();
        if (open == Window.BAG) {
            figure.wear(bag.look(), player.getAsInt(), skin.get());
            figure.update(seconds);
        }
        hotbar.update(seconds);
        newcomers.update(seconds);
        deeds.toasts.update(seconds);
        if (begun || !bag.known()) return;
        begun = true;
        // What a hero begins with is not news, and no event says it. Only once, or it would come before the event of what is new.
        for (int slot = 0; keeps && slot < Orders.SLOTS; slot++) if (bag.goods(slot) != null) {
            Goods goods = bag.goods(slot);
            if (goods.own == null) found.add(goods);
            else if (own.got(goods) == 0) own.add(goods);
        }
    }

    void drawHotbar(UiPainter painter, UiView hud, float width, float height, float pixel) {
        hotbar.quiet = isOpen();
        hotbar.draw(painter, hud.box(Hotbar.ELEMENT), hud.box(Hotbar.NAME), width, height);
        newcomers.draw(painter, width, pixel);
    }

    /** The new advancements go over everything, also over a victory. {@code under}: the news of the bag are on the screen, and these go under them. */
    void drawToasts(UiPainter painter, float width, float pixel, boolean under) {
        deeds.toasts.draw(painter, width, under && newcomers.busy() ? 1 : 0, pixel);
    }

    void draw(UiPainter painter, float width, float height, float pixel, float mouseX, float mouseY) {
        if (open == Window.BAG) window.draw(painter, width, height, pixel, mouseX, mouseY);
        else if (open == Window.COLLECTION) collection.draw(painter, width, height, pixel, mouseX, mouseY);
        else if (open == Window.TRADE) trade.draw(painter, width, height, pixel, mouseX, mouseY);
        else if (open == Window.ENCHANT) enchant.draw(painter, width, height, pixel, mouseX, mouseY);
        else if (open == Window.FEATS) feats.draw(painter, width, height, pixel, mouseX, mouseY);
        else if (open == Window.RECORDS) records.draw(painter, width, height, pixel, mouseX, mouseY);
        else if (open == Window.TALK) talk.draw(painter, width, height, pixel, mouseX, mouseY);
        else if (open == Window.TASKS) tasks.draw(painter, width, height, pixel, mouseX, mouseY);
        else if (open == Window.TEAMS) teams.draw(painter, width, height, pixel, mouseX, mouseY);
    }

    /** What the last picture of the open window had to click. */
    List<Board.Hot> hots() {
        return switch (open) {
            case BAG -> window.board.hots();
            case COLLECTION -> collection.board.hots();
            case TRADE -> trade.board.hots();
            case ENCHANT -> enchant.board.hots();
            case FEATS -> feats.board.hots();
            case RECORDS -> records.board.hots();
            case TALK -> talk.board.hots();
            case TASKS -> tasks.board.hots();
            case TEAMS -> teams.board.hots();
            case NONE -> List.of();
        };
    }

    /** The items that the collection shows, also those further down. */
    List<Goods> shown() {
        return collection.shown();
    }

    /** The window of the advancements and the one of the statistics, for the tests. */
    FeatWindow feats() {
        return feats;
    }

    RecordWindow records() {
        return records;
    }
}
