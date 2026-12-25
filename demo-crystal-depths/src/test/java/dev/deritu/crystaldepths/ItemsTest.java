package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.net.InputCommand;
import dev.deritu.blockgine.net.Message;
import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** The bag and what each item of Minecraft does, on the server alone. */
class ItemsTest {
    private static final float STEP = 1 / 30f, EAST = (float) Math.PI / 2;
    private static final int ATTACK = CrystalDepthsGame.ATTACK;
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

    private void start(Scene level, String bag) {
        start(level, with(bag), "Ana");
    }

    private static Progress with(String bag) {
        Progress progress = new Progress();
        progress.bag = bag;
        return progress;
    }

    /** An enemy that stays where it is, just in front of the player. */
    private static Foe dummy(Scene level, float x, float z) {
        Foe foe = level.create("foe").add(new Foe());
        foe.entity().transform.position.set(x, 0, z);
        foe.health = 10_000;
        foe.speed = foe.damage = 0;
        foe.coins = 0;
        return foe;
    }

    private void input(int id, float x, float aim, int buttons) {
        game.input(id, new InputCommand(++sequence, x, 0, aim, buttons), STEP);
    }

    private void tick() {
        game.tick(STEP);
        events.addAll(game.drainEvents());
    }

    private void press(float x, float aim, int buttons) {
        input(1, x, aim, buttons);
        tick();
    }

    private void rest(float seconds) {
        for (int i = 0; i < seconds / STEP; i++) press(0, EAST, 0);
    }

    private float stat(int id, String name) {
        return game.stats(id).getOrDefault(name, 0f);
    }

    private float stat(String name) {
        return stat(1, name);
    }

    private Goods slot(int slot) {
        return Goods.at((int) stat("bag" + slot));
    }

    private EntityState seen(Foe foe) {
        return game.entities().stream().filter(e -> e.type().equals(Foe.TYPE + foe.entity().id())).findFirst().orElseThrow();
    }

    private EntityState me() {
        return game.entities().stream().filter(e -> e.id() == 1).findFirst().orElseThrow();
    }

    private long happened(String name) {
        return events.stream().filter(e -> e.name().equals(name)).count();
    }

    private float amount(String name) {
        return events.stream().filter(e -> e.name().equals(name)).findFirst().orElseThrow(() -> new AssertionError("no " + name)).amount();
    }

    // ---- The bag ----

    /** Two things in the same bit are not seen by the compiler. */
    @Test
    void noButtonIsAnOrder() {
        int[] buttons = {CrystalDepthsGame.ATTACK, CrystalDepthsGame.SPIN, CrystalDepthsGame.POTION, CrystalDepthsGame.INTERACT, CrystalDepthsGame.DODGE, CrystalDepthsGame.SECOND, CrystalDepthsGame.DIVE};
        int taken = Orders.WHOLE;
        for (int slot = 0; slot < Orders.HANDS; slot++) taken |= Orders.hold(slot);
        for (int button : buttons) {
            assertEquals(0, taken & button, Integer.toBinaryString(button));
            taken |= button;
            assertEquals(Orders.NOTHING, Orders.what(button));
        }
    }

    @Test
    void ordersAreDoneOnceForEachPress() {
        start(Level.blank(1), "0;0 stone 10;1 bread 3;2 iron_helmet 1;9 stone 60");
        for (int i = 0; i < 5; i++) press(0, 0, Orders.order(Orders.MOVE, 0, 5));
        assertNull(slot(0));
        assertEquals("minecraft:stone", slot(5).id);
        press(0, 0, Orders.order(Orders.MOVE, 5, 9));
        assertEquals(64, stat("many9"));
        assertEquals(6, stat("many5"), "what does not fit stays");
        press(0, 0, Orders.order(Orders.MOVE, 1, Orders.WORN));
        assertEquals(3, stat("many1"), "bread is not a hat");
        press(0, 0, Orders.order(Orders.MOVE, 2, Orders.WORN + 1));
        assertNotNull(slot(2), "and a helmet is not a shirt");
        press(0, 0, Orders.order(Orders.MOVE, 2, Orders.WORN));
        assertEquals("minecraft:iron_helmet", slot(Orders.WORN).id);
        assertEquals(2, stat("armor"));
        press(0, 0, Orders.hold(1));
        assertEquals(1, stat("held"));
        assertEquals(new Look(Goods.of("bread").number, Goods.of("iron_helmet").number, 0, 0, 0, 0), Look.of(me().type()));
        for (int i = 0; i < 5; i++) press(0, 0, Orders.hold(1) | Orders.order(Orders.DROP, 1, 0));
        assertEquals(2, stat("many1"));
        assertEquals(1, game.entities().stream().filter(e -> e.type().equals(Look.DROP + Goods.of("bread").number)).count());
        rest(1);
        assertEquals(2, stat("many1"), "it is not taken at once by whoever dropped it");
        float coins = stat("coins");
        for (int i = 0; i < 5; i++) press(0, 0, Orders.order(Orders.SELL, 9, 0));
        assertNull(slot(9));
        assertEquals(coins + 64 * Powers.price(Goods.of("stone")), stat("coins"));
        for (int i = 0; i < 40; i++) press(1, 0, 0);
        for (int i = 0; i < 60; i++) press(-1, 0, 0);
        assertEquals(3, stat("many1"), "but it is when they come back");
    }

    private static String anyBag(Random random) {
        StringBuilder bag = new StringBuilder("" + random.nextInt(9));
        for (int slot = 0; slot < Orders.SLOTS; slot++) {
            Goods goods = random.nextInt(4) == 0 ? Goods.all().get(random.nextInt(Goods.all().size())) : Goods.of(List.of("stone", "pumpkin_pie", "carved_pumpkin", "iron_helmet", "shield", "totem_of_undying", "egg").get(random.nextInt(7)));
            if (random.nextInt(3) > 0) bag.append(';').append(slot).append(' ').append(goods.name()).append(' ').append(1 + random.nextInt(goods.stack));
        }
        return bag.toString();
    }

    /** All that there is of each item, with the players and on the floor. */
    private Map<Integer, Integer> all(int players) {
        Map<Integer, Integer> all = new HashMap<>();
        for (int id = 1; id <= players; id++) {
            Map<String, Float> stats = game.stats(id);
            for (int slot = 0; slot < 64; slot++) {
                int item = stats.getOrDefault("bag" + slot, 0f).intValue(), many = stats.getOrDefault("many" + slot, 0f).intValue();
                assertEquals(item == 0, many == 0);
                if (item == 0) continue;
                Goods goods = Goods.at(item);
                assertTrue(slot < Orders.SLOTS && Bag.fits(goods, slot) && many <= (slot < Orders.WORN ? goods.stack : 1), many + " of " + goods.id + " in " + slot);
                all.merge(item, many, Integer::sum);
            }
        }
        game.keep();
        for (Moment.Loot loot : saved.moment.loot()) if (Look.goods(loot.type(), Look.DROP) instanceof Goods goods) all.merge(goods.number, loot.coins(), Integer::sum);
        return all;
    }

    @Test
    void noOrderMakesOrLosesAnything() {
        int moved = 0, sold = 0, dropped = 0;
        for (int seed = 0; seed < 30; seed++) {
            Random random = new Random(seed);
            // No crystal, which would end the game, and nobody else.
            Scene level = Level.blank(1);
            level.create("goal").add(new Goal()).win = "never";
            dummy(level, 28, 18).boss = true;
            Progress start = with(anyBag(random));
            start.owner = "Ana";
            start.friends = List.of(new Moment.Hero("Leo", 0, 0, 0, 0, 0, 0, 3, 1, false, anyBag(random), ""));
            start(level, start, "Ana", "Leo");
            Map<Integer, Integer> before = all(2);
            for (int i = 0; i < 400; i++) {
                int id = 1 + random.nextInt(2);
                // Half of them possible and half any number. Never the buttons that use things.
                int buttons = random.nextBoolean() ? random.nextInt() & ~31 : Orders.order(random.nextInt(4), random.nextInt(Orders.SLOTS), random.nextInt(Orders.SLOTS)) | Orders.hold(random.nextInt(9));
                float coins = stat(id, "coins");
                Map<String, Float> bag = game.stats(id);
                input(id, random.nextInt(-1, 2), 0, buttons);
                tick();
                Map<Integer, Integer> now = all(2);
                float paid = stat(id, "coins") - coins;
                if (paid > 0) {
                    int slot = Orders.from(buttons);
                    int item = bag.get("bag" + slot).intValue(), many = bag.get("many" + slot).intValue();
                    assertEquals(Orders.SELL, Orders.what(buttons));
                    assertEquals(many * Powers.price(Goods.at(item)), paid);
                    before.merge(item, -many, Integer::sum);
                    before.values().removeIf(count -> count == 0);
                    sold++;
                } else if (Orders.what(buttons) == Orders.MOVE) {
                    moved++;
                } else if (Orders.what(buttons) == Orders.DROP) {
                    dropped++;
                }
                assertEquals(before, now, "seed " + seed + ", order " + i);
            }
        }
        assertTrue(moved > 1000 && dropped > 1000 && sold > 500, moved + " " + dropped + " " + sold);
    }

    @Test
    void aBagFromAFileIsAlwaysPossible() {
        assertEquals("0;0 stone_sword 1;1 bread 3", Bag.read(null).text());
        assertEquals("2;3 stone 64;36 iron_helmet 1", Bag.read("2;3 stone 999;3 bread 1;4 nothing 2;5 bread -1;36 iron_helmet 7;37 bread 1;38 iron_helmet 1;99 bread 1;x y z;;6").text());
        assertEquals("0", Bag.read("").text());
        Random random = new Random(5);
        for (int i = 0; i < 2000; i++) {
            String good = Bag.read(anyBag(random)).text();
            assertEquals(good, Bag.read(good).text());
            StringBuilder bad = new StringBuilder(good);
            for (int k = 0; k < 5; k++) bad.setCharAt(random.nextInt(bad.length()), "0189; -xs".charAt(random.nextInt(9)));
            String read = Bag.read(bad.toString()).text();
            assertEquals(read, Bag.read(read).text());
        }
        BitSet some = new BitSet();
        for (int i = 0; i < 300; i++) some.set(1 + random.nextInt(1685));
        Progress progress = new Progress();
        progress.found = Progress.text(some);
        assertEquals(some.cardinality(), progress.foundCount());
        for (int number = -1; number < 2000; number++) assertEquals(number > 0 && some.get(number), progress.found(number));
        progress.found = "zz" + "f".repeat(5000);
        assertEquals(1685 - 7, progress.checked().foundCount());
    }

    // ---- What each thing does ----

    @Test
    void everyItemDoesSomethingAndHasAPrice() {
        for (Goods goods : Goods.all()) {
            assertTrue(Powers.price(goods) >= 1, goods.id);
            Scene level = Level.blank(1);
            Foe foe = dummy(level, 3.7f, 6);
            // One wound, so that food is of use.
            foe.damage = 30;
            foe.range = 2;
            foe.cooldown = 60;
            start(level, "0;0 " + goods.name() + " 1;1 arrow 5");
            for (int i = 0; i < 90 && happened("hurt") == 0; i++) press(0, EAST, 0);
            assertEquals(70, stat("health"), goods.id);
            assertEquals(1, seen(foe).health());
            press(0, EAST, ATTACK);
            boolean spent = slot(0) == null;
            float health = stat("health");
            for (int i = 0; i < 15; i++) press(0, EAST, 0);
            boolean hit = seen(foe).health() < 1;
            switch (goods.use) {
                case WEAPON -> assertTrue(hit && !spent, goods.id);
                case BOW -> assertTrue(hit && !spent && stat("many1") == 4, goods.id);
                case THROW -> assertTrue(hit && spent, goods.id);
                case EAT, DRINK -> assertTrue(spent && (health != 70 || hit), goods.id);
                case WEAR, SHIELD, TOTEM -> assertTrue(spent && slot(Bag.wornSlot(goods)) == goods, goods.id);
            }
        }
        for (String name : Powers.TOSSES.keySet()) assertNotNull(Goods.of(name), name);
        for (String name : Powers.MEALS.keySet()) assertNotNull(Goods.of(name), name);
    }

    /** Health that a weapon takes in ten seconds without rest. */
    private float strength(String weapon) {
        Scene level = Level.blank(1);
        Foe foe = dummy(level, 3.9f, 6);
        // Bosses are not pushed away.
        foe.boss = true;
        start(level, "0;0 " + weapon + " 1");
        for (int i = 0; i < 300; i++) press(0, EAST, ATTACK);
        return (1 - seen(foe).health()) * 10_000;
    }

    @Test
    void weaponsAreBetterOneThanAnother() {
        float last = strength("stone");
        assertTrue(last < 200, "one stone is thrown and then there are only fists: " + last);
        for (String name : List.of("wooden_sword", "stone_sword", "iron_sword", "diamond_sword", "netherite_sword")) {
            float now = strength(name);
            assertTrue(now > last * 1.1f, name + " " + now + " after " + last);
            last = now;
        }
        for (Goods goods : Goods.all()) {
            if (goods.use != Goods.Use.WEAPON) continue;
            Powers.Blow blow = Powers.blow(goods);
            float second = blow.damage() / blow.seconds();
            assertTrue(second >= 10 && second <= 75, goods.id + " " + second);
        }
        // A spear reaches further than a sword, and only what is in front.
        for (String name : List.of("iron_spear", "iron_sword")) {
            Scene level = Level.blank(1);
            Foe far = dummy(level, 6, 6), aside = dummy(level, 3.5f, 7.2f);
            start(level, "0;0 " + name + " 1");
            for (int i = 0; i < 8; i++) press(0, EAST, ATTACK);
            assertEquals(name.equals("iron_spear"), seen(far).health() < 1);
            assertEquals(name.equals("iron_sword"), seen(aside).health() < 1);
        }
        Scene level = Level.blank(1);
        Foe foe = dummy(level, 4, 6);
        start(level, "0;0 iron_shovel 1");
        for (int i = 0; i < 20; i++) press(0, EAST, i == 0 ? ATTACK : 0);
        assertTrue(seen(foe).x() > 5, "pushed to " + seen(foe).x());
    }

    @Test
    void aBowNeedsArrows() {
        Scene level = Level.blank(1);
        Foe foe = dummy(level, 12, 6);
        start(level, "0;0 bow 1;20 arrow 2");
        for (int i = 0; i < 80; i++) press(0, EAST, ATTACK);
        assertEquals(2, happened("shoot"));
        assertEquals(1 - 44 / 10_000f, seen(foe).health(), 1e-5f);
        assertNull(slot(20));
        assertTrue(happened("swing") > 0, "without them it hits like a stick");
        assertEquals(0, happened("refuse"), "the button was held");
        rest(1);
        press(0, EAST, ATTACK);
        assertEquals(1, happened("refuse"));
    }

    @Test
    void whatExplodesBurnsFreezesAndTeleports() {
        Scene level = Level.blank(1);
        Foe near = dummy(level, 9, 6), other = dummy(level, 9, 8), far = dummy(level, 9, 14);
        start(level, "0;0 tnt 1");
        press(0, EAST, ATTACK);
        assertEquals(1, game.entities().stream().filter(e -> e.type().equals(Look.THROWN + Goods.of("tnt").number)).count());
        rest(1);
        assertEquals(1, happened("burst"));
        assertTrue(seen(near).health() < 0.995f && seen(other).health() < 0.995f);
        assertEquals(1, seen(far).health());
        assertEquals(100, stat("health"));

        level = Level.blank(1);
        near = dummy(level, 6, 6);
        start(level, "0;0 torch 1");
        press(0, EAST, ATTACK);
        rest(5);
        assertEquals(1 - (10 + 24) / 10_000f, seen(near).health(), 4e-4f, "four seconds of fire");

        float[] walked = new float[2];
        for (int i = 0; i < 2; i++) {
            level = Level.blank(1);
            near = dummy(level, 12, 6);
            near.speed = 3;
            start(level, i == 0 ? "0;0 blue_ice 1" : "0;0 dirt 1");
            rest(1.4f);
            press(0, EAST, ATTACK);
            rest(2);
            walked[i] = 12 - seen(near).x();
        }
        assertTrue(walked[0] < walked[1] * 0.7f, walked[0] + " and " + walked[1]);

        start(Level.blank(2), "0;0 ender_pearl 2");
        press(0, EAST, ATTACK);
        rest(2);
        assertEquals(1, happened("teleport"));
        assertTrue(me().x() > 15 && me().x() < 20, "the door is closed: " + me().x());
        press(0, -EAST * 2, ATTACK);
        rest(2);
        assertTrue(me().z() > 0 && me().y() > -0.1f, me().toString());

        // What heals the players hurts skeletons.
        level = Level.blank(1);
        near = dummy(level, 3.7f, 6);
        near.damage = 60;
        near.range = 2;
        near.cooldown = 60;
        start(level, "0;0 splash_potion 1");
        for (int i = 0; i < 90 && happened("hurt") == 0; i++) press(0, EAST, 0);
        press(0, EAST, ATTACK);
        rest(0.5f);
        assertEquals(80, stat("health"));
        assertTrue(seen(near).health() < 1);
    }

    @Test
    void foodIsNotWasted() {
        start(Level.blank(1), "0;0 bread 2;1 spider_eye 20");
        for (int i = 0; i < 60; i++) press(0, EAST, ATTACK);
        assertEquals(2, stat("many0"), "nobody is hungry");
        assertEquals(1, happened("refuse"));
        press(0, EAST, Orders.hold(1));
        for (int i = 0; i < 900; i++) press(0, EAST, i % 2 * ATTACK);
        assertEquals(1, stat("health"), "bad food hurts but does not kill");
        press(0, EAST, Orders.hold(0));
        rest(1);
        events.clear();
        for (int i = 0; i < 60; i++) press(0, EAST, ATTACK);
        assertEquals(1, happened("eat"), "one for each press");
        assertEquals(21, stat("health"));
    }

    /** What the first blow of an enemy takes. */
    private float wound(String bag, float aim) {
        Scene level = Level.blank(1);
        Foe foe = dummy(level, 3.7f, 6);
        foe.damage = 20;
        foe.range = 2;
        start(level, bag);
        for (int i = 0; i < 90 && happened("hurt") == 0; i++) press(0, aim, 0);
        return amount("hurt");
    }

    @Test
    void armourAndShieldsProtect() {
        assertEquals(20, wound("0", EAST));
        assertEquals(14, wound("0;36 iron_helmet 1;37 iron_chestplate 1;38 iron_leggings 1;39 iron_boots 1", EAST), 0.01f);
        assertEquals(20 * 2 / 3f, wound("0;40 shield 1", EAST), 0.01f);
        assertEquals(1, happened("block"));
        assertEquals(20, wound("0;40 shield 1", -EAST), "from behind it does nothing");
        assertEquals(20, wound("0;0 shield 1;1 iron_helmet 1", EAST), "it has to be worn");
        assertTrue(wound("0;36 netherite_helmet 1;37 netherite_chestplate 1;38 netherite_leggings 1;39 netherite_boots 1", EAST) >= 8);
    }

    @Test
    void aTotemSavesOnce() {
        for (String bag : List.of("0;0 totem_of_undying 1", "0;40 totem_of_undying 1", "0;5 totem_of_undying 1")) {
            Scene level = Level.blank(1);
            Foe foe = dummy(level, 3.7f, 6);
            foe.damage = 500;
            foe.range = 2;
            start(level, bag);
            for (int i = 0; i < 90 && happened("hurt") == 0; i++) press(0, EAST, 0);
            boolean inHand = !bag.startsWith("0;5");
            assertEquals(inHand ? 1 : 0, happened("totem"));
            assertEquals(inHand ? 40 : 0, stat("health"));
            if (inHand) assertTrue(game.stats(1).keySet().stream().noneMatch(name -> name.startsWith("bag")));
            rest(4);
            assertTrue(happened("fallen") >= 1, "only once");
        }
    }

    @Test
    void wingsBringBackWhoeverFalls() {
        for (boolean wings : new boolean[] {true, false}) {
            Scene level = Level.blank(1);
            // Beyond the wall there is no floor.
            level.create("start").add(new Spawner("start")).entity().transform.position.set(-5, 0, 6);
            start(level, wings ? "0;37 elytra 1" : "0;37 iron_chestplate 1");
            for (int i = 0; i < 60 && me().y() > -11 && happened("fallen") == 0; i++) press(0, EAST, 0);
            rest(0.3f);
            assertEquals(wings ? 0 : 1, stat("falls"));
            assertEquals(wings ? 1 : 0, happened("teleport"));
        }
    }

    // ---- Where they come from ----

    @Test
    void anythingCanFallAndTheUsefulComesOften() {
        BitSet known = new BitSet();
        known.set(1, 1686);
        for (Goods goods : Goods.all()) assertTrue(Drops.anything(goods, Drops.luck(0, 0), known) > 0.01, goods.id);
        float[] gear = new float[2];
        for (int depth = 0; depth < 2; depth++) {
            Random random = new Random(7);
            Map<Goods.Use, Integer> uses = new HashMap<>();
            BitSet seen = new BitSet();
            for (int i = 0; i < 8000; i++) {
                Goods goods = Drops.pick(random, Drops.luck(4 * depth, 3 * depth), seen);
                int count = Drops.count(random, goods);
                assertTrue(count >= 1 && count <= goods.stack && count <= 16);
                seen.set(goods.number);
                uses.merge(goods.use, 1, Integer::sum);
                if (Drops.isGear(goods)) gear[depth] += Powers.price(goods);
            }
            assertTrue(seen.cardinality() > 1300, "only " + seen.cardinality());
            assertTrue(uses.get(Goods.Use.WEAPON) > 600 && uses.get(Goods.Use.WEAR) > 500 && uses.get(Goods.Use.EAT) > 1000 && uses.get(Goods.Use.SHIELD) > 10, uses.toString());
        }
        assertTrue(gear[1] > gear[0] * 1.5f, "better further in: " + gear[0] + " and " + gear[1]);
    }

    @Test
    void theFloorIsNeverFlooded() {
        // Everything to the floor, one by one, and each thing different.
        int dropped = 0;
        Scene level = Level.blank(1);
        level.create("goal").add(new Goal()).win = "never";
        dummy(level, 28, 18).boss = true;
        start(level, "0");
        for (int round = 0; round < 31; round++) {
            StringBuilder bag = new StringBuilder("0");
            for (int slot = 0; slot < Orders.BAG; slot++) bag.append(';').append(slot).append(' ').append(Goods.at(1 + round * Orders.BAG + slot).name()).append(" 1");
            game.keep();
            Moment.Hero hero = saved.moment.heroes().getFirst();
            game.leave(1);
            game.keep();
            saved.moment = new Moment(saved.moment.version(), "file", 0, List.of(), List.of(), saved.moment.enemies(), List.of(), saved.moment.loot(), List.of(),
                    List.of(new Moment.Hero("Ana", hero.x(), hero.y(), hero.z(), 0, 100, 100, 0, 0, true, bag.toString(), "")), saved.moment.logic(), 0, null);
            start(level, saved, "Ana");
            for (int slot = 0; slot < Orders.BAG; slot++) {
                input(1, 0, 0, Orders.order(Orders.DROP, slot, 0));
                game.tick(0.0001f);
                if (slot(slot) == null) dropped++;
            }
            events.addAll(game.drainEvents());
        }
        assertEquals(1000, dropped, "and the rest stays in the bag");
        List<EntityState> entities = game.entities();
        assertEquals(1000, entities.stream().filter(e -> e.type().startsWith(Look.DROP)).count());
        assertTrue(entities.size() < Message.MAX_ENTITIES);
        assertEquals(entities, ((Message.Snapshot) Message.decode(new Message.Snapshot(1, 1, entities, game.stats(1)).encode())).entities());
    }

    @Test
    void aLevelGivesAnyItem() {
        Scene level = Level.blank(1);
        Pickup item = level.create("item").add(new Pickup());
        item.entity().transform.position.set(5, 0, 6);
        item.item = " Golden_Apple";
        assertNull(item.goods(Items.USUAL));
        assertEquals("", item.checked(Items.USUAL).item);
        item.item = " golden_apple ";
        item.count = 1000;
        assertEquals(64, item.checked(Items.USUAL).count);
        item.count = 5;
        start(level, "0;0 golden_apple 62");
        for (int i = 0; i < 20; i++) press(1, EAST, 0);
        assertEquals(64, stat("many0"));
        assertEquals(3, stat("many1"));
        assertEquals(1, happened("pick"));
        // It waits for whoever has room.
        StringBuilder full = new StringBuilder("0");
        for (int slot = 0; slot < Orders.BAG; slot++) full.append(';').append(slot).append(slot == 7 ? " golden_apple 62" : " stone 64");
        start(level, full.toString().replace(" golden_apple 62", " stone 64"));
        for (int i = 0; i < 20; i++) press(1, EAST, 0);
        assertEquals(0, happened("pick"));
        start(level, full.toString());
        for (int i = 0; i < 20; i++) press(1, EAST, 0);
        assertEquals(64, stat("many7"));
        game.keep();
        assertEquals(3, saved.moment.loot().stream().filter(loot -> loot.type().startsWith(Look.DROP)).mapToInt(Moment.Loot::coins).sum(), "the rest is on the floor");
    }

    @Test
    void whatIsNewGoesToTheCollection() {
        Scene level = Level.blank(1);
        for (int i = 0; i < 2; i++) {
            Pickup item = level.create("item").add(new Pickup());
            item.entity().transform.position.set(5 + i * 3, 0, 6);
            item.item = "mace";
        }
        start(level, new Progress(), "Ana");
        assertEquals(2, stat("found"), "the sword and the bread");
        for (int i = 0; i < 50; i++) press(1, EAST, 0);
        assertEquals(2, happened("pick"));
        assertEquals(1, happened("found"));
        assertEquals(Goods.of("mace").number, amount("found"));
        assertEquals(3, stat("found"));
        game.keep();
        assertTrue(saved.found(Goods.of("mace").number) && saved.found(Goods.of("bread").number) && !saved.found(Goods.of("egg").number));
        assertEquals(3, saved.foundCount());
    }

    // ---- Saved games ----

    @Test
    void anOldSaveBecomesItems() {
        Progress old = new Gson().fromJson("{\"format\":1,\"room\":1,\"coins\":50,\"potions\":4,\"sword\":true,\"won\":false,\"depth\":1,\"might\":2,\"vigor\":0,\"spirit\":0,\"seconds\":12.5,\"falls\":1,\"best\":0.0,"
                + "\"moment\":{\"version\":\"crystal-depths 0.11.0\",\"level\":\"file\",\"heroes\":[{\"name\":\"Ana\",\"coins\":1}]}}", Progress.class);
        start(Level.blank(2), old, "Ana");
        assertEquals("minecraft:diamond_sword", slot(0).id);
        assertEquals(50, stat("coins"));
        assertEquals(4, stat("potions"));
        assertEquals(1, stat("room"));
        old.sword = false;
        start(Level.blank(2), old, "Ana");
        assertEquals("minecraft:stone_sword", slot(0).id);
    }

    @Test
    void everybodyKeepsTheirThings() {
        Scene level = Level.blank(2);
        Progress start = with("3;3 bow 1;4 arrow 40;36 iron_helmet 1");
        start(level, start, "Ana", "Leo", "Mia");
        assertEquals("minecraft:stone_sword", Goods.at((int) stat(2, "bag0")).id);
        input(2, 0, 0, Orders.order(Orders.MOVE, 0, 20) | Orders.hold(8));
        input(3, 0, 0, Orders.order(Orders.SELL, 1, 0));
        tick();
        List<Map<String, Float>> before = List.of(game.stats(1), game.stats(2), game.stats(3));
        game.leave(3);
        game.keep();
        Progress half = saved, door = saved.fromTheRoom();
        for (Progress from : List.of(half, door)) {
            // They come back in another order, and somebody new too.
            start(level, from);
            game.join(4, "Leo");
            game.join(5, "New");
            game.join(6, "Mia");
            game.join(7, "Ana");
            same(before.get(0), 7);
            same(before.get(1), 4);
            same(before.get(2), 6);
            assertEquals(1, Goods.at((int) stat(5, "bag0")).stack);
            assertNull(Goods.at((int) stat(5, "bag3")), "whoever is new does not get the bow of another");
        }
        // The host opens the game with another name.
        start(level, door);
        game.host("Bea");
        game.join(1, "Bea");
        same(before.get(0), 1);
        // The next level.
        half.won = true;
        half.moment = null;
        start(level, half, "Ana", "Leo");
        same(before.get(0), 1);
        same(before.get(1), 2);
        assertEquals(1, stat("depth"));
    }

    private void same(Map<String, Float> before, int id) {
        Map<String, Float> now = game.stats(id);
        for (Map<String, Float> stats : List.of(before, now)) stats.keySet().removeIf(name -> !name.matches("bag\\d+|many\\d+|held|coins|potions|found|armor"));
        assertEquals(before, now);
    }

    @Test
    void aLostTryGivesBackTheBagButNotTheMemory() {
        Scene level = Level.blank(1);
        Goal goal = level.create("goal").add(new Goal());
        goal.lives = 1;
        Pickup item = level.create("item").add(new Pickup());
        item.entity().transform.position.set(5, 0, 6);
        item.item = "mace";
        start(level, with("0;0 spider_eye 60"), "Ana", "Leo");
        for (int i = 0; i < 15; i++) press(1, EAST, 0);
        assertEquals(1, happened("found"));
        Foe foe = dummy(level, 8, 6);
        foe.damage = 1000;
        foe.range = 10;
        game.keep();
        saved.falls = 1;
        start(level, saved.fromTheRoom(), "Ana", "Leo");
        for (int i = 0; i < 200 && !game.over(); i++) press(0, EAST, 0);
        assertTrue(game.over() && !game.won());
        assertEquals("0;0 spider_eye 60", saved.bag);
        assertTrue(saved.found(Goods.of("mace").number));
        assertEquals("Ana", saved.owner);
        assertEquals("Leo", saved.friends.getFirst().name());
        assertEquals(Bag.start(false).text(), saved.friends.getFirst().bag());
    }

    // ---- Network ----

    @Test
    void aFullBagIsCheapToSend() {
        Random random = new Random(1);
        StringBuilder bag = new StringBuilder("0");
        for (int slot = 0; slot < Orders.BAG; slot++) bag.append(';').append(slot).append(' ').append(Goods.at(400 + slot).name()).append(" 1");
        start(Level.blank(1), bag.toString());
        Message.Snapshot last = null;
        int largest = 0, sum = 0;
        for (int i = 1; i <= 300; i++) {
            press(0, 0, i % 3 == 0 ? Orders.order(Orders.MOVE, random.nextInt(Orders.BAG), random.nextInt(Orders.BAG)) : 0);
            Message.Snapshot now = new Message.Snapshot(i, i, List.copyOf(game.entities()), Map.copyOf(game.stats(1)));
            assertTrue(now.stats().size() < 120);
            if (last != null) {
                Message.Delta delta = (Message.Delta) Message.decode(Message.since(last, now).encode());
                assertEquals(now.stats(), Message.apply(last, delta).stats());
                largest = Math.max(largest, delta.encode().length);
                sum += delta.encode().length;
            } else {
                assertTrue(now.encode().length < 4000, "" + now.encode().length);
            }
            last = now;
        }
        System.out.println("Orders, bytes per tick: " + sum / 299 + ", and " + largest + " at most");
        assertTrue(largest < 300, "" + largest);
    }
}
