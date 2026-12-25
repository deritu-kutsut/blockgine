package dev.deritu.crystaldepths;

import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.scene.Scene;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** What the bot buys, sells and enchants. It knows what the windows show a player: the offers of the level, how many are left and what is in the bag. */
final class BotMarket {
    /** Of a better weapon or armour, in parts of what it does, so that coins do not go for almost nothing. */
    private static final float BETTER = 0.08f;
    /** Health in food that is enough for a depth, and orders to one villager or table before it is left alone, whatever it answers. */
    private static final int FED = 400, ORDERS = 40;

    private final List<Merchant> merchants;
    private final List<Enchanter> tables;
    private final Items items;
    private final GameRules rules;
    /** The offers do not change. */
    private final Map<Integer, List<Trades.Offer>> offers = new HashMap<>();
    /** What was left the last time, by the villager and the offer. */
    private final Map<Integer, Integer> left = new HashMap<>();
    private final Map<Integer, Integer> asked = new HashMap<>();

    BotMarket(Scene level) {
        items = Items.of(level);
        rules = GameRules.of(level);
        merchants = level.all(Merchant.class);
        tables = level.all(Enchanter.class);
        for (int i = 0; i < merchants.size(); i++) offers.put(i, Trades.of(merchants.get(i), items));
    }

    /** Whether it is worth going to this one now. */
    boolean errand(EntityState e, Map<String, Float> stats) {
        for (int i = 0; i < merchants.size(); i++) if (e.type().equals(Merchant.TYPE + merchants.get(i).entity().id())) return trade(i, stats) != 0;
        for (int i = 0; i < tables.size(); i++) if (e.type().equals(Enchanter.TYPE + tables.get(i).entity().id())) return enchant(i, stats) != 0;
        return false;
    }

    /** What to ask of the one that is near, or 0. */
    int order(Map<String, Float> stats) {
        int trader = DepthsBot.slot(stats, "trader") - 1, table = DepthsBot.slot(stats, "table") - 1, order = 0;
        if (trader >= 0 && trader < merchants.size()) {
            for (int i = 0; i < Trades.MOST; i++) left.put(trader * Trades.MOST + i, DepthsBot.slot(stats, "stock" + i));
            order = trade(trader, stats);
            if (order != 0) asked.merge(trader, 1, Integer::sum);
        } else if (table >= 0 && table < tables.size()) {
            order = enchant(table, stats);
            if (order != 0) asked.merge(-1 - table, 1, Integer::sum);
        }
        return order;
    }

    private int count(Map<String, Float> stats, Ware ware) {
        int count = 0;
        for (int slot = 0; slot < Orders.BAG; slot++) if (ware.equals(DepthsBot.ware(stats, slot, items))) count += Math.max(1, DepthsBot.slot(stats, "many" + slot));
        return count;
    }

    /** First it sells, and then it buys what helps the most for its coins. */
    private int trade(int trader, Map<String, Float> stats) {
        if (asked.getOrDefault(trader, 0) >= ORDERS) return 0;
        List<Trades.Offer> all = offers.get(trader);
        int best = -1;
        float most = 0, coins = stats.getOrDefault("coins", 0f);
        for (int i = 0; i < all.size(); i++) {
            Trades.Offer offer = all.get(i);
            if (left.getOrDefault(trader * Trades.MOST + i, offer.stock()) == 0) continue;
            if (offer.buys()) {
                if (count(stats, offer.ware()) >= offer.many()) return Orders.order(Orders.TRADE, i, trader);
                continue;
            }
            float use = offer.coins() > coins || !DepthsBot.hasRoom(stats, items) ? 0 : use(offer, stats) / offer.coins();
            if (use <= most) continue;
            most = use;
            best = i;
        }
        return best < 0 ? 0 : Orders.order(Orders.TRADE, best, trader);
    }

    /** How much better the bot fights with it, or 0. */
    private float use(Trades.Offer offer, Map<String, Float> stats) {
        Ware ware = offer.ware();
        int worn = Bag.wornSlot(ware.goods());
        if (worn >= 0) {
            Ware now = DepthsBot.ware(stats, worn, items);
            // The bot changes what it wears by the points alone.
            return now != null && DepthsBot.worth(ware.goods()) <= DepthsBot.worth(now.goods()) ? 0 : better(guards(now) / guards(ware));
        }
        if (DepthsBot.isMeal(ware)) {
            float food = 0;
            for (int slot = 0; slot < Orders.BAG; slot++) if (DepthsBot.isMeal(DepthsBot.ware(stats, slot, items))) food += Powers.heal(DepthsBot.ware(stats, slot, items)) * Math.max(1, DepthsBot.slot(stats, "many" + slot));
            return food >= FED ? 0 : Math.min(FED - food, Powers.heal(ware) * offer.many()) / FED;
        }
        if (ware.goods() == Enchanting.LAPIS) return count(stats, ware) < Enchanting.OFFERS && plain(stats) ? 0.2f : 0;
        float now = 0;
        for (int slot = 0; slot < Orders.BAG; slot++) now = Math.max(now, DepthsBot.strength(DepthsBot.ware(stats, slot, items)));
        return better(DepthsBot.strength(ware) / Math.max(1, now));
    }

    private static float better(float times) {
        return times < 1 + BETTER ? 0 : times - 1;
    }

    /** What is left of a wound with only this on. */
    private static float guards(Ware ware) {
        return ware == null ? 1 : (1 - Powers.ARMOR * Math.min(Powers.MAX_ARMOR, Powers.armor(ware.goods()))) * Powers.protects(ware.level(Enchant.PROTECTION));
    }

    /** Whether the weapon in the hand or something that is worn has no enchantment yet. */
    private boolean plain(Map<String, Float> stats) {
        if (Enchanting.takes(DepthsBot.ware(stats, DepthsBot.slot(stats, "held"), items))) return true;
        for (int slot = Orders.WORN; slot < Orders.SLOTS; slot++) if (Enchanting.takes(DepthsBot.ware(stats, slot, items))) return true;
        return false;
    }

    /** The weapon in the hand first, and then what is worn, with the offer that does the most for it. */
    private int enchant(int table, Map<String, Float> stats) {
        if (asked.getOrDefault(-1 - table, 0) >= ORDERS) return 0;
        float coins = stats.getOrDefault("coins", 0f);
        int lapis = count(stats, Ware.of(Enchanting.LAPIS)), done = DepthsBot.slot(stats, "enchanted");
        for (int i = -1; i < Orders.SLOTS - Orders.WORN; i++) {
            int slot = i < 0 ? DepthsBot.slot(stats, "held") : Orders.WORN + i, best = -1;
            Ware now = DepthsBot.ware(stats, slot, items);
            if (!Enchanting.takes(now)) continue;
            float most = 1 + BETTER;
            for (int index = 0; index < Enchanting.OFFERS; index++) {
                if (rules.enchants(index, tables.get(table).checked().power) > coins || Enchanting.lapis(index) > lapis) continue;
                Ware into = Enchanting.offer(tables.get(table).checked(), done, now, index);
                // Fire goes on hurting after the blow.
                float times = i < 0 ? DepthsBot.strength(into) / Math.max(1, DepthsBot.strength(now)) + into.level(Enchant.FIRE_ASPECT) * 0.15f : guards(now) / guards(into);
                if (times <= most) continue;
                most = times;
                best = index;
            }
            if (best >= 0) return Orders.order(Orders.ENCHANT, slot, Orders.table(table, best));
        }
        return 0;
    }
}
