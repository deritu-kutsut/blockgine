package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.crystaldepths.GameAbility.Does;
import dev.deritu.crystaldepths.GameAbility.Shape;
import dev.deritu.blockgine.logic.Hazard;
import dev.deritu.blockgine.logic.Tasks;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.net.InputCommand;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.ui.UiDocument;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The rules of a whole game, see {@link GameRules}. */
class GameRulesTest {
    private static final float STEP = 1 / 30f;
    @TempDir
    Path folder;
    private CrystalDepthsGame game;
    private Progress saved;
    private final List<GameEvent> events = new ArrayList<>();
    private int sequence;

    static GameRules rules(Consumer<GameRules> change) {
        GameRules rules = new GameRules();
        change.accept(rules);
        return rules;
    }

    /** A room with a place at 8, 6 that hurts so much. */
    private static Scene level(float damage) {
        Scene level = Level.blank(1);
        Entity place = level.create("spikes");
        place.transform.position.set(8, 0, 6);
        Hazard hazard = place.add(new Hazard());
        hazard.width = hazard.depth = hazard.height = 2;
        hazard.damage = damage;
        return level;
    }

    private void start(Scene level, Consumer<GameRules> change, Progress progress, int players) {
        rules(change).play(level);
        // As everybody gets it.
        game = new CrystalDepthsGame(Level.serializer().read(Level.serializer().write(level)), progress, p -> saved = p);
        for (int i = 1; i <= players; i++) game.join(i, "Bot " + i);
        rest(0.2f);
    }

    private EntityState being(int id) {
        return game.entities().stream().filter(e -> e.id() == id).findFirst().orElseThrow();
    }

    private float stat(int id, String name) {
        return game.stats(id).getOrDefault(name, 0f);
    }

    private void tick() {
        game.tick(STEP);
        events.addAll(game.drainEvents());
    }

    private void rest(float seconds) {
        for (int i = 0; i < seconds / STEP; i++) tick();
    }

    private void press(int id, float x, float z, int buttons) {
        game.input(id, new InputCommand(++sequence, x, z, 0, buttons), STEP);
        tick();
    }

    private void walk(int id, float x, float z) {
        for (int i = 0; i < 400 && being(id).health() > 0; i++) {
            float dx = x - being(id).x(), dz = z - being(id).z(), far = (float) Math.hypot(dx, dz);
            if (far < 0.12f) return;
            float speed = Math.min(1, far / (PlayerMotion.SPEED * STEP));
            press(id, dx / far * speed, dz / far * speed, 0);
        }
    }

    // ---- What they are ----

    @Test
    void newOnesSayNothingAndEachValueIsOne() throws Exception {
        assertTrue(new GameRules().usual());
        assertTrue(new GameRules().checked().usual(), "what is checked is the same");
        for (Field field : GameRules.class.getFields()) {
            if (Modifier.isStatic(field.getModifiers())) continue;
            GameRules rules = new GameRules();
            Object now = field.get(rules);
            field.set(rules, now instanceof Boolean yes ? (Object) !yes : now instanceof Float number ? (Object) (number + 0.5f) : now instanceof Integer count ? (Object) (count - 1) : "x");
            assertFalse(rules.usual(), field.getName());
            GameRules other = new GameRules();
            other.set(rules);
            assertEquals(field.get(rules), field.get(other), field.getName());
        }
    }

    @Test
    void whatStrangersWriteStaysWithinLimits() throws Exception {
        for (Object[] wild : new Object[][] {{Float.NaN, Integer.MIN_VALUE, null}, {Float.POSITIVE_INFINITY, Integer.MAX_VALUE, "\u0000\n".repeat(5000)}, {Float.NEGATIVE_INFINITY, -1, "coin 999999999, own:x -4"}, {-1e30f, 77, " "}}) {
            GameRules rules = new GameRules();
            for (Field field : GameRules.class.getFields()) {
                if (Modifier.isStatic(field.getModifiers())) continue;
                if (field.getType() == float.class) field.set(rules, wild[0]);
                else if (field.getType() == int.class) field.set(rules, wild[1]);
                else if (field.getType() == String.class) field.set(rules, wild[2]);
            }
            GameRules sane = rules.checked();
            assertTrue(sane.health >= 1 && sane.health <= 1000 && sane.speed >= 0.3f && sane.speed <= 2 && sane.weight >= 0.3f && sane.weight <= 3 && sane.secondsDown >= 0.5f && sane.secondsDown <= 30, "" + wild[0]);
            assertTrue(sane.slots >= 0 && sane.slots <= Orders.BAG && sane.hearts >= 0 && sane.hearts <= GameRules.MOST_HEARTS && sane.lives >= 0);
            assertTrue(sane.coinName.length() <= GameRules.MAX_NAME && sane.energyName.length() <= GameRules.MAX_NAME);
            start(level(5), r -> r.set(rules), new Progress(), 1);
            walk(1, 8, 6);
            rest(3);
            assertTrue(Float.isFinite(being(1).x()) && Float.isFinite(stat(1, "mana")));
        }
    }

    // ---- The files ----

    @Test
    void aGameWithoutTheFileIsLetterByLetterAsAlways() throws Exception {
        Files.createDirectories(folder.resolve("scenes"));
        String text = Level.serializer().write(level(5)).replace("\n", "\r\n");
        Files.writeString(DepthsAssets.scene(folder, "level 1"), text);
        assertArrayEquals(text.getBytes(java.nio.charset.StandardCharsets.UTF_8), played("level 1"));
        Files.writeString(folder.resolve(DepthsAssets.RULES), DepthsAssets.write(new GameRules()));
        assertArrayEquals(text.getBytes(java.nio.charset.StandardCharsets.UTF_8), played("level 1"), "and with one that says nothing");
        Files.writeString(folder.resolve(DepthsAssets.RULES), DepthsAssets.write(rules(r -> r.oneHit = true)));
        Scene now = Level.serializer().read(new String(played("level 1"), java.nio.charset.StandardCharsets.UTF_8));
        assertTrue(GameRules.of(now).oneHit);
        Files.delete(folder.resolve(DepthsAssets.RULES));
        assertArrayEquals(text.getBytes(java.nio.charset.StandardCharsets.UTF_8), played("level 1"), "it is read again");
    }

    private byte[] played(String level) {
        return DepthsAssets.open(folder, () -> level, new dev.deritu.blockgine.plugin.Extensions()).read(dev.deritu.blockgine.core.ResourceId.parse(Level.SCENE));
    }

    @Test
    void aDamagedFileIsRefused() throws Exception {
        for (String text : new String[] {"", "{", "{}", Level.serializer().write(new Scene()), " ".repeat(DepthsAssets.MAX_RULES + 1)}) {
            assertThrows(IllegalArgumentException.class, () -> DepthsAssets.rules(text));
        }
        Files.writeString(folder.resolve(DepthsAssets.RULES), " ".repeat(DepthsAssets.MAX_RULES + 1));
        assertThrows(IllegalArgumentException.class, () -> DepthsAssets.rulesText(folder));
    }

    // ---- What a level becomes ----

    @Test
    void theGoalOfALevelWinsWhereItSaysSomethingAndBringsNothingBack() {
        Scene level = level(5);
        Goal goal = level.create("goal").add(new Goal());
        goal.lives = 7;
        goal.coins = 30;
        goal.sword = true;
        GameRules rules = rules(r -> {
            r.lives = 2;
            r.jump = 2;
            r.coins = r.fighting = false;
            r.slots = 0;
        });
        rules.play(level);
        assertEquals(7, goal.lives());
        assertEquals(2, goal.jump());
        assertTrue(goal.noFighting);
        assertEquals(0, goal.coins);
        assertFalse(goal.sword);
        String once = Level.serializer().write(level);
        rules.play(level);
        assertEquals(level.all(GameRules.class).size(), 1);
        assertEquals(Level.serializer().read(once).all(Goal.class).getFirst().jump(), goal.jump());
        Scene bare = level(5);
        rules(r -> r.lives = 2).play(bare);
        assertEquals(2, Goal.of(bare).lives());
    }

    @Test
    void whatIsNotInTheGameIsNotInItsLevels() {
        Scene level = level(5);
        FreeLevels.put(level, "chest", 3, 0, 3, 0);
        level.create("shop").add(new Merchant());
        level.create("table").add(new Enchanter());
        Pickup coins = level.create("coins").add(new Pickup());
        coins.coins = 5;
        Pickup both = level.create("both").add(new Pickup());
        both.coins = 5;
        both.item = "bread";
        Pickup told = level.create("told").add(new Pickup());
        told.coins = 5;
        told.signal = "found";
        Tasks tasks = level.create("tasks").add(new Tasks());
        Tasks.Task task = new Tasks.Task();
        task.coins = 9;
        task.item = "bread";
        tasks.tasks.add(task);
        rules(r -> r.coins = false).play(level);
        assertEquals(0, level.all(Merchant.class).size());
        assertEquals(1, level.all(Enchanter.class).size(), "that one still takes lapis lazuli");
        assertEquals(List.of("both", "told"), level.all(Pickup.class).stream().map(pickup -> pickup.entity().name).toList());
        assertEquals(0, both.coins + told.coins + task.coins);
        assertEquals("bread", task.item);
        rules(r -> r.slots = 0).play(level);
        assertEquals(List.of("told"), level.all(Pickup.class).stream().map(pickup -> pickup.entity().name).toList());
        assertEquals(0, level.all(Enchanter.class).size());
        assertTrue(level.all(Spawner.class).stream().noneMatch(spawner -> spawner.kind.equals("chest")));
        assertEquals("", task.item);
    }

    // ---- Health ----

    @Test
    void everyWoundTakesTheSameAndThenNothingForAMoment() {
        start(level(35), r -> {
            r.health = 3;
            r.eachWound = 1;
        }, new Progress(), 1);
        walk(1, 8, 6);
        float before = events.stream().filter(e -> e.name().equals("hurt")).count();
        rest(0.5f);
        assertTrue(before <= 1);
        assertEquals(2 / 3f, being(1).health(), 0.01f);
        rest(1);
        assertEquals(1 / 3f, being(1).health(), 0.01f);
    }

    @Test
    void oneHitIsEnough() {
        start(level(1), r -> r.oneHit = true, new Progress(), 1);
        walk(1, 8, 6);
        rest(0.7f);
        assertEquals(0, being(1).health());
    }

    @Test
    void healthComesBackSomeTimeAfterTheLastWound() {
        start(level(30), r -> r.healthEachSecond = 10, new Progress(), 1);
        walk(1, 8, 6);
        rest(0.1f);
        float hurt = being(1).health();
        assertTrue(hurt < 1);
        walk(1, 3, 6);
        assertTrue(being(1).health() <= hurt);
        rest(GameRules.CALM + 1);
        assertTrue(being(1).health() > hurt + 0.05f);
        rest(20);
        assertEquals(1, being(1).health());
    }

    /** A level like {@link #level}, whose hero has one ability of its own that shields. */
    private static Scene shielded(float amount) {
        Scene level = level(1);
        level.create("ability").add(OwnAbilitiesTest.ability("Bubble", Shape.AROUND, a -> {
            a.cost = 40;
            a.rest = 60;
        }, OwnAbilitiesTest.effect(Does.SHIELD, e -> {
            e.amount = amount;
            e.seconds = 30;
        })));
        level.create("hero").add(OwnAbilitiesTest.hero("Bubble", ""));
        return level;
    }

    @Test
    void aShieldStopsOneWholeBlowWhereOneIsEnough() {
        start(shielded(5), r -> r.oneHit = true, new Progress(), 1);
        press(1, 0, 0, CrystalDepthsGame.SPIN);
        rest(0.5f);
        assertTrue(stat(1, "guard") > 0);
        walk(1, 8, 6);
        for (int i = 0; i < 30 && stat(1, "guard") > 0; i++) tick();
        assertEquals(0, stat(1, "guard"), "it is spent");
        assertEquals(1, being(1).health(), "and it stopped all of it");
        rest(3);
        assertEquals(0, being(1).health(), "the next one is not stopped");
    }

    @Test
    void anOwnAbilityIsFreeWithoutEnergyAndStillRests() {
        start(shielded(5), r -> r.energy = false, new Progress(), 1);
        float mana = stat(1, "mana");
        press(1, 0, 0, CrystalDepthsGame.SPIN);
        rest(0.5f);
        assertTrue(stat(1, "guard") > 0);
        assertEquals(mana, stat(1, "mana"));
        long casts = events.stream().filter(e -> e.name().equals("cast")).count();
        press(1, 0, 0, CrystalDepthsGame.SPIN);
        rest(0.5f);
        assertEquals(casts, events.stream().filter(e -> e.name().equals("cast")).count(), "it is resting");
    }

    // ---- What a hero has ----

    @Test
    void withoutEnergyTheAbilitiesAreFree() {
        start(level(5), r -> r.energy = false, new Progress(), 1);
        float mana = stat(1, "mana");
        press(1, 0, 0, CrystalDepthsGame.SPIN);
        rest(0.1f);
        assertTrue(events.stream().anyMatch(e -> e.name().equals("spin")), "" + events.stream().map(GameEvent::name).distinct().toList());
        assertEquals(mana, stat(1, "mana"));
    }

    @Test
    void theEnergyIsAsMuchAsTheySay() {
        start(level(5), r -> {
            r.mostEnergy = 50;
            r.energyEachSecond = 0;
        }, new Progress(), 1);
        assertEquals(50, stat(1, "mana"));
        press(1, 0, 0, CrystalDepthsGame.SPIN);
        float left = stat(1, "mana");
        assertTrue(left < 50);
        rest(3);
        assertEquals(left, stat(1, "mana"));
    }

    @Test
    void aBagWithFewerSlotsLeavesTheRestOnTheFloor() {
        Progress progress = new Progress();
        progress.coins = 40;
        start(level(5), r -> { }, progress, 1);
        assertEquals(40, stat(1, "coins"));
        Bag full = new Bag(Items.USUAL);
        for (int i = 0; i < 12; i++) full.add(Ware.of("iron_sword"), 1);
        String text = full.text();
        Scene small = Level.blank(1);
        rules(r -> r.slots = 4).play(small);
        Bag four = Bag.read(text, Items.of(small));
        int swords = 0;
        for (int slot = 0; slot < Orders.BAG; slot++) if (four.at(slot) != null) {
            assertTrue(slot < 4);
            swords++;
        }
        assertEquals(4, swords);
        assertEquals(8, four.spilled().values().stream().mapToInt(Integer::intValue).sum());
        assertEquals(1, four.add(Ware.of("iron_sword"), 1) == 0 ? 1 : 0, "and there is no room for more");
        Scene none = Level.blank(1);
        rules(r -> r.slots = 0).play(none);
        assertEquals(new Bag(Items.USUAL).text(), Bag.read(text, Items.of(none)).text());
        assertEquals(text, Bag.read(text).text(), "in the usual one nothing moves");
    }

    @Test
    void whatIsNotInTheGameIsNotCarriedIntoIt() {
        Progress progress = new Progress();
        progress.coins = 40;
        progress.potions = 3;
        start(level(5), r -> {
            r.coins = r.potions = false;
            r.slots = 0;
        }, progress, 1);
        assertEquals(0, stat(1, "coins"));
        assertEquals(0, stat(1, "potions"));
        assertEquals("", new Object() { String bag() { StringBuilder all = new StringBuilder(); for (int i = 0; i < Orders.SLOTS; i++) if (stat(1, "item" + i) != 0) all.append(i); return all.toString(); } }.bag());
    }

    // ---- Falls ----

    @Test
    void theyComeBackWhenAndWhereTheRulesSay() {
        start(level(1000), r -> {
            r.secondsDown = 1;
            r.comesBack = GameRules.THERE;
        }, new Progress(), 1);
        walk(1, 8, 6);
        rest(0.7f);
        assertEquals(0, being(1).health());
        float x = being(1).x();
        rest(0.8f);
        assertEquals(1, being(1).health(), "after a second");
        assertEquals(x, being(1).x(), 4.5f);
        assertTrue(being(1).x() < x - 0.5f, "and not where it kills again");
        rest(1);
        assertEquals(1, being(1).health());
        start(level(1000), r -> r.secondsDown = 1, new Progress(), 1);
        x = being(1).x();
        walk(1, 8, 6);
        rest(1.7f);
        assertEquals(x, being(1).x(), 0.5f, "and as always, where they began");
    }

    @Test
    void theTeamHasSoManyLives() {
        start(level(1000), r -> {
            r.lives = 2;
            r.secondsDown = 0.5f;
        }, new Progress(), 1);
        for (int i = 0; i < 3; i++) {
            assertEquals(0, stat(1, "lost"), "after " + i);
            walk(1, 8, 6);
            rest(1.2f);
        }
        assertTrue(stat(1, "lost") > 0);
    }

    @Test
    void nobodyIsRaisedWhereCompanionsDoNot() {
        start(level(1000), r -> r.companionsRaise = false, new Progress(), 2);
        walk(1, 8, 6);
        rest(0.7f);
        assertEquals(0, being(1).health());
        assertEquals(0, stat(1, "hope"));
        rest(3);
        assertEquals(1, being(1).health());
    }

    /** Whatever the weight of the game, a leap goes as high and as far as its ability says, and it ends on the floor. */
    @Test
    void aLeapIsTheSameWithAnyWeight() {
        for (float weight : new float[] {0.3f, 1, 3}) {
            GameAbility hop = OwnAbilitiesTest.ability("Hop", Shape.LEAP, a -> {
                a.range = 5;
                a.height = 2.5f;
                a.radius = 2;
            });
            Scene level = Level.blank(2);
            level.create("ability").add(hop);
            level.create("hero").add(OwnAbilitiesTest.hero("Hop", ""));
            start(level, r -> r.weight = weight, new Progress(), 1);
            HeroPredictor predictor = new HeroPredictor(() -> level);
            predictor.world(game.entities());
            predictor.reset(being(1), game.stats(1));
            events.clear();
            EntityState from = being(1);
            float up = 0, lands = -1;
            for (int i = 0; i < 60 && lands < 0; i++) {
                InputCommand command = new InputCommand(++sequence, 0, 0, (float) Math.PI / 2, i == 0 ? CrystalDepthsGame.SPIN : 0);
                game.input(1, command, STEP);
                predictor.world(game.entities());
                predictor.apply(command, STEP);
                tick();
                up = Math.max(up, being(1).y() - from.y());
                assertEquals(being(1).y(), predictor.state(being(1)).y(), 0.02f, "weight " + weight + ", step " + i);
                if (events.stream().anyMatch(e -> e.name().startsWith(Look.LANDS))) lands = being(1).y() - from.y();
            }
            assertEquals(2.5f, up, 0.35f, "how high with a weight of " + weight);
            assertEquals(0, lands, 0.3f, "where it lands with a weight of " + weight);
        }
    }

    // ---- The guests ----

    @Test
    void whoComesLateMovesAsTheServerSaysFromTheFirstStep() {
        for (float[] each : new float[][] {{0.5f, 0.5f}, {1.6f, 2.5f}, {1.3f, 0.4f}}) {
            Scene level = Level.blank(1);
            rules(r -> {
                r.speed = each[0];
                r.weight = each[1];
                r.jump = 1.5f;
                r.dodge = false;
            }).play(level);
            Lagged match = new Lagged(level);
            Wander one = new Wander(match, 0), late = new Wander(match, 1);
            match.join(new Lagged.Net(50, 12, 0));
            match.run(4, one);
            match.join(new Lagged.Net(100, 25, 0));
            match.run(8, one, late);
            assertTrue(late.count > 60 && late.high > 1, "they jump: " + late.high);
            assertEquals(0, Math.max(one.off, late.off), 0.02f, "with a speed of " + each[0]);
            assertEquals(1.5f, late.high, 0.2f, "as high with any weight");
        }
    }

    /** Goes to and fro, and jumps and wants to dodge. */
    private static final class Wander implements Lagged.Guest {
        final Lagged match;
        final int who;
        final List<org.joml.Vector3f> thought = new ArrayList<>();
        float off, high;
        int count, ticks;

        Wander(Lagged match, int who) {
            this.match = match;
            this.who = who;
        }

        @Override
        public float[] input(GameClient client, EntityState me) {
            int then = thought.size() - 1 - client.pendingInputs();
            if (then > 5) {
                EntityState real = client.latest().stream().filter(e -> e.id() == client.player()).findFirst().orElseThrow();
                off = Math.max(off, thought.get(then).distance(real.x(), real.y(), real.z()));
                high = Math.max(high, real.y());
                count++;
            }
            ticks++;
            return new float[] {ticks / 40 % 2 == 0 ? 0.6f : -0.6f, 0, ticks % 50 == 20 ? CrystalDepthsGame.JUMP : ticks % 50 == 45 ? CrystalDepthsGame.DODGE : 0};
        }

        @Override
        public void frame(GameClient client) {
            if ((match.frame + who) % 2 == 0) thought.add(new org.joml.Vector3f(match.predictors.get(who).place()));
        }
    }

    private static UiDocument hud(Consumer<GameRules> change) {
        return RuleHud.fit(usualHud(), rules(change));
    }

    private static UiDocument usualHud() {
        return GameScreens.design("ui/hud.editorgui.json", DepthsAssets.text(DepthsAssets.open(), "ui/hud.editorgui.json").getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private static String all(UiDocument hud) {
        StringBuilder all = new StringBuilder();
        for (UiDocument.Element e : hud.elements) all.append(e.text).append(' ').append(e.bindValue).append(' ').append(e.bindVisible).append(' ').append(e.look).append('\n');
        return all.toString();
    }

    @Test
    void theHudHasNothingOfWhatIsGone() {
        UiDocument usual = usualHud();
        assertSame(usual, RuleHud.fit(usual, new GameRules()), "nothing is touched in the games of always");
        Map<Consumer<GameRules>, List<String>> without = Map.of(r -> r.energy = false, List.of("player.mana"), r -> r.dodge = false, List.of("key.dodge", "player.dodge"), r -> r.abilities = false, List.of("key.spin"),
                r -> r.slots = 0, List.of("key.bag", "player.armor"), r -> r.coins = false, List.of("player.coins", "gold_nugget"), r -> r.potions = false, List.of("key.potion", "player.potions", "item:potion"), r -> r.oneHit = true, List.of("player.health"));
        without.forEach((change, gone) -> {
            String left = all(hud(change));
            for (String each : gone) {
                assertTrue(all(usual).contains(each), each);
                assertFalse(left.contains(each), each);
            }
            // Nothing hangs from what is not there.
            var elements = hud(change).elements;
            for (UiDocument.Element e : elements) assertTrue(e.parent == 0 || elements.stream().anyMatch(other -> other.id == e.parent), e.text);
        });
        String other = all(hud(r -> {
            r.energyColor = "red";
            r.coinItem = "nether_star";
        }));
        assertTrue(other.contains("red") && other.contains("item:" + Goods.of("nether_star").number) && !other.contains("gold_nugget"), other);
        assertEquals(dev.deritu.blockgine.ui.GuiColors.RED, hud(r -> r.energyColor = "red").elements.stream().filter(e -> e.text.equals("{player.manaText}")).findFirst().orElseThrow().textColor);
        assertEquals(3, hud(r -> r.hearts = 3).elements.stream().filter(e -> e.bindValue.equals("player.health")).findFirst().orElseThrow().icons);
    }

    /** The author changed the rules after somebody left in the middle. What is kept of the level is what the new ones have a place for. */
    @Test
    void aSaveGoesOnWithOtherRules() {
        Scene level = level(0), later = level(0);
        CrystalDepthsGame before = new CrystalDepthsGame(level, "file", new Progress(), p -> saved = p);
        before.join(1, "Ana");
        float x = before.entities().getFirst().x();
        for (int i = 0; i < 30; i++) {
            before.input(1, new InputCommand(i + 1, 1, 0, 0, 0), STEP);
            before.tick(STEP);
        }
        before.keep();
        assertNotNull(saved.moment);
        rules(r -> {
            r.health = 3;
            r.eachWound = 1;
            r.mostEnergy = 20;
            r.slots = 1;
            r.coins = r.potions = false;
        }).play(later);
        Progress from = saved;
        from.coins = 50;
        from.potions = 3;
        game = new CrystalDepthsGame(Level.serializer().read(Level.serializer().write(later)), "file", from, p -> saved = p);
        game.join(1, "Ana");
        rest(0.2f);
        assertTrue(being(1).x() > x + 3, "where it was");
        assertEquals(3, stat(1, "maxHealth"));
        assertTrue(stat(1, "health") > 0 && stat(1, "health") <= 3, "" + stat(1, "health"));
        assertTrue(stat(1, "mana") <= 20);
        assertEquals(0, stat(1, "coins"));
        assertEquals(0, stat(1, "potions"));
        for (int slot = 1; slot < Orders.BAG; slot++) assertEquals(0, stat(1, "bag" + slot), "slot " + slot);
    }

    /** With fewer things and with other steps they fight all the same, and press nothing that is not there. */
    @Test
    void somebodyWinsAFightUnderOtherRules() {
        for (int players = 1; players <= 2; players++) {
            Scene level = Samples.LAST_STAND.make();
            rules(r -> {
                r.health = 250;
                r.healthEachSecond = 2;
                r.slots = 3;
                r.energy = r.potions = r.dodge = r.coins = false;
                r.speed = 1.2f;
                r.weight = 1.5f;
            }).play(level);
            float[] end = QuestTest.bots(level, players, 400);
            assertEquals(1, end[0], players + " after " + end[1]);
        }
    }
}
