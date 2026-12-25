package dev.deritu.crystaldepths;

import java.util.ArrayDeque;
import java.util.Map;
import java.util.Queue;
import java.util.function.Supplier;

/** What the player carries, as the server says it, and what was asked of it. {@link Orders} explains the slots and the names of the numbers. */
final class ClientBag {
    private static final float PATIENCE = 1;
    private static final String[] ITEM = new String[Orders.SLOTS], MANY = new String[Orders.SLOTS], WITH = new String[Orders.SLOTS];

    static {
        for (int slot = 0; slot < Orders.SLOTS; slot++) {
            ITEM[slot] = "bag" + slot;
            MANY[slot] = "many" + slot;
            WITH[slot] = "with" + slot;
        }
    }

    private final Supplier<Map<String, Float>> stats;
    /** What the numbers of the server mean. Another match has others. */
    Items items = Items.USUAL;
    /** Only one fits in each command. */
    private final Queue<Integer> orders = new ArrayDeque<>();
    /** The slot that the player chose, until the server says the same, or -1. It shows at once, also in a slow match. */
    private int asked = -1;
    private boolean unsent;
    /** What the last command asked. The rules do not hear the same thing twice in a row. */
    private int last;
    private float waited;

    ClientBag(Supplier<Map<String, Float>> stats) {
        this.stats = stats;
    }

    void clear() {
        orders.clear();
        last = 0;
        asked = -1;
        unsent = false;
    }

    /** Whether the server already said what there is. */
    boolean known() {
        return !stats.get().isEmpty();
    }

    private int number(String name) {
        return stats.get().getOrDefault(name, 0f).intValue();
    }

    /** Null when the slot is empty. */
    Goods goods(int slot) {
        return items.at(number(ITEM[slot]));
    }

    /** The same with what it carries. */
    Ware ware(int slot) {
        Goods goods = goods(slot);
        return goods == null ? null : new Ware(goods, Math.max(0, number(WITH[slot])));
    }

    int many(int slot) {
        return goods(slot) == null ? 0 : Math.max(1, number(MANY[slot]));
    }

    /** How many there are of just that, without what is worn. */
    int count(Ware ware) {
        int count = 0;
        for (int slot = 0; slot < Orders.BAG; slot++) if (ware.equals(ware(slot))) count += many(slot);
        return count;
    }

    int coins() {
        return number("coins");
    }

    /** How many times this player enchanted something. */
    int enchanted() {
        return number("enchanted");
    }

    /** Whether the server says that there is one: {@code trader} or {@code table}. */
    boolean near(String what) {
        return number(what) > 0;
    }

    /** How many times the villager that is near still takes one of its offers. */
    int stock(int offer) {
        return number("stock" + offer);
    }

    private int told() {
        return Math.clamp(number("held"), 0, hands() - 1);
    }

    /** How many slots there are at hand, at least the one that holds nothing. */
    int hands() {
        return Math.clamp(items.slots, 1, Orders.HANDS);
    }

    int held() {
        return asked >= 0 ? asked : told();
    }

    /** What all that is worn protects. */
    int armor() {
        return number("armor");
    }

    /** What the player looks like with all that. */
    Look look() {
        int[] numbers = new int[Orders.SLOTS - Orders.WORN];
        for (int i = 0; i < numbers.length; i++) numbers[i] = goods(Orders.WORN + i) == null ? 0 : goods(Orders.WORN + i).number;
        Goods held = goods(held());
        int enchanted = 0;
        for (int i = 0; i < 6; i++) {
            Ware ware = ware(i == 0 ? held() : Orders.WORN + i - 1);
            if (ware != null && ware.enchanted()) enchanted |= 1 << i;
        }
        return new Look(held == null ? 0 : held.number, numbers[0], numbers[1], numbers[2], numbers[3], numbers[4], enchanted);
    }

    void hold(int slot) {
        if (slot >= hands()) return;
        asked = slot;
        unsent = true;
        waited = 0;
    }

    void move(int from, int to) {
        if (from != to && goods(from) != null) orders.add(Orders.order(Orders.MOVE, from, to));
    }

    void drop(int slot) {
        if (goods(slot) != null) orders.add(Orders.order(Orders.DROP, slot, 0));
    }

    void sell(int slot) {
        if (goods(slot) != null) orders.add(Orders.order(Orders.SELL, slot, 0));
    }

    /** {@code merchant} is its number in the level. */
    void trade(int merchant, int offer) {
        orders.add(Orders.order(Orders.TRADE, offer, merchant));
    }

    /** {@code table} is its number in the level. */
    void enchant(int slot, int table, int offer) {
        if (goods(slot) != null) orders.add(Orders.order(Orders.ENCHANT, slot, Orders.table(table, offer)));
    }

    /** What to say in a conversation, or {@link Story#LEAVE}. {@code turn} is the one of the line that it answers. */
    void answer(int answer, int turn) {
        orders.add(Orders.order(Orders.ANSWER, answer, turn));
    }

    /** What this player wants to be, when the server asked. */
    void hero(int kind) {
        orders.add(Orders.order(Orders.HERO, kind, 0));
    }

    /** Another team for a player: this one, or any of them for the host. */
    void team(int team, int player) {
        orders.add(Orders.order(Orders.TEAM, team, player & 63));
    }

    void ready(boolean now) {
        orders.add(Orders.order(Orders.TEAM, now ? Orders.READY : Orders.NOT_READY, 0));
    }

    /** The host does not wait. */
    void begin() {
        orders.add(Orders.order(Orders.TEAM, Orders.BEGIN, 0));
    }

    /** One of the improvements that are offered. {@code taken} is how many there were before. */
    void improve(int offer, int taken) {
        orders.add(Orders.order(Orders.BOON, offer, taken));
    }

    /** Puts on what is worn, takes off what already is, and brings anything else to the hand. */
    void use(int slot) {
        Goods goods = goods(slot);
        if (goods == null) return;
        if (slot >= Orders.WORN) {
            int free = free();
            if (free >= 0) move(slot, free);
        } else if (Bag.wornSlot(goods) >= 0) move(slot, Bag.wornSlot(goods));
        else if (slot < Orders.HANDS) hold(slot);
        else move(slot, held());
    }

    /** The first empty slot, with those at hand at the end, or -1. */
    private int free() {
        for (int i = 0; i < items.slots; i++) {
            int slot = (i + hands()) % items.slots;
            if (goods(slot) == null) return slot;
        }
        return -1;
    }

    void update(float seconds) {
        if (asked < 0 || unsent) return;
        waited += seconds;
        if (told() == asked || waited > PATIENCE) asked = -1;
    }

    /** What goes in the next command. Call it only when that command does leave. */
    int next() {
        int buttons = unsent ? Orders.hold(asked) : 0;
        unsent = false;
        // An empty command goes between two equal orders.
        last = orders.isEmpty() || orders.peek() == last ? 0 : orders.remove();
        return buttons | last;
    }
}
