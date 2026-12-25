package dev.deritu.crystaldepths;

/**
 * What a player asks of the bag, inside the buttons of an {@link dev.deritu.blockgine.net.InputCommand}: bits 0 to 4, 24 and 26 are the buttons of
 * {@link CrystalDepthsGame}, 5 to 8 the slot to hold, 28 to 31 how far the pointer is, see {@link #pointer}, 9, 10, 23 and 25 what to do, 11 to 16 the slot it is done to and 17 to 22 where it goes.
 *
 * <p>Slots: 0 to 8 are at hand, 9 to 35 are the rest of the bag, and from {@link #WORN} what is worn, in the order of {@link Goods.Worn}. In the
 * numbers that the server sends to each player, {@code bag<slot>} is a {@link Goods#number} and {@code many<slot>} how many there are, both missing
 * when it is empty, {@code with<slot>} is {@link Ware#extra} where there is any, and {@code held} is the slot in the hand.
 */
public final class Orders {
    public static final int HANDS = 9, BAG = 36, WORN = BAG, SLOTS = WORN + Goods.Worn.values().length;
    /** {@code MOVE} swaps, or joins what is the same. {@code DROP} throws one to the floor and {@code SELL} gives all of it for coins. */
    public static final int NOTHING = 0, MOVE = 1, DROP = 2, SELL = 3;
    /** {@code TRADE} takes the offer {@code from} of the villager number {@code to} of the level. {@code ENCHANT} gives the item of a slot what {@link #table} says. */
    public static final int TRADE = 4, ENCHANT = 5;
    /** {@code HERO} is the answer to what kind of hero to be: the one number {@code from}. {@code BOON} takes the improvement {@code from}, when {@code to} were chosen before, see {@link Growth}. */
    public static final int HERO = 6, BOON = 7;
    /** {@code ANSWER} is what somebody says in a conversation: the answer {@code from}, or {@link Story#LEAVE}, to the line of the turn {@code to}. */
    public static final int ANSWER = 8;
    /**
     * {@code TEAM} is of a match between teams: with a team in {@code from}, from 1, it takes there the player {@code to}, by the last six bits of the number.
     * The others say that they are ready or not, and that it begins without waiting for more, which only the host can.
     */
    public static final int TEAM = 9, READY = 5, NOT_READY = 6, BEGIN = 7;
    /** The bits of what to do, and to what. */
    static final int WHOLE = 0xFFFE00 | 1 << 25;
    /** Villagers and tables that a level may have, so that each one has a number in an order. */
    static final int MERCHANTS = 64, TABLES = 16;

    static final float FURTHEST = 12, STEP = FURTHEST / 15;

    private Orders() {}

    /** Takes the slot from 0 to 8 in the hand. */
    public static int hold(int slot) {
        return (slot + 1) << 5;
    }

    public static int order(int what, int from, int to) {
        return (what & 3) << 9 | from << 11 | to << 17 | (what >> 2 & 1) << 23 | (what >> 3 & 1) << 25;
    }

    /** Where an {@link #ENCHANT} goes: which table of the level, and which of its offers. */
    static int table(int table, int offer) {
        return table << 2 | offer;
    }

    /** Metres from the hero to the pointer, for an ability that happens there. Up to {@link #FURTHEST}, and in steps, because there is little room. */
    static int pointer(float metres) {
        return Math.clamp(Math.round(metres / STEP), 1, 15) << 28;
    }

    /** What {@link #pointer} wrote, or 0 without it. */
    static float pointed(int buttons) {
        return (buttons >>> 28) * STEP;
    }

    /** From 0 to 8, or -1 when it stays. */
    public static int held(int buttons) {
        int slot = (buttons >> 5 & 15) - 1;
        return slot < HANDS ? slot : -1;
    }

    public static int what(int buttons) {
        return buttons >> 9 & 3 | (buttons >> 23 & 1) << 2 | (buttons >> 25 & 1) << 3;
    }

    /** It may be out of the bag. */
    public static int from(int buttons) {
        return buttons >> 11 & 63;
    }

    /** It may be out of the bag. */
    public static int to(int buttons) {
        return buttons >> 17 & 63;
    }
}
