package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.net.InputCommand;
import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/** Villagers, enchantments and what lasts for a while, on the server alone. */
class MarketTest {
    private static final float STEP = 1 / 30f, EAST = (float) Math.PI / 2;
    private CrystalDepthsGame game;
    private Progress saved;
    private final List<GameEvent> events = new ArrayList<>();
    private int sequence;

    private void start(Scene level, Progress progress, String... names) {
        events.clear();
        saved = null;
        // As it would be read from the file.
        game = new CrystalDepthsGame(level, "file", new Gson().fromJson(new Gson().toJson(progress), Progress.class), p -> saved = p);
        for (int i = 0; i < names.length; i++) game.join(i + 1, names[i]);
    }

    private static Progress with(String bag, int coins) {
        Progress progress = new Progress();
        progress.bag = bag;
        progress.coins = coins;
        progress.owner = "Ana";
        return progress;
    }

    /** One quiet room with a villager and a table next to where the players begin. */
    private static Scene market(String profession, int level, int seed) {
        Scene scene = Level.blank(1);
        scene.create("goal").add(new Goal()).win = "never";
        Merchant merchant = scene.create("villager").add(new Merchant());
        merchant.profession = profession;
        merchant.level = level;
        merchant.seed = seed;
        Enchanter table = scene.create("table").add(new Enchanter());
        table.power = level;
        table.seed = seed;
        var at = Rooms.of(scene).entrance(0);
        merchant.entity().transform.position.set(at.x + 1, at.y, at.z + 1);
        table.entity().transform.position.set(at.x + 1, at.y, at.z - 1);
        return scene;
    }

    private void press(int id, int buttons) {
        game.input(id, new InputCommand(++sequence, 0, 0, EAST, buttons), STEP);
        game.tick(STEP);
        events.addAll(game.drainEvents());
    }

    private void rest(float seconds) {
        for (int i = 0; i < seconds / STEP; i++) press(1, 0);
    }

    private float stat(int id, String name) {
        return game.stats(id).getOrDefault(name, 0f);
    }

    private long happened(String name) {
        return events.stream().filter(e -> e.name().equals(name)).count();
    }

    private Ware ware(int id, int slot) {
        Goods goods = Goods.at((int) stat(id, "bag" + slot));
        return goods == null ? null : new Ware(goods, (int) stat(id, "with" + slot));
    }

    private static List<Trades.Offer> offers(Scene level) {
        return Trades.of(level.all(Merchant.class).getFirst());
    }

    // ---- Prices ----

    @Test
    void nobodyGetsRichByTrading() {
        // The most that anybody pays for one of each thing, in coins, and the least that it costs.
        Map<Ware, Float> pays = new HashMap<>(), costs = new HashMap<>();
        int offers = 0;
        Set<String> goods = new HashSet<>();
        for (String profession : Trades.PROFESSIONS) {
            for (int level = 1; level <= Merchant.MASTER; level++) {
                for (int seed = 0; seed < 400; seed++) {
                    Merchant merchant = new Merchant();
                    merchant.profession = profession;
                    merchant.level = level;
                    merchant.seed = seed;
                    List<Trades.Offer> all = Trades.of(merchant);
                    assertEquals(all, Trades.of(merchant), "always the same");
                    assertTrue(all.size() >= 4 && all.size() <= Trades.MOST);
                    for (Trades.Offer offer : all) {
                        offers++;
                        goods.add(offer.ware().goods().id);
                        assertTrue(offer.stock() > 0 && offer.coins() > 0 && offer.many() <= offer.ware().goods().stack, offer.toString());
                        if (offer.buys()) pays.merge(offer.ware(), offer.coins() / (float) offer.many(), Math::max);
                        else costs.merge(offer.ware(), offer.coins() / (float) offer.many(), Math::min);
                    }
                }
            }
        }
        float closest = 100;
        for (var cost : costs.entrySet()) {
            // Selling from the bag, where any item goes at any time, and to the villager who pays the best.
            float best = Math.max(cost.getKey().price(), pays.getOrDefault(cost.getKey(), 0f));
            closest = Math.min(closest, cost.getValue() / best);
            assertTrue(cost.getValue() > best, cost + " is sold for " + best);
        }
        for (var pay : pays.entrySet()) assertTrue(pay.getValue() >= pay.getKey().price(), pay + " is worth more in the bag");
        System.out.printf("%d offers of %d items: the best resale gives back 1 of each %.2f coins%n", offers, goods.size(), closest);
        assertTrue(closest >= 1.6f);
    }

    @Test
    void enchantingToSellLosesCoins() {
        int offers = 0;
        float best = 0;
        Set<Enchant> seen = new HashSet<>();
        for (Goods goods : Goods.all()) {
            Ware plain = Ware.of(goods);
            if (!Enchanting.takes(plain)) continue;
            for (int power = 1; power <= Enchanter.STRONGEST; power++) {
                for (int seed = 0; seed < 100; seed++) {
                    Enchanter table = new Enchanter();
                    table.power = power;
                    table.seed = seed;
                    for (int index = 0; index < Enchanting.OFFERS; index++) {
                        Ware into = Enchanting.offer(table, seed % 7, plain, index);
                        assertTrue(into.enchanted() && into.goods() == goods && !Enchanting.takes(into));
                        seen.addAll(into.enchants());
                        int gain = into.price() - plain.price(), price = Enchanting.price(index, power);
                        best = Math.max(best, gain / (float) price);
                        assertTrue(gain < price, into.words() + " on " + goods.id + " gives " + gain + " for " + price);
                        offers++;
                    }
                }
            }
        }
        System.out.printf("%d offers of enchanting: at best %.0f%% of the coins come back, without counting the lapis lazuli%n", offers, best * 100);
        assertEquals(Set.of(Enchant.values()), seen);
    }

    // ---- Trading ----

    @Test
    void theLastOneIsSoldOnce() {
        Scene level = market("armorer", 5, 3);
        List<Trades.Offer> offers = offers(level);
        int index = 0;
        while (offers.get(index).buys() || offers.get(index).stock() > 1) index++;
        Trades.Offer offer = offers.get(index);
        Progress start = with("0", 1000);
        start.friends = List.of(new Moment.Hero("Leo", 0, 0, 0, 0, 0, 0, 1000, 0, false, "0", ""));
        start(level, start, "Ana", "Leo");
        press(1, 0);
        assertEquals(1, stat(1, "trader"));
        assertEquals(1, stat(2, "stock" + index));
        // Both in the same tick.
        int order = Orders.order(Orders.TRADE, index, 0);
        game.input(1, new InputCommand(++sequence, 0, 0, 0, order), STEP);
        game.input(2, new InputCommand(++sequence, 0, 0, 0, order), STEP);
        press(1, order);
        assertEquals(1, happened("trade"));
        assertEquals(1, happened("refuse"));
        assertEquals(offer.ware(), ware(1, 0));
        assertNull(ware(2, 0));
        assertEquals(1000 - offer.coins(), stat(1, "coins"));
        assertEquals(1000, stat(2, "coins"));
        assertEquals(0, stat(2, "stock" + index));
        // Nor after saving in the middle.
        game.keep();
        start(level, saved, "Ana", "Leo");
        press(1, 0);
        assertEquals(0, stat(2, "stock" + index));
        press(2, order);
        assertEquals(1000, stat(2, "coins"));
        assertEquals(offer.ware(), ware(1, 0));
    }

    /** All that there is of each thing, with the players and on the floor. */
    private Map<String, Integer> all(int players) {
        Map<String, Integer> all = new TreeMap<>();
        for (int id = 1; id <= players; id++) {
            all.merge("coins " + id, (int) stat(id, "coins"), Integer::sum);
            for (int slot = 0; slot < Orders.SLOTS; slot++) if (ware(id, slot) != null) all.merge(ware(id, slot).code(), (int) stat(id, "many" + slot), Integer::sum);
        }
        game.keep();
        for (Moment.Loot loot : saved.moment.loot()) if (Look.ware(loot.type(), Look.DROP) instanceof Ware ware) all.merge(ware.code(), loot.coins(), Integer::sum);
        return all;
    }

    private static String anyBag(Random random, List<Trades.Offer> offers) {
        StringBuilder bag = new StringBuilder("" + random.nextInt(9));
        for (int slot = 0; slot < Orders.SLOTS; slot++) {
            Ware ware = switch (random.nextInt(6)) {
                case 0 -> Ware.of(Enchanting.LAPIS);
                case 1, 2 -> offers.get(random.nextInt(offers.size())).ware();
                case 3 -> Enchanting.roll(random, Goods.of(random.nextBoolean() ? "iron_helmet" : "stone_sword"), 1 + random.nextInt(30));
                default -> Ware.of(List.of("iron_sword", "bow", "diamond_helmet", "stone").get(random.nextInt(4)));
            };
            if (random.nextInt(4) > 0) bag.append(';').append(slot).append(' ').append(ware.goods().name()).append(' ').append(1 + random.nextInt(ware.goods().stack)).append(ware.extra() == 0 ? "" : " " + ware.words());
        }
        return bag.toString();
    }

    @Test
    void noOrderMakesOrLosesAnything() {
        int bought = 0, sold = 0, enchanted = 0, refused = 0;
        for (int seed = 0; seed < 60; seed++) {
            Random random = new Random(seed);
            Scene level = market(Trades.PROFESSIONS.get(seed % 6), 1 + seed % 5, seed);
            List<Trades.Offer> offers = offers(level);
            Enchanter table = level.all(Enchanter.class).getFirst();
            Progress start = with(anyBag(random, offers), 400);
            start.friends = List.of(new Moment.Hero("Leo", 0, 0, 0, 0, 0, 0, 400, 1, false, anyBag(random, offers), ""));
            start(level, start, "Ana", "Leo");
            press(1, 0);
            int[] left = offers.stream().mapToInt(Trades.Offer::stock).toArray();
            Map<String, Integer> before = all(2);
            for (int i = 0; i < 300; i++) {
                int id = 1 + random.nextInt(2), from = random.nextInt(Orders.SLOTS), what = random.nextInt(6);
                // Half of them possible and half any number. Never the buttons that use things.
                int buttons = random.nextBoolean() ? random.nextInt() & ~31 & 0xFFFFFF : what == Orders.TRADE ? Orders.order(what, random.nextInt(8), 0) : what == Orders.ENCHANT ? Orders.order(what, from, random.nextInt(4)) : Orders.order(what, from, random.nextInt(Orders.SLOTS));
                what = Orders.what(buttons);
                from = Orders.from(buttons);
                Ware had = from < Orders.SLOTS ? ware(id, from) : null;
                int many = (int) stat(id, "many" + from), times = (int) stat(id, "enchanted");
                events.clear();
                press(id, buttons);
                if (happened("sell") > 0) {
                    before.merge("coins " + id, many * had.price(), Integer::sum);
                    before.merge(had.code(), -many, Integer::sum);
                }
                if (happened("trade") > 0) {
                    Trades.Offer offer = offers.get(from);
                    assertTrue(--left[from] >= 0, "more than there were");
                    before.merge("coins " + id, offer.buys() ? offer.coins() : -offer.coins(), Integer::sum);
                    before.merge(offer.ware().code(), offer.buys() ? -offer.many() : offer.many(), Integer::sum);
                    if (offer.buys()) sold++;
                    else bought++;
                }
                if (happened("enchant") > 0) {
                    int offer = Orders.to(buttons) & 3;
                    before.merge("coins " + id, -Enchanting.price(offer, table.power), Integer::sum);
                    before.merge(Ware.of(Enchanting.LAPIS).code(), -Enchanting.lapis(offer), Integer::sum);
                    before.merge(had.code(), -1, Integer::sum);
                    before.merge(Enchanting.offer(table, times, had, offer).code(), 1, Integer::sum);
                    enchanted++;
                }
                if (happened("refuse") > 0) refused++;
                String coins = "coins " + id;
                before.entrySet().removeIf(entry -> entry.getValue() == 0 && !entry.getKey().startsWith("coins"));
                assertEquals(before, all(2), "seed " + seed + ", order " + i);
                assertTrue(before.get(coins) >= 0);
                for (int k = 0; k < left.length; k++) assertEquals(left[k], (int) stat(1, "stock" + k));
            }
        }
        assertTrue(bought > 100 && sold > 50 && enchanted > 100 && refused > 500, bought + " " + sold + " " + enchanted + " " + refused);
    }

    /** The bot asks only for what it can have, stops by itself and comes out better than it was. */
    @Test
    void theBotDoesGoodBusiness() {
        int bought = 0, enchanted = 0;
        for (int seed = 0; seed < 60; seed++) {
            Scene level = market(Trades.PROFESSIONS.get(seed % 6), 1 + seed % 5, seed);
            start(level, with("0;0 iron_sword 1;1 lapis_lazuli 9;2 coal 20;3 rotten_flesh 20;" + Orders.WORN + " leather_helmet 1", 50 + seed * 20), "Ana");
            BotMarket market = new BotMarket(level);
            press(1, 0);
            float before = stat(1, "coins");
            int orders = 0;
            for (int order; (order = market.order(game.stats(1))) != 0; orders++) {
                press(1, order);
                press(1, 0);
            }
            // They are at the same distance, so only one of them answers.
            assertTrue(orders < 30, "it never ends");
            assertEquals(0, happened("refuse"), "seed " + seed);
            assertEquals(orders, stat(1, "deals") + stat(1, "enchanted"));
            bought += stat(1, "deals");
            // The other one, from its side.
            level.all(Merchant.class).getFirst().entity().remove();
            start(level, with("0;0 iron_sword 1;1 lapis_lazuli 9", (int) before), "Ana");
            market = new BotMarket(level);
            press(1, 0);
            press(1, market.order(game.stats(1)));
            assertEquals(0, happened("refuse"));
            if (stat(1, "enchanted") == 0) continue;
            enchanted++;
            assertTrue(DepthsBot.strength(ware(1, 0)) >= DepthsBot.strength(Ware.of("iron_sword")));
        }
        assertTrue(bought > 60 && enchanted > 20, bought + " " + enchanted);
    }

    @Test
    void whoIsFarOrHasEnemiesNearDoesNotTrade() {
        Scene level = market("butcher", 2, 1);
        int order = 0;
        while (offers(level).get(order).buys()) order++;
        level.all(Merchant.class).getFirst().entity().transform.position.x += 6;
        start(level, with("0", 500), "Ana");
        press(1, Orders.order(Orders.TRADE, order, 0));
        assertEquals(0, stat(1, "trader"));
        assertEquals(500, stat(1, "coins"));
        level = market("butcher", 2, 1);
        Foe foe = level.create("foe").add(new Foe());
        var at = Rooms.of(level).entrance(0);
        foe.entity().transform.position.set(at.x + 9, at.y, at.z);
        foe.speed = foe.damage = 0;
        start(level, with("0", 500), "Ana");
        press(1, Orders.order(Orders.TRADE, order, 0));
        assertEquals(0, stat(1, "trader"));
        assertEquals(500, stat(1, "coins"));
        start(market("butcher", 2, 1), with("0", 500), "Ana");
        press(1, Orders.order(Orders.TRADE, order, 0));
        assertTrue(stat(1, "coins") < 500);
    }

    // ---- Enchantments ----

    private static Ware of(String goods, String words) {
        return Ware.read(Goods.of(goods), words);
    }

    @Test
    void theNumberOfAnItemKeepsItAll() {
        Random random = new Random(1);
        for (Goods goods : Goods.all()) {
            if (!Enchant.any(goods)) continue;
            Ware ware = Enchanting.roll(random, goods, 1 + random.nextInt(30));
            assertEquals(ware, Ware.read(ware.code()));
            assertEquals(ware, Ware.read(goods, ware.words()));
            assertEquals(ware.extra(), (int) (float) ware.extra(), "the numbers of the server have 24 bits");
            assertTrue(!ware.enchants().isEmpty() && ware.enchants().size() <= Enchant.MOST);
            for (Enchant enchant : ware.enchants()) assertTrue(enchant.fits(goods) && ware.level(enchant) >= 1 && ware.level(enchant) <= enchant.most);
        }
        assertEquals(of("iron_sword", "sharpness*3+looting*2"), of("iron_sword", "looting*2+sharpness*3"), "two equal items are equal");
        assertEquals("sharpness*5", of("iron_sword", "sharpness*99+smite*2+power*3+nothing*1+protection*x").words());
        assertEquals(0, new Ware(Goods.of("stone"), 12345).extra());
        for (int i = 0; i < 20_000; i++) {
            Goods goods = Goods.of(List.of("iron_sword", "bow", "iron_helmet", "potion", "bread").get(i % 5));
            Ware any = new Ware(goods, random.nextInt());
            assertEquals(any, new Ware(goods, any.extra()));
            assertEquals(any, Ware.read(goods, any.words()));
        }
        for (String bad : List.of("", ".", "1.", "x.1", "-4.2", "99999999999", "1.99999999999", "0.5")) assertTrue(Ware.read(bad) == null || Ware.read(bad).extra() == 0, bad);
    }

    @Test
    void aBagKeepsWhatItsItemsCarry() {
        String text = "2;0 iron_sword 1 sharpness*3;1 potion 1 strong_healing;2 tipped_arrow 40 poison;3 stone 5;36 iron_helmet 1 protection*2+thorns*1";
        assertEquals(text, Bag.read(text).text());
        assertEquals("0;0 stone 3;1 iron_sword 1", Bag.read("0;0 stone 3 sharpness*4;1 iron_sword 1 healing").text());
        start(Level.blank(1), with(text, 0), "Ana");
        // Two kinds of arrows do not go together.
        press(1, Orders.order(Orders.MOVE, 2, 10));
        assertEquals(of("tipped_arrow", "poison"), ware(1, 10));
        assertEquals(40, stat(1, "many10"));
        press(1, Orders.order(Orders.DROP, 0, 0));
        assertTrue(game.entities().stream().anyMatch(e -> e.type().equals(Look.DROP + of("iron_sword", "sharpness*3").code())));
    }

    /** The health that a blow takes from an enemy who does nothing. */
    private float blow(String weapon, String mob) {
        Scene level = Level.blank(1);
        level.create("goal").add(new Goal()).win = "never";
        var at = Rooms.of(level).entrance(0);
        var foe = level.create("foe");
        if (mob != null) MobFoes.fill(foe, mob);
        Foe rules = mob == null ? foe.add(new Foe()) : foe.get(Foe.class);
        foe.transform.position.set(at.x + 1.6f, at.y, at.z);
        rules.health = 10_000;
        rules.speed = rules.damage = 0;
        rules.shoots = false;
        start(level, with("0;0 " + weapon, 0), "Ana");
        press(1, 0);
        float before = health(foe.id());
        press(1, CrystalDepthsGame.ATTACK);
        rest(0.3f);
        float once = before - health(foe.id());
        assertTrue(once > 0, "it did not hit");
        return once * 10_000;
    }

    private float health(int entity) {
        return game.entities().stream().filter(e -> e.type().equals(Foe.TYPE + entity)).findFirst().map(EntityState::health).orElse(0f);
    }

    @Test
    void theBlowsAreStrongerAgainstWhomTheyShould() {
        float plain = blow("iron_sword 1", "zombie");
        assertTrue(blow("iron_sword 1 sharpness*5", "zombie") > plain * 1.2f);
        assertTrue(blow("iron_sword 1 smite*5", "zombie") > blow("iron_sword 1 sharpness*5", "zombie") * 1.1f);
        assertEquals(blow("iron_sword 1", "creeper"), blow("iron_sword 1 smite*5", "creeper"), 1);
        assertTrue(blow("iron_sword 1 bane_of_arthropods*5", "spider") > blow("iron_sword 1", "spider") * 1.2f);
        assertEquals(plain, blow("iron_sword 1 bane_of_arthropods*5", "zombie"), 1);
    }

    @Test
    void whatBurnsGoesOnAndSomeDoNotBurn() {
        blow("iron_sword 1 fire_aspect*2", "zombie");
        float health = saved(0);
        events.clear();
        rest(3);
        assertTrue(happened("status") > 0);
        assertTrue(saved(0) < health - 5, "it burns");
        blow("iron_sword 1 fire_aspect*2", "blaze");
        events.clear();
        health = saved(0);
        rest(3);
        assertEquals(0, happened("status"), "a blaze does not");
        assertEquals(health, saved(0));
    }

    private float saved(int enemy) {
        game.keep();
        return saved.moment.enemies().get(enemy).health();
    }

    /** What one blow of an enemy takes from who wears this. */
    private float wound(String bag) {
        Scene level = Level.blank(1);
        level.create("goal").add(new Goal()).win = "never";
        var at = Rooms.of(level).entrance(0);
        Foe foe = level.create("foe").add(new Foe());
        foe.entity().transform.position.set(at.x + 1.3f, at.y, at.z);
        foe.health = 1000;
        foe.damage = 20;
        start(level, with(bag, 0), "Ana");
        press(1, 0);
        for (int i = 0; i < 200 && stat(1, "health") == 100; i++) press(1, 0);
        return 100 - stat(1, "health");
    }

    @Test
    void enchantedArmorProtectsAndStings() {
        String plain = "0;36 iron_helmet 1;37 iron_chestplate 1", good = "0;36 iron_helmet 1 protection*4;37 iron_chestplate 1 protection*4";
        assertTrue(wound(good) < wound(plain) * 0.85f, wound(good) + " and " + wound(plain));
        assertEquals(0, happened("thorns"));
        assertEquals(1000, saved(0));
        wound("0;37 iron_chestplate 1 thorns*3");
        assertEquals(1, happened("thorns"));
        assertTrue(saved(0) < 1000);
    }

    // ---- What lasts ----

    @Test
    void aPotionLastsAndIsKeptInTheMiddle() {
        Scene level = Level.blank(1);
        level.create("goal").add(new Goal()).win = "never";
        start(level, with("0;0 potion 1 strong_swiftness;1 milk_bucket 1", 0), "Ana");
        press(1, CrystalDepthsGame.ATTACK);
        press(1, 0);
        assertEquals(2, (int) stat(1, Status.SPEED.stat) / Status.LEVEL);
        assertEquals(30, stat(1, Status.SPEED.stat) % Status.LEVEL, 1);
        assertTrue(stat(1, "pace") > 1.2f);
        rest(10);
        game.keep();
        start(level, saved, "Ana");
        press(1, 0);
        assertEquals(20, stat(1, Status.SPEED.stat) % Status.LEVEL, 1.1f, "and it goes on after a save");
        float x = game.entities().getFirst().x();
        for (int i = 0; i < 30; i++) {
            game.input(1, new InputCommand(++sequence, 1, 0, EAST, 0), STEP);
            game.tick(STEP);
        }
        float fast = game.entities().getFirst().x() - x;
        press(1, Orders.hold(1));
        rest(1);
        press(1, Orders.hold(1) | CrystalDepthsGame.ATTACK);
        rest(0.5f);
        assertFalse(game.stats(1).containsKey(Status.SPEED.stat), "milk takes it away");
        x = game.entities().getFirst().x();
        for (int i = 0; i < 30; i++) {
            game.input(1, new InputCommand(++sequence, 1, 0, EAST, 0), STEP);
            game.tick(STEP);
        }
        assertTrue(fast > (game.entities().getFirst().x() - x) * 1.2f);
    }

    @Test
    void theMobsGiveWhatTheyGiveInMinecraft() {
        Map<String, Status> gives = Map.of("cave_spider", Status.POISON, "wither_skeleton", Status.WITHER, "husk", Status.HUNGER, "stray", Status.SLOWNESS);
        gives.forEach((mob, status) -> {
            Scene level = Level.blank(1);
            level.create("goal").add(new Goal()).win = "never";
            var at = Rooms.of(level).entrance(0);
            var foe = level.create("foe");
            MobFoes.fill(foe, mob);
            foe.transform.position.set(at.x + (mob.equals("stray") ? 4 : 1.3f), at.y, at.z);
            start(level, with("0", 0), "Ana");
            for (int i = 0; i < 400 && !game.stats(1).containsKey(status.stat); i++) press(1, 0);
            assertTrue(game.stats(1).containsKey(status.stat), mob + " gives no " + status);
        });
    }

    @Test
    void aFileWithAnythingIsRead() {
        Random random = new Random(4);
        String good = "speed 2 12.5;poison 1 3.0", trades = "12 1 0 2 0 0 0 0;40 0 0 0 1 0 0 0";
        Statuses read = new Statuses();
        read.read(good);
        assertEquals(good, read.text());
        assertEquals(trades, Stocks.read(trades).text());
        for (int i = 0; i < 5000; i++) {
            StringBuilder bad = new StringBuilder(i % 2 == 0 ? good : trades);
            for (int k = 0; k < 4; k++) bad.setCharAt(random.nextInt(bad.length()), "09 ;-.eNx".charAt(random.nextInt(9)));
            read.read(bad.toString());
            for (Status status : Status.values()) assertTrue(read.level(status) >= 0 && read.level(status) < 100 && read.left(status) >= 0 && read.left(status) < Status.LEVEL, bad.toString());
            Stocks stocks = Stocks.read(bad.toString());
            for (int offer = -1; offer < 20; offer++) assertTrue(stocks.taken(12, offer) >= 0);
        }
        read.read("speed 1 NaN;poison 1 Infinity;wither x 4");
        assertNull(read.text());
        // One of before, with none of this.
        Scene level = market("cleric", 1, 1);
        Progress old = new Gson().fromJson("{\"owner\":\"Ana\",\"coins\":70,\"bag\":\"1;0 diamond_sword 1;1 potion 3\"}", Progress.class);
        start(level, old, "Ana");
        press(1, 0);
        assertEquals(70, stat(1, "coins"));
        assertEquals(Ware.of("diamond_sword"), ware(1, 0));
        assertEquals(1, stat(1, "trader"));
    }

    // ---- In the dungeons ----

    @Test
    void someDungeonsHaveAMarket() {
        int markets = 0;
        Set<String> professions = new HashSet<>();
        for (int seed = 0; seed < 60; seed++) {
            int depth = 1 + seed % 12;
            Scene level = Dungeons.make(seed, depth);
            List<Merchant> merchants = level.all(Merchant.class);
            assertEquals(merchants.size(), level.all(Enchanter.class).size());
            assertTrue(merchants.size() <= 1);
            if (merchants.isEmpty()) continue;
            markets++;
            professions.add(merchants.getFirst().profession);
            assertEquals(merchants.getFirst().level, merchants.getFirst().checked().level);
            Rooms rooms = Rooms.of(level);
            int room = rooms.of(merchants.getFirst().entity());
            assertTrue(level.all(Foe.class).stream().noneMatch(foe -> rooms.of(foe.entity()) == room), "it is a quiet room");
        }
        assertTrue(markets > 20 && markets < 50, markets + " of 60");
        assertTrue(professions.size() >= 5);
    }
}
