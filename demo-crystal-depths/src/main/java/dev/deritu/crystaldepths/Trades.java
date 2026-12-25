package dev.deritu.crystaldepths;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * What a villager buys and sells: always the same for the same {@link Merchant}, so the clients know it from the level and only hear how many are
 * left. A villager asks at least {@link #ASKS} times what the bag gives for something and pays at most {@link #PAYS} times that, so nothing that
 * was bought can be sold for more.
 */
final class Trades {
    static final int MOST = 7;
    /** Coins next to {@link Ware#price}. */
    static final float ASKS = 2.5f, PAYS = 1.5f;
    private static final int BUYS = 2;
    /** Times that a villager sells something of the game, if several fit in a slot. */
    private static final int STOCK = 5;

    /** {@code buys}: the villager takes {@code many} of the ware and gives the coins. Otherwise it is the other way round. {@code stock} is how many times. */
    record Offer(boolean buys, Ware ware, int many, int coins, int stock) {}

    /** {@code wants} are what it buys, and {@code has} what it sells: each one with the level from which it has it. */
    private record Shop(List<String> wants, List<String> has) {}

    private static final Map<String, Shop> SHOPS = Map.of(
            "armorer", shop("coal*8,iron_ingot*4,gold_ingot*3,copper_ingot*6,leather*4,netherite_scrap*1",
                    "1 iron_helmet,1 iron_chestplate,1 iron_leggings,1 iron_boots,1 chainmail_chestplate,2 shield,3 diamond_helmet,3 diamond_boots,4 diamond_leggings,4 diamond_chestplate,5 netherite_helmet,5 netherite_boots"),
            "weaponsmith", shop("coal*8,iron_ingot*4,flint*6,diamond*1,blaze_rod*2,echo_shard*2",
                    "1 iron_sword,1 iron_axe,1 stone_axe,2 golden_sword,2 iron_spear,3 diamond_sword,3 diamond_axe,3 diamond_spear,4 trident,5 netherite_sword,5 netherite_axe"),
            "fletcher", shop("stick*16,flint*6,feather*8,string*8,bone*6,gunpowder*4",
                    "1 bow,1 arrow*16,1 crossbow,2 spectral_arrow*8,2 tipped_arrow*8,3 tipped_arrow*12,3 firework_rocket*3"),
            "cleric", shop("rotten_flesh*8,gold_ingot*3,spider_eye*3,bone*6,slime_ball*4,ender_pearl*2",
                    "1 potion,1 splash_potion,1 potion,2 ender_pearl*2,2 experience_bottle*2,3 lingering_potion,3 splash_potion,5 totem_of_undying"),
            "farmer", shop("wheat*12,potato*8,carrot*8,beetroot*8,pumpkin*4,emerald*2",
                    "1 bread*4,1 apple*4,1 cookie*8,1 pumpkin_pie*2,2 honey_bottle,2 milk_bucket,3 golden_carrot*3,4 golden_apple,5 enchanted_golden_apple"),
            "butcher", shop("porkchop*4,beef*4,chicken*4,rabbit*4,mutton*4,emerald*2",
                    "1 cooked_chicken*4,1 cooked_porkchop*3,1 cooked_mutton*3,2 cooked_beef*3,2 rabbit_stew,3 golden_carrot*3,4 golden_apple"));

    /** Those of Minecraft that have something for a dungeon. */
    static final List<String> PROFESSIONS = List.of("weaponsmith", "armorer", "fletcher", "cleric", "farmer", "butcher");

    private Trades() {}

    private static Shop shop(String wants, String has) {
        return new Shop(List.of(wants.split(",")), List.of(has.split(",")));
    }

    /** The same with what the author of the game gave it, in the place of the last ones when there are too many. */
    static List<Offer> of(Merchant merchant, Items items) {
        List<Offer> own = new ArrayList<>();
        for (Items.Thing thing : items.list(merchant.sells)) {
            // Those of Minecraft have the price of always.
            if (thing.goods() == null || own.size() == MOST) continue;
            Goods goods = thing.goods();
            int coins = goods.own == null ? (int) Math.ceil(thing.many() * Powers.price(goods) * ASKS) : thing.many() * goods.own.price;
            own.add(new Offer(false, Ware.of(goods), thing.many(), coins, goods.stack == 1 ? 1 : STOCK));
        }
        List<Offer> all = of(merchant);
        if (own.isEmpty()) return all;
        List<Offer> both = new ArrayList<>(all.subList(0, Math.min(all.size(), MOST - own.size())));
        both.addAll(own);
        return List.copyOf(both);
    }

    /** At most {@link #MOST}. First what it buys. */
    static List<Offer> of(Merchant merchant) {
        Merchant real = merchant.checked();
        Shop shop = SHOPS.get(real.profession);
        Random random = new Random(Enchanting.mix(Enchanting.mix(real.seed, real.level), PROFESSIONS.indexOf(real.profession)));
        List<Offer> offers = new ArrayList<>();
        for (String line : some(random, shop.wants, BUYS)) offers.add(offer(random, line, real, true));
        // Enchanting asks for it, so there is always somebody who has it.
        if (real.profession.equals("cleric")) offers.add(offer(random, "lapis_lazuli*3", real, false));
        List<String> has = shop.has.stream().filter(line -> line.charAt(0) - '0' <= real.level).map(line -> line.substring(2)).toList();
        for (String line : some(random, has, Math.min(MOST, BUYS + 2 + real.level) - offers.size())) offers.add(offer(random, line, real, false));
        return List.copyOf(offers);
    }

    private static List<String> some(Random random, List<String> lines, int many) {
        List<String> left = new ArrayList<>(lines), out = new ArrayList<>();
        while (out.size() < many && !left.isEmpty()) out.add(left.remove(random.nextInt(left.size())));
        return out;
    }

    private static Offer offer(Random random, String line, Merchant merchant, boolean buys) {
        int star = line.indexOf('*'), many = star < 0 ? 1 : Integer.parseInt(line.substring(star + 1));
        Goods goods = Goods.of(star < 0 ? line : line.substring(0, star));
        if (goods == null) throw new IllegalStateException("There is no item called " + line);
        if (buys) return new Offer(true, Ware.of(goods), many, Math.max(1, (int) (many * Powers.price(goods) * PAYS)), 2 + random.nextInt(3));
        Ware ware = Drops.filled(random, goods);
        // The better ones have worked on some of theirs.
        if (Enchant.any(goods) && random.nextInt(6) < merchant.level) ware = Enchanting.roll(random, goods, 5 * merchant.level);
        float asks = ASKS + random.nextFloat();
        return new Offer(false, ware, many, (int) Math.ceil(many * ware.price() * asks), goods.stack == 1 ? 1 : 1 + random.nextInt(3));
    }
}
