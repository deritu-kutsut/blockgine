package dev.deritu.crystaldepths;

import java.util.Locale;

/**
 * The enchantments of Minecraft that do something in these rules, with their names and levels. An item has at most {@link #MOST}, and they
 * travel in one number, see {@link Ware}. The order is part of that number: a new one goes at the end.
 */
enum Enchant {
    SHARPNESS(5, 10), SMITE(5, 5), BANE_OF_ARTHROPODS(5, 5), KNOCKBACK(2, 5), FIRE_ASPECT(2, 2), LOOTING(3, 2), SWEEPING_EDGE(3, 2), POWER(5, 10), PUNCH(2, 2), FLAME(1, 2), QUICK_CHARGE(3, 5),
    PROTECTION(4, 10), THORNS(3, 1);

    static final int MOST = 3;
    /** Bits of the number of one and of its level. */
    private static final int KIND = 4, LEVEL = 3;
    /** Coins for each level when the item is sold. The table always asks for more, see {@link Enchanting#price}. */
    static final int WORTH = 3;

    /** The highest level, and how often it comes next to the others, both as in Minecraft. */
    final int most, weight;
    /** The name that Minecraft gives it, without the namespace. */
    final String id = name().toLowerCase(Locale.ROOT);

    Enchant(int most, int weight) {
        this.most = most;
        this.weight = weight;
    }

    /** Null when there is none. */
    static Enchant of(String id) {
        for (Enchant enchant : values()) if (enchant.id.equals(id)) return enchant;
        return null;
    }

    boolean fits(Goods goods) {
        if (goods.own != null) return goods.own.enchants && switch (this) {
            case SHARPNESS, SMITE, BANE_OF_ARTHROPODS, KNOCKBACK, FIRE_ASPECT, LOOTING, SWEEPING_EDGE -> goods.use == Goods.Use.WEAPON;
            case POWER, PUNCH, FLAME, QUICK_CHARGE -> goods.use == Goods.Use.BOW;
            case PROTECTION, THORNS -> goods.use == Goods.Use.WEAR && goods.armor > 0;
        };
        return switch (this) {
            case SHARPNESS, SMITE, BANE_OF_ARTHROPODS, KNOCKBACK, FIRE_ASPECT, LOOTING -> goods.use == Goods.Use.WEAPON;
            case SWEEPING_EDGE -> goods.use == Goods.Use.WEAPON && goods.name().endsWith("_sword");
            case POWER, PUNCH, FLAME -> goods.name().equals("bow");
            case QUICK_CHARGE -> goods.name().equals("crossbow");
            case PROTECTION, THORNS -> goods.use == Goods.Use.WEAR && goods.armor > 0;
        };
    }

    /** One item has only one of those that make its blows stronger. */
    boolean with(Enchant other) {
        return other != this && !(ordinal() <= BANE_OF_ARTHROPODS.ordinal() && other.ordinal() <= BANE_OF_ARTHROPODS.ordinal());
    }

    /** Whether any goes on this item. */
    static boolean any(Goods goods) {
        for (Enchant enchant : values()) if (enchant.fits(goods)) return true;
        return false;
    }

    /** The level that a number has of this one, or 0. */
    int level(int all) {
        for (int i = 0; i < MOST; i++, all >>>= KIND + LEVEL) if ((all & (1 << KIND) - 1) == ordinal() + 1) return all >> KIND & (1 << LEVEL) - 1;
        return 0;
    }

    /** The number with another one, or the same when it cannot have it. They are kept in order, so two equal items have equal numbers. */
    static int with(Goods goods, int all, Enchant wanted, int level) {
        if (!wanted.fits(goods) || level < 1) return all;
        int out = 0, many = 0;
        for (Enchant each : values()) {
            int own = each == wanted ? Math.min(level, wanted.most) : each.level(all);
            if (own == 0) continue;
            if (each != wanted && !each.with(wanted) || many == MOST) return all;
            out |= (each.ordinal() + 1 | own << KIND) << many++ * (KIND + LEVEL);
        }
        return out;
    }

    /** The same number without what this item cannot have. */
    static int checked(Goods goods, int all) {
        int out = 0;
        for (Enchant each : values()) if (each.level(all) > 0) out = with(goods, out, each, each.level(all));
        return out;
    }
}
