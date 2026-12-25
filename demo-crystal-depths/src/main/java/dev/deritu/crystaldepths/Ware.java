package dev.deritu.crystaldepths;

import java.util.ArrayList;
import java.util.List;

/**
 * An item with what it carries: enchantments, or what a potion has inside. Two of them go together only when they are the same in all.
 * {@code extra} is 0 for a plain item, and otherwise up to {@link Enchant#MOST} enchantments of seven bits each, or one more than the number of a
 * {@link Brew}. It always fits in the bits that a number of the server keeps exact.
 */
public record Ware(Goods goods, int extra) {
    /** What cannot be is left out, whoever says it. */
    public Ware {
        extra = Brew.fits(goods) ? extra < 0 || extra > Brew.values().length ? 0 : extra : extra == 0 ? 0 : Enchant.checked(goods, extra);
    }

    static Ware of(Goods goods) {
        return goods == null ? null : new Ware(goods, 0);
    }

    static Ware of(String id) {
        return of(Goods.of(id));
    }

    static Ware of(String id, Brew brew) {
        return new Ware(Goods.of(id), brew.ordinal() + 1);
    }

    Ware with(Enchant enchant, int level) {
        return Brew.fits(goods) ? this : new Ware(goods, Enchant.with(goods, extra, enchant, level));
    }

    /** The number of the item, and what it carries after a point. */
    String code() {
        return extra == 0 ? "" + goods.number : goods.number + "." + extra;
    }

    /** One of Minecraft. Null when it is not one. */
    static Ware read(String code) {
        return Items.USUAL.ware(code);
    }

    /** -1 when it is not a number. */
    static int number(String text) {
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** What it carries, by its names, for a save. Empty for a plain item. */
    String words() {
        if (brew() != null) return brew().id;
        StringBuilder words = new StringBuilder();
        for (Enchant enchant : enchants()) words.append(words.isEmpty() ? "" : "+").append(enchant.id).append('*').append(level(enchant));
        return words.toString();
    }

    static Ware read(Goods goods, String words) {
        Brew brew = Brew.fits(goods) ? Brew.of(words) : null;
        if (brew != null) return new Ware(goods, brew.ordinal() + 1);
        Ware ware = of(goods);
        for (String word : words.split("\\+")) {
            int star = word.indexOf('*');
            Enchant enchant = star < 0 ? null : Enchant.of(word.substring(0, star));
            if (enchant != null) ware = ware.with(enchant, number(word.substring(star + 1)));
        }
        return ware;
    }

    /** Null when it is no potion, or one with nothing inside. */
    Brew brew() {
        return extra == 0 || !Brew.fits(goods) ? null : Brew.values()[extra - 1];
    }

    int level(Enchant enchant) {
        return extra == 0 || Brew.fits(goods) ? 0 : enchant.level(extra);
    }

    List<Enchant> enchants() {
        List<Enchant> all = new ArrayList<>();
        for (Enchant enchant : Enchant.values()) if (level(enchant) > 0) all.add(enchant);
        return all;
    }

    boolean enchanted() {
        return extra != 0 && !Brew.fits(goods);
    }

    /** As in Minecraft: what is enchanted is at least rare. */
    int rarity() {
        return !enchanted() ? goods.rarity : goods.rarity < 2 ? 2 : 3;
    }

    /** The coins that one gives when it is sold. */
    public int price() {
        int price = Powers.price(goods);
        if (brew() != null) return price + brew().worth();
        for (Enchant enchant : enchants()) price += Enchant.WORTH * level(enchant);
        return price;
    }
}
