package dev.deritu.crystaldepths;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** What an enchanting table offers: always the same for the same table, item and player, until the player takes one. Server and clients ask here. */
final class Enchanting {
    static final int OFFERS = 3, COUNTED = (1 << 20) - 1;
    static final Goods LAPIS = Goods.of("lapis_lazuli");
    /** The strength with which every enchantment may reach its highest level. */
    private static final int FULL = 30;
    private static final int[] PRICE = {10, 25, 45}, DEARER = {3, 6, 10};

    private Enchanting() {}

    /** Coins of the offer {@code index}, from 0. It also takes one lapis lazuli more than its index. */
    static int price(int index, int power) {
        return PRICE[index] + DEARER[index] * power;
    }

    static int lapis(int index) {
        return index + 1;
    }

    /** One plain thing at a time, as in Minecraft. */
    static boolean takes(Ware ware) {
        return ware != null && ware.extra() == 0 && ware.goods().stack == 1 && Enchant.any(ware.goods());
    }

    /** What the item would be, or null when it cannot be. {@code before} is how many times this player enchanted something. */
    static Ware offer(Enchanter table, int before, Ware ware, int index) {
        if (!takes(ware) || index < 0 || index >= OFFERS) return null;
        Random random = new Random(mix(mix(mix(table.seed, before), ware.goods().own == null ? ware.goods().number : ware.goods().id.hashCode()), index));
        return roll(random, ware.goods(), 4 + 6 * index + 3 * table.power);
    }

    /** An item with one enchantment or more. {@code strength} goes from 1 to 30, as the levels that Minecraft asks for. */
    static Ware roll(Random random, Goods goods, int strength) {
        Ware ware = Ware.of(goods);
        for (int i = 0; i < Enchant.MOST && (i == 0 || random.nextFloat() < strength / 60f / i); i++) {
            Ware now = ware;
            List<Enchant> can = new ArrayList<>();
            for (Enchant enchant : Enchant.values()) if (enchant.fits(goods) && now.enchants().stream().allMatch(enchant::with)) can.add(enchant);
            if (can.isEmpty()) break;
            int at = random.nextInt(can.stream().mapToInt(enchant -> enchant.weight).sum());
            Enchant chosen = can.getFirst();
            for (Enchant enchant : can) {
                chosen = enchant;
                if ((at -= enchant.weight) < 0) break;
            }
            ware = ware.with(chosen, Math.clamp(Math.round(chosen.most * strength * (0.7f + 0.4f * random.nextFloat()) / FULL), 1, chosen.most));
        }
        return ware;
    }

    /** Numbers that follow each other give very different ones. */
    static long mix(long seed, long more) {
        long z = seed * 0x9E3779B97F4A7C15L + more + 0x632BE59BD9B4E019L;
        z = (z ^ z >>> 30) * 0xBF58476D1CE4E5B9L;
        z = (z ^ z >>> 27) * 0x94D049BB133111EBL;
        return z ^ z >>> 31;
    }
}
