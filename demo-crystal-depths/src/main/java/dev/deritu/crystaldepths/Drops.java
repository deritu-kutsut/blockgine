package dev.deritu.crystaldepths;

import java.util.BitSet;
import java.util.List;
import java.util.Random;
import java.util.function.ToDoubleFunction;

/** What falls from enemies and barrels. Anything can, but what is of use comes more often, and what is good comes further in. */
final class Drops {
    private Drops() {}

    /** The price that is no longer common: more in each room and at each depth. */
    static float luck(int room, int depth) {
        return 8 + 5 * room + 12 * depth;
    }

    static boolean isGear(Goods goods) {
        return switch (goods.use) {
            case WEAPON, BOW, WEAR, SHIELD, TOTEM -> true;
            default -> false;
        };
    }

    static boolean isMeal(Goods goods) {
        return goods.use == Goods.Use.EAT || goods.use == Goods.Use.DRINK;
    }

    /** Two of the drinks are for throwing. */
    static boolean isThrown(Goods goods) {
        return goods.use == Goods.Use.THROW || Powers.TOSSES.containsKey(goods.name());
    }

    /** What flies and does more than hurt, and the arrows. */
    static boolean isCharge(Goods goods) {
        return goods.use == Goods.Use.THROW && (Powers.isArrow(goods) || Powers.TOSSES.containsKey(goods.name()));
    }

    /** {@code known} is what the player already had: the rest is more likely, or a collection would never end. */
    static Goods pick(Random random, float luck, BitSet known) {
        float kind = random.nextFloat();
        if (kind < 0.25f) return pick(random, goods -> isGear(goods) ? good(goods, luck) : 0);
        if (kind < 0.45f) return pick(random, goods -> isMeal(goods) ? good(goods, luck) : 0);
        if (kind < 0.6f) return pick(random, goods -> isCharge(goods) ? good(goods, luck) * (Powers.isArrow(goods) ? 8 : 1) : 0);
        return pick(random, goods -> anything(goods, luck, known));
    }

    /** The same item with something inside, when it is one that has it. */
    static Ware filled(Random random, Goods goods) {
        List<Brew> can = !Brew.fits(goods) ? List.of() : goods.name().equals("potion") ? Brew.DRUNK : isThrown(goods) && !Powers.isArrow(goods) ? Brew.THROWN : Brew.SHOT;
        if (can.isEmpty()) return Ware.of(goods);
        // Half of what is not for arrows heals, as before there was anything else.
        Brew brew = can != Brew.SHOT && random.nextBoolean() ? Brew.HEALING : can.get(random.nextInt(can.size()));
        return new Ware(goods, brew.ordinal() + 1);
    }

    /** Something of a boss, with enchantments. {@code depth} is how deep. */
    static Ware enchanted(Random random, float luck, int depth) {
        Goods goods = pick(random, each -> isGear(each) && Enchant.any(each) ? good(each, luck) : 0);
        return Enchanting.roll(random, goods, Math.min(30, 8 + 3 * depth));
    }

    private static double good(Goods goods, float luck) {
        float worth = Powers.price(goods) / luck;
        return 1 / (1 + worth * worth);
    }

    /** Never 0. */
    static double anything(Goods goods, float luck, BitSet known) {
        return (known.get(goods.number) ? 0.25 : 1) / (1 + Powers.price(goods) / luck);
    }

    private static Goods pick(Random random, ToDoubleFunction<Goods> weight) {
        double all = 0;
        for (Goods goods : Goods.all()) all += weight.applyAsDouble(goods);
        double at = random.nextDouble() * all;
        Goods last = null;
        for (Goods goods : Goods.all()) {
            double own = weight.applyAsDouble(goods);
            if (own <= 0) continue;
            last = goods;
            if ((at -= own) < 0) break;
        }
        return last;
    }

    /** How many come together. */
    static int count(Random random, Goods goods) {
        int most = Powers.isArrow(goods) ? 12 : isGear(goods) || goods.rarity > 1 ? 1 : isMeal(goods) || isCharge(goods) ? 3 : 4;
        return Math.min(goods.stack, Powers.isArrow(goods) ? 5 + random.nextInt(most) : 1 + random.nextInt(most));
    }
}
