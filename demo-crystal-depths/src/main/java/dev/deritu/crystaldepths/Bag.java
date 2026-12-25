package dev.deritu.crystaldepths;

import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;

/**
 * What a player carries and wears, in the slots of {@link Orders}. Every change goes through here and leaves it possible: no
 * order, whatever its numbers are, creates or loses an item.
 */
final class Bag {
    /** Longer than any bag with one item in each slot. */
    private static final int MAX_TEXT = 8000;
    private static final String[] ITEM = new String[Orders.SLOTS], MANY = new String[Orders.SLOTS], WITH = new String[Orders.SLOTS];

    static {
        for (int slot = 0; slot < Orders.SLOTS; slot++) {
            ITEM[slot] = "bag" + slot;
            MANY[slot] = "many" + slot;
            WITH[slot] = "with" + slot;
        }
    }

    private final int[] items = new int[Orders.SLOTS], many = new int[Orders.SLOTS];
    /** What each one carries, see {@link Ware}. */
    private final int[] with = new int[Orders.SLOTS];
    private int held, enchanted;
    /** Own items that the game does not have now, as in {@link #text}. Nobody sees them, but they come back when the game has them again. */
    private final Map<Integer, String> gone = new TreeMap<>();
    /** What its numbers mean. */
    private final Items all;
    /** What a save had and has no place in this game. Whoever reads it says what becomes of it. */
    private final Map<Ware, Integer> spilled = new LinkedHashMap<>();

    Bag(Items all) {
        this.all = all;
    }

    /** What a hero begins with. {@code sword}: the one of the chest, for levels that give it from the beginning and for saves from before there were items. */
    static Bag start(boolean sword) {
        return start(sword, Items.USUAL);
    }

    static Bag start(boolean sword, Items all) {
        Bag bag = new Bag(all);
        bag.add(Goods.of(sword ? "diamond_sword" : "stone_sword"), 1);
        bag.add(Goods.of("bread"), 3);
        return bag;
    }

    /**
     * The slot in the hand and how many times something was enchanted, and then the slot, the name, the number and what it carries of each thing.
     * What is 0 or nothing is left out. Names, because numbers change with each Minecraft.
     */
    String text() {
        StringBuilder text = new StringBuilder().append(held);
        if (enchanted > 0) text.append(' ').append(enchanted);
        for (int slot = 0; slot < items.length; slot++) {
            if (many[slot] == 0) continue;
            text.append(';').append(slot).append(' ').append(at(slot).name()).append(' ').append(many[slot]);
            if (with[slot] != 0) text.append(' ').append(ware(slot).words());
        }
        // In another place when there is something else now. A full bag has no room for them.
        BitSet taken = new BitSet();
        for (int slot = 0; slot < items.length; slot++) if (many[slot] > 0) taken.set(slot);
        for (Map.Entry<Integer, String> one : gone.entrySet()) {
            int slot = taken.get(one.getKey()) ? taken.nextClearBit(0) : one.getKey();
            if (slot >= Orders.BAG && slot != one.getKey()) continue;
            taken.set(slot);
            text.append(';').append(slot).append(' ').append(one.getValue());
        }
        return text.toString();
    }

    /** With only the items of Minecraft. */
    static Bag read(String text) {
        return read(text, Items.USUAL);
    }

    /** What a save says, as clean as can be without knowing the game: its own items stay as {@link #gone}, because only its level says which ones there are. */
    static String checked(String text) {
        return read(text).text();
    }

    /** From a file that anybody may have edited: what cannot be is left out. Null is the bag of a new hero. */
    static Bag read(String text, Items all) {
        if (text == null) return start(false, all);
        Bag bag = new Bag(all);
        String[] parts = text.substring(0, Math.min(text.length(), MAX_TEXT)).split(";");
        String[] first = parts[0].split(" ");
        bag.hold(first.length == 0 ? -1 : Ware.number(first[0]));
        bag.enchanted = first.length == 2 ? Math.max(0, Ware.number(first[1])) : 0;
        for (int i = 1; i < parts.length; i++) {
            String[] words = parts[i].split(" ");
            if (words.length != 3 && words.length != 4) continue;
            int slot = Ware.number(words[0]), count = Ware.number(words[2]);
            // Without its namespace it is one of Minecraft, whatever the game calls its own.
            Goods goods = words[1].startsWith(Items.OWN) ? all.find(words[1]) : Goods.of(words[1]);
            if (goods == null && words[1].startsWith(Items.OWN)) bag.remember(slot, words[1].substring(Items.OWN.length()), count, words.length == 4 ? words[3] : "");
            if (goods == null || count < 1 || slot < 0 || slot >= Orders.SLOTS || bag.many[slot] > 0 || !fits(goods, slot)) continue;
            if (!bag.open(slot)) {
                bag.spilled.merge(words.length == 4 ? Ware.read(goods, words[3]) : Ware.of(goods), Math.min(count, goods.stack), Integer::sum);
                continue;
            }
            bag.items[slot] = goods.number;
            bag.with[slot] = words.length == 4 ? Ware.read(goods, words[3]).extra() : 0;
            bag.many[slot] = slot < Orders.WORN ? Math.min(count, goods.stack) : 1;
        }
        // The rules of the game may have less room than when it was saved.
        bag.spilled.replaceAll((ware, count) -> count - bag.add(ware, count));
        bag.spilled.values().removeIf(count -> count == 0);
        return bag;
    }

    private void remember(int slot, String name, int count, String extra) {
        String key = Items.key(name);
        if (key.isEmpty() || key.length() > GameItem.MAX_NAME || count < 1 || count > 64 || slot < 0 || slot >= Orders.SLOTS || gone.containsKey(slot)) return;
        gone.put(slot, Items.OWN + key + " " + count + (extra.matches("[a-z_*+0-9]{1,100}") ? " " + extra : ""));
    }

    Map<Ware, Integer> spilled() {
        return spilled;
    }

    /** Whether this game has that slot. */
    private boolean open(int slot) {
        return slot < Orders.WORN ? slot < all.slots : all.slots > 0;
    }

    /** Null when the slot is empty. */
    Goods at(int slot) {
        return all.at(items[slot]);
    }

    /** The same with what it carries. */
    Ware ware(int slot) {
        return many[slot] == 0 ? null : new Ware(at(slot), with[slot]);
    }

    /** How many times this player enchanted something, as far as a number of the server keeps exact. */
    int enchanted() {
        return enchanted & Enchanting.COUNTED;
    }

    int many(int slot) {
        return many[slot];
    }

    int held() {
        return held;
    }

    Goods inHand() {
        return at(held);
    }

    void hold(int slot) {
        if (slot >= 0 && slot < Math.min(Orders.HANDS, all.slots)) held = slot;
    }

    Look look() {
        int w = Orders.WORN, enchanted = 0;
        for (int i = 0; i < 6; i++) {
            Ware ware = ware(i == 0 ? held : w + i - 1);
            if (ware != null && ware.enchanted()) enchanted |= 1 << i;
        }
        return new Look(items[held], items[w], items[w + 1], items[w + 2], items[w + 3], items[w + 4], enchanted);
    }

    /** Whether it can be in that slot. Anything can be in the bag, and the totem goes in the other hand. */
    static boolean fits(Goods goods, int slot) {
        return slot < Orders.WORN || slot == wornSlot(goods);
    }

    /** Where it is worn, or -1. */
    static int wornSlot(Goods goods) {
        Goods.Worn worn = goods.use == Goods.Use.TOTEM ? Goods.Worn.OFFHAND : goods.worn;
        return worn == null ? -1 : Orders.WORN + worn.ordinal();
    }

    private boolean same(int slot, Ware ware) {
        return items[slot] == ware.goods().number && with[slot] == ware.extra();
    }

    /** The first empty slot, or -1. */
    int free() {
        for (int slot = 0; slot < all.slots; slot++) if (many[slot] == 0) return slot;
        return -1;
    }

    /** How many more of it fit in the bag. */
    int room(Ware ware) {
        int room = 0;
        for (int slot = 0; slot < all.slots; slot++) if (many[slot] == 0 || same(slot, ware)) room += ware.goods().stack - many[slot];
        return room;
    }

    int add(Goods goods, int count) {
        return add(Ware.of(goods), count);
    }

    /** Puts it with what is the same and then in empty slots. Returns how many went in. */
    int add(Ware ware, int count) {
        int left = count;
        for (int pass = 0; pass < 2; pass++) {
            for (int slot = 0; slot < all.slots && left > 0; slot++) {
                if (pass == 0 ? many[slot] == 0 || !same(slot, ware) : many[slot] > 0) continue;
                int part = Math.min(left, ware.goods().stack - many[slot]);
                put(slot, ware, many[slot] + part);
                left -= part;
            }
        }
        return count - left;
    }

    /** Takes some away. Returns how many there were to take. */
    int take(int slot, int count) {
        int part = Math.min(count, many[slot]);
        if (part > 0) put(slot, ware(slot), many[slot] - part);
        return part;
    }

    private void put(int slot, Ware ware, int count) {
        items[slot] = count == 0 ? 0 : ware.goods().number;
        with[slot] = count == 0 ? 0 : ware.extra();
        many[slot] = count;
    }

    /** How many there are of just that, without what is worn. */
    int count(Ware ware) {
        int count = 0;
        for (int slot = 0; slot < Orders.BAG; slot++) if (many[slot] > 0 && same(slot, ware)) count += many[slot];
        return count;
    }

    /** How many there are, with any enchantment, counting what is worn. */
    int count(Goods goods) {
        int count = 0;
        for (int slot = 0; slot < Orders.SLOTS; slot++) if (many[slot] > 0 && items[slot] == goods.number) count += many[slot];
        return count;
    }

    /** Takes them out of any slots, what is worn last, or nothing when there are not so many. */
    boolean spend(Goods goods, int count) {
        if (count(goods) < count) return false;
        for (int slot = 0; slot < Orders.SLOTS; slot++) if (many[slot] > 0 && items[slot] == goods.number) count -= take(slot, count);
        return true;
    }

    /** Takes just that out of any slots, the last ones first, or nothing when there are not so many. */
    boolean spend(Ware ware, int count) {
        if (count(ware) < count) return false;
        for (int slot = Orders.BAG - 1; slot >= 0; slot--) if (many[slot] > 0 && same(slot, ware)) count -= take(slot, count);
        return true;
    }

    /** The same without what is worn, which nobody gives away by talking. */
    int carried(Goods goods) {
        int count = 0;
        for (int slot = 0; slot < Orders.BAG; slot++) if (many[slot] > 0 && at(slot) == goods) count += many[slot];
        return count;
    }

    /** Takes some of an item away, those without enchantments first. */
    void lose(Goods goods, int count) {
        for (boolean plain : new boolean[] {true, false}) {
            for (int slot = Orders.BAG - 1; slot >= 0 && count > 0; slot--) if (many[slot] > 0 && at(slot) == goods && (!plain || !ware(slot).enchanted())) count -= take(slot, count);
        }
    }

    /** Puts all of it in the bag, or nothing when it does not fit. */
    boolean receive(Ware ware, int count) {
        return room(ware) >= count && add(ware, count) == count;
    }

    /** Changes a plain item into the same one with enchantments, and spends the lapis lazuli that it takes. False when it cannot be. */
    boolean enchant(int slot, Ware into, int lapis) {
        Ware now = slot < 0 || slot >= Orders.SLOTS ? null : ware(slot);
        if (!Enchanting.takes(now) || into == null || into.goods() != now.goods() || !into.enchanted() || !spend(Ware.of(Enchanting.LAPIS), lapis)) return false;
        with[slot] = into.extra();
        if (enchanted < Integer.MAX_VALUE) enchanted++;
        return true;
    }

    /** Joins what is the same and swaps the rest. Only one of each thing is worn. False when it cannot be. */
    boolean move(int from, int to) {
        if (from < 0 || to < 0 || from >= Orders.SLOTS || to >= Orders.SLOTS || from == to || many[from] == 0 || !open(to)) return false;
        Ware ware = ware(from), other = ware(to);
        if (!fits(ware.goods(), to)) return false;
        int limit = to < Orders.WORN ? ware.goods().stack : 1;
        if (other == null || other.equals(ware)) {
            int part = Math.min(many[from], limit - many[to]);
            if (part <= 0) return false;
            put(to, ware, many[to] + part);
            take(from, part);
            return true;
        }
        if (many[from] <= limit && fits(other.goods(), from) && (from < Orders.WORN || many[to] == 1)) {
            int count = many[from];
            put(from, other, many[to]);
            put(to, ware, count);
            return true;
        }
        // One out of several is put on: what was worn needs a place of its own.
        if (to < Orders.WORN || room(other) == 0) return false;
        add(other, 1);
        put(to, ware, 1);
        take(from, 1);
        return true;
    }

    /** The first slot of the bag with something like that, or -1. */
    int find(Predicate<Goods> wanted) {
        for (int slot = 0; slot < Orders.BAG; slot++) if (many[slot] > 0 && wanted.test(at(slot))) return slot;
        return -1;
    }

    int armor() {
        int armor = 0;
        for (int slot = Orders.WORN; slot < Orders.SLOTS; slot++) if (many[slot] > 0) armor += Powers.armor(at(slot));
        return armor;
    }

    /** Health that the own items of the game add while they are worn. */
    float health() {
        float health = 0;
        for (int slot = Orders.WORN; slot < Orders.SLOTS; slot++) if (many[slot] > 0 && at(slot).own != null) health += at(slot).own.health;
        return Math.min(1000, health);
    }

    /** How fast they let walk, next to the usual. */
    float pace() {
        float pace = 1;
        for (int slot = Orders.WORN; slot < Orders.SLOTS; slot++) if (many[slot] > 0 && at(slot).own != null) pace *= at(slot).own.pace;
        return Math.clamp(pace, 0.5f, 2);
    }

    /** The levels that all that is worn has of an enchantment. */
    int worn(Enchant enchant) {
        int level = 0;
        for (int slot = Orders.WORN; slot < Orders.SLOTS; slot++) if (many[slot] > 0) level += ware(slot).level(enchant);
        return level;
    }

    void stats(Map<String, Float> out) {
        out.put("held", (float) held);
        out.put("armor", (float) armor());
        out.put("enchanted", (float) enchanted());
        for (int slot = 0; slot < items.length; slot++) {
            if (many[slot] == 0) continue;
            out.put(ITEM[slot], (float) items[slot]);
            out.put(MANY[slot], (float) many[slot]);
            if (with[slot] != 0) out.put(WITH[slot], (float) with[slot]);
        }
    }
}
