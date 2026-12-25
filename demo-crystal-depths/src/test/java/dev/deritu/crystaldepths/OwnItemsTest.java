package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.net.GameServer;
import dev.deritu.blockgine.net.InputCommand;
import dev.deritu.blockgine.net.LocalConnection;
import dev.deritu.blockgine.logic.Liquid;
import dev.deritu.blockgine.logic.Script;
import dev.deritu.blockgine.scene.BoxCollider;
import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

/** The items that somebody makes for a game, with the server alone and in whole matches. */
class OwnItemsTest {
    private static final float STEP = 1 / 30f, EAST = (float) Math.PI / 2;
    private static final Gson GSON = new Gson();

    private static final class Play {
        final Scene level;
        final CrystalDepthsGame game;
        final List<GameEvent> events = new ArrayList<>();
        final Map<Integer, Integer> sent = new HashMap<>();
        Progress saved;

        Play(Scene level, Progress from, String... names) {
            this.level = level;
            game = new CrystalDepthsGame(Level.serializer().read(Level.serializer().write(level)), "old", from, p -> saved = GSON.fromJson(GSON.toJson(p), Progress.class));
            for (int i = 0; i < names.length; i++) game.join(i + 1, names[i]);
            rest(0.2f);
        }

        Play again(Scene level, String... names) {
            game.keep();
            return new Play(level, saved, names);
        }

        void press(int id, float x, float z, int buttons) {
            game.input(id, new InputCommand(sent.merge(id, 1, Integer::sum), x, z, EAST, buttons), STEP);
        }

        void tick() {
            game.tick(STEP);
            events.addAll(game.drainEvents());
        }

        void order(int buttons) {
            press(1, 0, 0, 0);
            press(1, 0, 0, buttons);
            tick();
        }

        void rest(float seconds) {
            for (int i = 0; i < Math.round(seconds / STEP); i++) {
                press(1, 0, 0, 0);
                tick();
            }
        }

        EntityState of(int id) {
            return game.entities().stream().filter(e -> e.id() == id).findFirst().orElseThrow();
        }

        EntityState enemy() {
            return game.entities().stream().filter(e -> e.type().startsWith(Foe.TYPE)).findFirst().orElse(null);
        }

        EntityState one(String type) {
            return game.entities().stream().filter(e -> e.type().startsWith(type)).findFirst().orElseThrow();
        }

        float stat(String name) {
            return game.stats(1).getOrDefault(name, 0f);
        }

        Items items() {
            return Items.of(level);
        }

        int count(String name) {
            int count = 0;
            for (int slot = 0; slot < Orders.SLOTS; slot++) if (stat("bag" + slot) == items().find(name).number) count += Math.max(1, (int) stat("many" + slot));
            return count;
        }

        long happened(String name) {
            return events.stream().filter(e -> e.name().equals(name)).count();
        }
    }

    static GameItem item(Scene level, String name, String kind, Consumer<GameItem> fill) {
        GameItem item = level.create(name).add(new GameItem());
        item.name = name;
        item.kind = kind;
        fill.accept(item);
        return item;
    }

    private static <T extends Component> T add(Scene level, float x, float z, T component) {
        var entity = level.create("thing");
        entity.transform.position.set(x, 0, z);
        return entity.add(component);
    }

    /** One that does nothing, in front of who starts. */
    private static Foe foe(Scene level, float ahead) {
        EntityState hero = new Play(level, new Progress(), "Ana").of(1);
        Foe foe = add(level, hero.x() + ahead, hero.z(), new Foe());
        foe.health = 1000;
        foe.damage = 0;
        foe.speed = 0;
        return foe;
    }

    /** A hero that starts with some things and nothing else. */
    private static Scene with(String carries, Consumer<Scene> fill) {
        Scene level = Level.blank(1);
        fill.accept(level);
        HeroKind kind = add(level, 0, 0, new HeroKind());
        kind.name = "Tester";
        kind.carries = carries;
        return level;
    }

    @Test
    void aNameMeansOneThing() {
        Scene level = new Scene();
        item(level, "Fire Sword 2", GameItem.MELEE, item -> { });
        item(level, "bread", GameItem.FOOD, item -> item.stack = 16);
        item(level, "fire sword 2!", GameItem.THROWN, item -> { });
        item(level, " -- ", GameItem.THROWN, item -> { });
        Items items = Items.of(Level.serializer().read(Level.serializer().write(level)));
        assertEquals(2, items.own().size(), "one name is taken twice, and another one says nothing");
        Goods sword = items.find(" fire sword 2");
        assertEquals(GameItem.MELEE, sword.own.kind);
        assertSame(sword, items.find("own:fire_sword_2"));
        assertSame(sword, items.at(sword.number));
        assertNotNull(items.find("bread").own);
        assertSame(Goods.of("bread"), items.find("minecraft:bread"));
        assertNull(items.find("own:apple"));
        assertNull(items.find(null));
        assertSame(Goods.of("apple"), items.find("apple"));
        assertEquals(List.of("fire_sword_2 1", "bread 3", "null 0"), items.list("fire sword 2, bread 3,, nothing 4").stream()
                .map(thing -> (thing.goods() == null ? null : Items.key(thing.goods().own.name)) + " " + thing.many()).toList());
        assertNull(Items.USUAL.at(sword.number), "a number of another game");
    }

    @Test
    void aStrangeFileGivesReasonableItems() {
        String text = """
                {"format": 1, "entities": [{"id": 1, "name": "x", "position": [0,0,0], "rotation": [0,0,0,1], "scale": [1,1,1], "components": [{"type": "game item", "data": {
                "name": "Bad\\n\\u00a7cthing with a name that is far too long to be read by anybody", "text": null, "kind": "ranged", "look": "minecraft:nothing", "model": null, "size": 999999, "rarity": "best",
                "price": -4, "stack": 2000000000, "damage": 999999, "speed": 999999, "flies": 999999, "spread": -7, "radius": 5000, "cost": -3, "effect": "levitation", "level": 99, "seconds": 999999, "push": -1}}]}]}""";
        GameItem read = Level.serializer().read(text).all(GameItem.class).getFirst(), item = read.checked();
        assertTrue(item.name.length() <= GameItem.MAX_NAME && !item.name.contains("\n") && !item.name.contains("\u00a7"), item.name);
        assertEquals("", item.text);
        assertEquals("minecraft:iron_sword", item.look);
        assertEquals(List.of("common", "", "", "minecraft:arrow"), List.of(item.rarity, item.effect, item.model, item.projectile));
        assertEquals(List.of(0, 1), List.of(item.price, item.stack));
        assertEquals(List.of(1000f, 5f, 30f, 0f, 8f, 0f, 0f, 4f), List.of(item.damage, item.speed, item.flies, item.spread, item.radius, item.cost, item.push, item.size));
        assertTrue(item.checked().impossible().isEmpty(), "what was put right is right");
        assertEquals(List.of("price", "damage", "speed", "push", "flies", "spread", "radius", "cost", "level", "seconds"), read.impossible().stream().map(GameItem.Limit::field).toList());
        assertThrows(IllegalArgumentException.class, () -> Level.serializer().read(text.replace("\"damage\": 999999", "\"damage\": 1e30")));
    }

    @Test
    void anOwnBlowIsAsItsAuthorSays() {
        Scene level = with("hammer", scene -> item(scene, "Hammer", GameItem.MELEE, item -> {
            item.damage = 200;
            item.speed = 1;
            item.reach = 5;
            item.push = 0;
            item.effect = "slowness";
        }));
        foe(level, 4.5f);
        Play play = new Play(level, new Progress(), "Ana");
        assertEquals(play.items().find("hammer").number, play.stat("bag0"));
        for (int i = 0; i < 90; i++) {
            play.press(1, 0, 0, CrystalDepthsGame.ATTACK);
            play.tick();
        }
        float lost = 1 - play.enemy().health();
        assertTrue(lost >= 0.4f && lost <= 0.8f, "three blows in three seconds, from further than a sword gets: " + lost);
        Scene shorter = Level.serializer().read(Level.serializer().write(level));
        shorter.all(GameItem.class).getFirst().reach = 1;
        play = new Play(shorter, new Progress(), "Ana");
        for (int i = 0; i < 90; i++) {
            play.press(1, 0, 0, CrystalDepthsGame.ATTACK);
            play.tick();
        }
        assertEquals(1, play.enemy().health(), "too far for it");
    }

    @Test
    void aWeaponShootsWithWhatItAsks() {
        Consumer<GameItem> gun = item -> {
            item.damage = 50;
            item.speed = 2;
            item.flies = 25;
            item.ammo = "bullet";
        };
        Scene level = with("gun, bullet 3", scene -> {
            item(scene, "gun", GameItem.RANGED, gun);
            item(scene, "bullet", GameItem.THROWN, item -> item.stack = 64);
        });
        foe(level, 7);
        Play play = new Play(level, new Progress(), "Ana");
        for (int i = 0; i < 150; i++) {
            play.press(1, 0, 0, CrystalDepthsGame.ATTACK);
            play.tick();
        }
        assertEquals(0.85f, play.enemy().health(), 0.001f, "three bullets");
        assertEquals(0, play.count("bullet"));
        assertEquals(3, play.happened("shoot"));

        Scene magic = with("wand", scene -> item(scene, "wand", GameItem.RANGED, item -> {
            gun.accept(item);
            item.ammo = "";
            item.cost = 40;
        }));
        foe(magic, 7);
        play = new Play(magic, new Progress(), "Ana");
        float mana = play.stat("mana");
        play.order(CrystalDepthsGame.ATTACK);
        assertEquals(mana - 40, play.stat("mana"), 1);
        play.rest(1);
        assertEquals(0.95f, play.enemy().health(), 0.001f);

        Scene unknown = with("gun", scene -> item(scene, "gun", GameItem.RANGED, item -> item.ammo = "nothing"));
        foe(unknown, 7);
        play = new Play(unknown, new Progress(), "Ana");
        for (int i = 0; i < 90; i++) {
            play.press(1, 0, 0, CrystalDepthsGame.ATTACK);
            play.tick();
        }
        assertEquals(0, play.happened("shoot"));
    }

    @Test
    void whatIsThrownBurstsAndLeavesItsEffect() {
        Scene level = with("bomb 5", scene -> item(scene, "bomb", GameItem.THROWN, item -> {
            item.stack = 16;
            item.damage = 100;
            item.radius = 3;
            item.effect = "fire";
            item.seconds = 5;
        }));
        foe(level, 5);
        Play play = new Play(level, new Progress(), "Ana");
        play.order(CrystalDepthsGame.ATTACK);
        assertEquals(4, play.count("bomb"));
        play.rest(1.5f);
        float after = play.enemy().health();
        assertTrue(after <= 0.9f, "it hurt: " + after);
        play.rest(3);
        assertTrue(play.enemy().health() < after, "and it goes on burning");
    }

    @Test
    void inWaterWhatIsThrownSinksAndWhatIsDroppedFloats() {
        Scene level = with("bomb 5", scene -> item(scene, "bomb", GameItem.THROWN, item -> item.stack = 16));
        EntityState start = new Play(level, new Progress(), "Ana").of(1);
        Liquid pool = add(level, start.x(), start.z(), new Liquid());
        pool.width = pool.depth = 16;
        pool.height = 5;
        Play play = new Play(level, new Progress(), "Ana");
        play.rest(3);
        play.order(CrystalDepthsGame.ATTACK);
        play.rest(0.1f);
        float before = play.one(Look.THROWN).y();
        play.rest(0.5f);
        assertTrue(play.one(Look.THROWN).y() < before - 0.4f, "from " + before + " to " + play.one(Look.THROWN).y());
        play.rest(2);
        play.order(Orders.order(Orders.DROP, 0, 0));
        play.rest(2);
        assertEquals(4.75f, play.one(Look.DROP).y(), 0.1f);
    }

    @Test
    void foodAndClothesGiveWhatTheySay() {
        Scene level = with("soup 2, robe", scene -> {
            item(scene, "soup", GameItem.FOOD, item -> {
                item.stack = 8;
                item.health = -30;
                item.mana = 10;
                item.effect = "speed";
                item.level = 2;
                item.seconds = 10;
            });
            item(scene, "robe", GameItem.WORN, item -> {
                item.armor = 0;
                item.health = 50;
                item.pace = 1.5f;
            });
        });
        Play play = new Play(level, new Progress(), "Ana");
        assertEquals(150, play.stat("maxHealth"), 0.5f, play.game.stats(1).toString());
        play.rest(1);
        float before = play.stat("health");
        for (int i = 0; i < 75; i++) {
            play.press(1, 0, 0, CrystalDepthsGame.ATTACK);
            play.tick();
        }
        play.press(1, 0, 0, 0);
        assertEquals(1, play.count("soup"));
        assertTrue(play.stat("health") < before, "poor cook");
        assertTrue(play.stat(Status.SPEED.stat) > 0);
    }

    /** The guest and the server have to agree on each step, also with something that makes it faster. */
    @Test
    void clothesThatMakeFasterArePredicted() {
        Scene level = with("boots", scene -> item(scene, "boots", GameItem.WORN, item -> {
            item.slot = "feet";
            item.pace = 1.7f;
        }));
        Play play = new Play(level, new Progress(), "Ana");
        HeroPredictor predictor = new HeroPredictor(() -> level);
        predictor.world(play.game.entities());
        predictor.reset(play.of(1), play.game.stats(1));
        Random random = new Random(3);
        float x = 0, z = 0, fastest = 0;
        for (int i = 0; i < 300; i++) {
            if (i % 20 == 0) {
                x = random.nextInt(3) - 1;
                z = x == 0 ? 1 : 0;
            }
            EntityState before = play.of(1);
            InputCommand command = new InputCommand(1000 + i, x, z, 0, 0);
            play.game.input(1, command, STEP);
            predictor.world(play.game.entities());
            predictor.apply(command, STEP);
            play.tick();
            fastest = Math.max(fastest, (float) Math.hypot(play.of(1).x() - before.x(), play.of(1).z() - before.z()) / STEP);
            assertEquals(play.of(1).x(), predictor.state(play.of(1)).x(), 0.02f, "step " + i);
            assertEquals(play.of(1).z(), predictor.state(play.of(1)).z(), 0.02f, "step " + i);
        }
        assertEquals(PlayerMotion.SPEED * 1.7f, fastest, 0.3f);
    }

    /** Everything that can give an item: the floor, a chest, an enemy, a villager and a script. */
    @Test
    void itComesFromEverywhere() {
        Scene level = with("coal", scene -> {
            item(scene, "gem", GameItem.KEY, item -> {
                item.stack = 64;
                item.price = 7;
            });
            item(scene, "axe", GameItem.MELEE, item -> {
                item.damage = 1000;
                item.price = 7;
            });
        });
        EntityState hero = new Play(level, new Progress(), "Ana").of(1);
        add(level, hero.x(), hero.z(), new Pickup()).item = "axe";
        Foe foe = foe(level, 2);
        foe.health = 1;
        foe.drops = "gem 3";
        foe.coins = 50;
        Script script = add(level, 0, 0, new Script());
        script.text = """
                on start
                  for player in players()
                    give(player, "Gem", 2)
                  end
                end
                """;
        assertNull(script.mistake(), script.mistake() == null ? "" : script.mistake().text + " " + script.mistake().line);
        level.all(Spawner.class).stream().filter(spawner -> spawner.kind.equals("chest")).findFirst().orElseThrow().gives = "gem 5, axe";
        Merchant merchant = add(level, hero.x(), hero.z() + 1.5f, new Merchant());
        merchant.sells = "gem, axe";
        Play play = new Play(level, new Progress(), "Ana");
        play.rest(0.5f);
        assertEquals(1, play.count("axe"), "from the floor");
        assertEquals(2, play.count("gem"), "from the script");
        assertTrue(play.events.stream().anyMatch(e -> e.name().equals("pick") && e.amount() == play.items().find("axe").number));
        assertEquals(0, play.happened("found"), "the collection is of Minecraft");
        play.order(Orders.hold(2));
        for (int i = 0; i < 60; i++) {
            play.press(1, 0, 0, CrystalDepthsGame.ATTACK);
            play.tick();
        }
        // The enemy lies two metres ahead.
        for (int i = 0; i < 20; i++) {
            play.press(1, 1, 0, 0);
            play.tick();
        }
        for (int i = 0; i < 20; i++) {
            play.press(1, -1, 0, 0);
            play.tick();
        }
        assertEquals(5, play.count("gem"), "from the enemy");
        Items items = play.items();
        List<Trades.Offer> offers = Trades.of(merchant, items);
        int offer = offers.stream().map(o -> o.ware().goods()).toList().indexOf(items.find("gem"));
        assertTrue(offer >= 0);
        assertEquals(7, offers.get(offer).coins());
        float coins = play.stat("coins");
        play.order(Orders.order(Orders.TRADE, offer, 0));
        assertEquals(6, play.count("gem"), "from the villager, with " + coins);
        assertEquals(coins - 7, play.stat("coins"));
    }

    @Test
    void aKeyWorksOnlyNextToItsGate() {
        Scene level = with("gate key, gate key", scene -> item(scene, "gate key", GameItem.KEY, item -> {
            item.signal = "open";
            item.near = "The Gate";
        }));
        EntityState hero = new Play(level, new Progress(), "Ana").of(1);
        var gate = level.create("the gate");
        gate.transform.position.set(hero.x() + 6, 0, hero.z());
        gate.add(new BoxCollider(1, 4, 4));
        dev.deritu.blockgine.logic.Message told = add(level, 0, 0, new dev.deritu.blockgine.logic.Message());
        told.on = "open";
        told.text = "It opens";
        Play play = new Play(level, new Progress(), "Ana");
        int keys = play.count("gate key");
        play.order(CrystalDepthsGame.ATTACK);
        assertEquals(List.of(0L, 1L), List.of(play.happened("key"), play.happened("refuse")), "too far");
        for (int i = 0; i < 40; i++) {
            play.press(1, 1, 0, 0);
            play.tick();
        }
        play.order(CrystalDepthsGame.ATTACK);
        assertEquals(1, play.happened("key"));
        assertEquals(keys - 1, play.count("gate key"), "it is spent");
    }

    @Test
    void scriptsAskForItemsAndTakeThem() {
        Scene level = with("gem 4", scene -> item(scene, "gem", GameItem.KEY, item -> item.stack = 64));
        Script script = add(level, 0, 0, new Script());
        script.text = """
                on start
                  for player in players()
                    if has(player, "gem", 3) and not has(player, "gem", 5) and take(player, "gem", 3) and not take(player, "gem", 3)
                      give(player, "coins", 9)
                    end
                  end
                end
                """;
        assertNull(script.mistake(), script.mistake() == null ? "" : script.mistake().text + " " + script.mistake().line);
        Play play = new Play(level, new Progress(), "Ana");
        play.rest(0.3f);
        assertEquals(1, play.count("gem"));
        assertEquals(9, play.stat("coins"));
    }

    /** The words came later than the scripts, so a function of somebody with that name goes on. */
    @Test
    void anOldScriptKeepsItsOwnWords() {
        Scene level = with("apple 4", scene -> { });
        Script script = add(level, 0, 0, new Script());
        script.text = """
                function has(what)
                  return what == "that"
                end
                on start
                  for player in players()
                    if has("that") and not has("this")
                      give(player, "coins", 9)
                    end
                  end
                end
                """;
        assertNull(script.mistake(), script.mistake() == null ? "" : script.mistake().text + " " + script.mistake().line);
        Play play = new Play(level, new Progress(), "Ana");
        play.rest(0.3f);
        assertEquals(9, play.stat("coins"));
    }

    @Test
    void aTableEnchantsWhatItSays() {
        Scene level = new Scene();
        item(level, "blade", GameItem.MELEE, item -> { });
        item(level, "bow of mine", GameItem.RANGED, item -> { });
        item(level, "coat", GameItem.WORN, item -> { });
        item(level, "ring", GameItem.WORN, item -> item.armor = 0);
        item(level, "plain", GameItem.MELEE, item -> item.enchants = false);
        item(level, "bomb", GameItem.THROWN, item -> { });
        item(level, "pie", GameItem.FOOD, item -> { });
        Items items = Items.of(level);
        java.util.Map<String, String> can = new java.util.TreeMap<>();
        for (Goods goods : items.own()) {
            List<Enchant> all = java.util.Arrays.stream(Enchant.values()).filter(enchant -> enchant.fits(goods)).toList();
            assertEquals(!all.isEmpty(), Enchanting.takes(Ware.of(goods)), goods.id);
            can.put(goods.own.name, all.isEmpty() ? "" : all.contains(Enchant.SHARPNESS) ? "sword" : all.contains(Enchant.POWER) ? "bow" : all.contains(Enchant.PROTECTION) ? "armour" : "?");
        }
        assertEquals("{blade=sword, bomb=, bow of mine=bow, coat=armour, pie=, plain=, ring=}", can.toString());
        Ware sharp = Enchanting.offer(new Enchanter(), 0, Ware.of(items.find("blade")), 2);
        assertTrue(sharp.enchanted());
        assertSame(items.find("blade"), items.ware(sharp.code()).goods(), "a save finds it again");
    }

    /** What a save has is the name, so the order of the items may change. What is gone waits in the save for its return. */
    @Test
    void aSaveGoesOnWhenTheItemsChange() {
        Consumer<Scene> two = scene -> {
            item(scene, "gem", GameItem.KEY, item -> item.stack = 64);
            item(scene, "axe", GameItem.MELEE, item -> { });
        };
        Scene level = with("gem 4, axe, bread 2", two);
        Play play = new Play(level, new Progress(), "Ana");
        assertEquals(4, play.count("gem"));

        Scene turned = with("bread", scene -> {
            item(scene, "new", GameItem.KEY, item -> { });
            item(scene, "axe", GameItem.MELEE, item -> { });
            item(scene, "gem", GameItem.KEY, item -> item.stack = 64);
        });
        Play after = play.again(turned, "Ana");
        assertEquals(List.of(4, 1, 0), List.of(after.count("gem"), after.count("axe"), after.count("new")));

        Scene without = with("bread", scene -> item(scene, "axe", GameItem.MELEE, item -> { }));
        after = play.again(without, "Ana");
        assertEquals(1, after.count("axe"));
        assertEquals(2, after.count("minecraft:bread"));
        for (int slot = 0; slot < Orders.SLOTS; slot++) assertNotEquals(play.items().find("gem").number + 1f, after.stat("bag" + slot));
        after.rest(1);
        after = after.again(with("bread", scene -> { }), "Ana");
        assertEquals(2, after.count("minecraft:bread"), "and without any of them");
        after.rest(1);
        after = after.again(turned, "Ana");
        assertEquals(List.of(4, 1, 2), List.of(after.count("gem"), after.count("axe"), after.count("minecraft:bread")), "they come back after two games without them");
    }

    @Test
    void whatIsGoneKeepsAPlaceOnlyWhileThereIsOne() {
        String saved = "0;0 own:gem 4;1 bread 2;" + Orders.WORN + " own:hat 1 protection*2";
        Bag bag = Bag.read(saved);
        assertEquals(0, bag.many(0));
        assertEquals("0;1 bread 2;0 own:gem 4;" + Orders.WORN + " own:hat 1 protection*2", bag.text());
        bag.add(Goods.of("apple"), 1);
        assertTrue(bag.text().contains(";0 apple 1") && bag.text().contains(";2 own:gem 4"), bag.text());
        for (int slot = 2; slot < Orders.BAG; slot++) bag.receive(new Ware(Goods.of("diamond_sword"), 0), 1);
        assertFalse(bag.text().contains("own:gem"), bag.text());
        assertTrue(bag.text().contains("own:hat"));
        assertEquals("0", Bag.read("0;0 own:" + "x".repeat(500) + " 1;1 own:gem 0;2 own:gem 99;-1 own:gem 1;999 own:gem 1").text());
    }

    // ---- Whole matches ----

    /** Players that go through the real network client. Returns the seconds of play, or less than 0 when they did not win. */
    private static float play(Scene scene, int players, int latency, int seconds, Map<String, Integer> events) {
        String file = Level.serializer().write(scene);
        long[] now = {0};
        GameServer server = new GameServer(new CrystalDepthsGame(Level.serializer().read(file), new Progress(), p -> { }), 30, DepthsAssets.open(), List.of());
        List<GameClient> clients = new ArrayList<>();
        List<DepthsBot> bots = new ArrayList<>();
        for (int i = 0; i < players; i++) {
            LocalConnection[] pair = LocalConnection.pair(() -> now[0], latency, latency / 4);
            server.accept(pair[0]);
            GameClient client = new GameClient(pair[1], CrystalDepthsGame.VERSION, "Bot " + i, "", new HeroPredictor(() -> Level.serializer().read(file)), null);
            if (i == 0) client.onEvent(e -> events.merge(e.name(), 1, Integer::sum));
            clients.add(client);
            Scene known = Level.serializer().read(file);
            bots.add(new DepthsBot(client, () -> known));
        }
        GameClient first = clients.getFirst();
        for (int tick = 0; tick < seconds * 30; tick++) {
            if (first.stats().getOrDefault("won", 0f) > 0) return tick / 30f;
            now[0] += 33;
            server.tick();
            for (int i = 0; i < clients.size(); i++) {
                clients.get(i).poll();
                clients.get(i).advance(STEP);
                bots.get(i).tick();
            }
        }
        return -1;
    }

    /** The boss that holds the crystal has a hundred times the health of the others. */
    private static Scene giant(Consumer<GameItem> weapon, String kind) {
        // The bot only looks for the enemies of a game in a level of any shape.
        Scene level = Level.free();
        item(level, "Slayer", kind, weapon);
        add(level, 4, 7, new Pickup()).item = "slayer";
        Foe boss = add(level, 10, -10, new Foe());
        boss.health = 12_000;
        boss.damage = 4;
        boss.speed = 1.5f;
        boss.boss = true;
        return level;
    }

    @Test
    void theBotWinsWithAnOwnWeaponAndNotWithoutIt() {
        Map<String, Consumer<GameItem>> weapons = new HashMap<>();
        weapons.put(GameItem.MELEE, item -> {
            item.damage = 900;
            item.speed = 1.2f;
            item.reach = 3;
        });
        weapons.put(GameItem.RANGED, item -> {
            item.damage = 900;
            item.speed = 1.5f;
            item.cost = 1;
        });
        weapons.forEach((kind, weapon) -> {
            for (int players = 1; players <= 2; players++) {
                Map<String, Integer> events = new HashMap<>();
                float seconds = play(giant(weapon, kind), players, players == 1 ? 0 : 60, 120, events);
                System.out.printf("Own %s weapon, %d players: %.0f s%n", kind, players, seconds);
                assertTrue(seconds > 0, kind + " with " + players + ": " + events);
            }
            Scene without = giant(weapon, kind);
            without.all(Pickup.class).forEach(lying -> lying.item = "stick");
            assertTrue(play(without, 1, 0, 120, new HashMap<>()) < 0, "it can be won without it");
        });
    }

    @Test
    void theBotOpensAGateWithAnOwnKey() {
        for (boolean there : new boolean[] {true, false}) {
            Scene level = FreeLevels.tower();
            // The goal waits for the key too.
            item(level, "old key", GameItem.KEY, item -> item.signal = "with the key");
            level.all(dev.deritu.crystaldepths.Goal.class).forEach(goal -> goal.win = "with the key");
            level.entities().stream().filter(entity -> entity.get(Spawner.class) != null && entity.get(Spawner.class).kind.equals("altar")).toList().forEach(dev.deritu.blockgine.scene.Entity::remove);
            if (level.all(dev.deritu.crystaldepths.Goal.class).isEmpty()) add(level, 6, 6, new Goal()).win = "with the key";
            EntityState hero = new Play(level, new Progress(), "Ana").of(1);
            if (there) add(level, hero.x() + 1, hero.z() + 1, new Pickup()).item = "old key";
            assertEquals(there, play(level, 2, 60, 60, new HashMap<>()) > 0);
        }
    }
}
