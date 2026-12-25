package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import dev.deritu.blockgine.logic.Cutscene;
import dev.deritu.blockgine.logic.Timer;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.net.InputCommand;
import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Scene;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** The kinds of hero, what they can do and what they get better at, with the server alone. */
class HeroesTest {
    private static final float STEP = 1 / 30f, EAST = (float) Math.PI / 2;
    private static final Gson GSON = new GsonBuilder().serializeSpecialFloatingPointValues().create();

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
        }

        Play again(String... names) {
            game.keep();
            return new Play(level, saved, names);
        }

        InputCommand press(int id, float x, float z, float aim, int buttons) {
            InputCommand command = new InputCommand(sent.merge(id, 1, Integer::sum), x, z, aim, buttons);
            game.input(id, command, STEP);
            return command;
        }

        void tick() {
            game.tick(STEP);
            events.addAll(game.drainEvents());
        }

        /** With the button up before, or it would not be another press. */
        void order(int id, int buttons) {
            press(id, 0, 0, EAST, 0);
            press(id, 0, 0, EAST, buttons);
            tick();
        }

        void rest(float seconds) {
            for (int i = 0; i < Math.round(seconds / STEP); i++) {
                press(1, 0, 0, EAST, 0);
                tick();
            }
        }

        EntityState of(int id) {
            return game.entities().stream().filter(e -> e.id() == id).findFirst().orElseThrow();
        }

        /** The first enemy that lives, or null. */
        EntityState enemy() {
            return game.entities().stream().filter(e -> e.type().startsWith(Foe.TYPE) && e.health() > 0).findFirst().orElse(null);
        }

        int kind(int id) {
            return Look.of(of(id).type()).kind();
        }

        float stat(int id, String name) {
            return game.stats(id).getOrDefault(name, 0f);
        }

        boolean says(int id, String name) {
            return game.stats(id).containsKey(name);
        }

        long happened(String name) {
            return events.stream().filter(e -> e.name().equals(name)).count();
        }
    }

    private static <T extends Component> T add(Scene level, float x, float z, T component) {
        var entity = level.create("thing");
        entity.transform.position.set(x, 0, z);
        return entity.add(component);
    }

    /** Its mana is short, so that a client that counts it badly is found. */
    private static HeroKind kind(Ability first, Ability second) {
        return HeroKind.made("Tester", "", "stick", 100, 1.1f, 60, 4, 1, 1, first, second, "stone_sword");
    }

    private static Scene level(HeroKind... kinds) {
        Scene level = Level.blank(2);
        // A copy, because a component belongs to one level.
        for (HeroKind kind : kinds) add(level, 0, 0, Level.serializer().copy(kind));
        return level;
    }

    private static Foe foe(Scene level, float x, float z, float health, float damage) {
        Foe foe = add(level, x, z, new Foe());
        foe.health = health;
        foe.damage = damage;
        return foe;
    }

    private static Progress depths(boolean choose) {
        Progress progress = new Progress();
        progress.seed = 9L;
        progress.depth = 1;
        progress.heroes = choose;
        return progress;
    }

    private static int hero(int index) {
        return Orders.order(Orders.HERO, index, 0);
    }

    private static int boon(int offer, int taken) {
        return Orders.order(Orders.BOON, offer, taken);
    }

    /** The client is told only once where it is. From there it has to guess each step of ten seconds, with the costs and the rests, as the server does it. */
    @Test
    void eachAbilityIsPredictedAsTheServerDoesIt() {
        for (Ability ability : Ability.values()) for (int slot = 0; slot < 2; slot++) {
            Scene level = level(slot == 0 ? kind(ability, null) : kind(null, ability));
            Play play = new Play(level, new Progress(), "Ana");
            HeroPredictor predictor = new HeroPredictor(() -> level);
            play.tick();
            predictor.world(play.game.entities());
            predictor.reset(play.of(1), play.game.stats(1));
            Random random = new Random(ability.ordinal());
            int button = slot == 0 ? CrystalDepthsGame.SPIN : CrystalDepthsGame.SECOND;
            float x = 0, z = 0, aim = 0, went = 0;
            for (int i = 0; i < Math.max(300, ability.rest * 75); i++) {
                if (i % 20 == 0) {
                    x = random.nextInt(3) - 1;
                    z = random.nextInt(3) - 1;
                    aim = random.nextFloat() * 6 - 3;
                }
                EntityState before = play.of(1);
                InputCommand command = play.press(1, x, z, aim, (random.nextInt(4) == 0 ? button : 0) | (random.nextInt(40) == 0 ? CrystalDepthsGame.DODGE : 0));
                predictor.world(play.game.entities());
                predictor.apply(command, STEP);
                play.tick();
                EntityState real = play.of(1), guess = predictor.state(real);
                went = Math.max(went, (float) Math.hypot(real.x() - before.x(), real.z() - before.z()));
                String when = ability + " in slot " + slot + ", step " + i;
                assertEquals(real.x(), guess.x(), 0.02f, when);
                assertEquals(real.y(), guess.y(), 0.02f, when);
                assertEquals(real.z(), guess.z(), 0.02f, when);
                assertEquals(real.yaw(), guess.yaw(), 0.02f, when);
            }
            assertTrue(play.happened(ability.id) >= 2, ability + " happened " + play.happened(ability.id));
            if (ability.moves()) assertTrue(went > 0.3f, ability + " went " + went);
        }
    }

    /** With the button down each one goes again after its rest, on both sides. Only the spin needs a new press, as always. */
    @Test
    void aHeldButtonRepeatsWhatRests() {
        for (Ability ability : Ability.values()) {
            HeroKind kind = kind(ability, null);
            kind.mana = 1000;
            Scene level = level(kind);
            Play play = new Play(level, new Progress(), "Ana");
            HeroPredictor predictor = new HeroPredictor(() -> level);
            play.tick();
            predictor.world(play.game.entities());
            predictor.reset(play.of(1), play.game.stats(1));
            for (int i = 0; i < ability.rest * 1.5f / STEP; i++) {
                predictor.apply(play.press(1, 0, 0, EAST, CrystalDepthsGame.SPIN), STEP);
                play.tick();
                assertEquals(play.of(1).x(), predictor.state(play.of(1)).x(), 0.02f, ability + ", step " + i);
            }
            assertEquals(ability == Ability.SPIN ? 1 : 2, play.happened(ability.id), ability.id);
        }
    }

    @Test
    void eachAbilityDoesWhatItSays() {
        for (Ability ability : Ability.values()) {
            Scene level = level(kind(ability, null));
            Foe foe = foe(level, 0, 0, 1000, 0);
            foe.speed = 0;
            Play play = new Play(level, new Progress(), "Ana", "Leo");
            // In front of the first one, where a leap lands or near.
            float near = ability == Ability.LEAP ? 5 : 2;
            foe.entity().transform.position.set(play.of(1).x() + near, 0, play.of(1).z());
            play = new Play(level, new Progress(), "Ana", "Leo");
            play.rest(0.2f);
            float mana = play.stat(1, "mana");
            EntityState before = play.of(1);
            play.press(1, 0, 0, EAST, CrystalDepthsGame.SPIN);
            play.tick();
            assertEquals(mana - ability.cost, play.stat(1, "mana"), 2, ability + " costs its mana");
            // The spin of always has no number of its own.
            if (ability != Ability.SPIN) assertTrue(play.stat(1, "rest1") > 0, ability + " rests");
            for (int i = 0; i < 40; i++) {
                play.press(1, 0, 0, EAST, 0);
                play.tick();
            }
            float health = play.enemy().health(), moved = play.of(1).x() - before.x();
            switch (ability) {
                case SPIN, LEAP, BASH, FIREBALL, VOLLEY -> assertTrue(health < 1, ability + " hurts, and it went " + moved);
                case RETREAT -> assertTrue(moved < -0.5f, "away from the pointer: " + moved);
                case BLINK -> assertTrue(Math.abs(moved) > 0.5f, "ahead: " + moved);
                case CRY -> assertTrue(play.stat(1, Status.STRENGTH.stat) > 0 && play.stat(2, Status.STRENGTH.stat) > 0, "both are stronger");
                case STAND -> assertTrue(play.stat(1, Status.RESISTANCE.stat) > 0 && play.stat(2, Status.RESISTANCE.stat) > 0, "both are safer");
            }
        }
    }

    @Test
    void theHeroOfAlwaysIsTheSame() {
        HeroKind usual = HeroKind.usual();
        assertEquals(List.of(100f, 100f, 6f, 1f, 1f, 1f), List.of(usual.health, usual.mana, usual.recovery, usual.speed, usual.blows, usual.shots));
        assertEquals(List.of("spin", "", Bag.start(false).text(), Bag.start(true).text()), List.of(usual.first, usual.second, usual.bag(false, Items.USUAL).text(), usual.bag(true, Items.USUAL).text()));
        Play play = new Play(Level.blank(1), new Progress(), "Ana");
        play.rest(0.1f);
        for (String name : List.of("choose", "ability1", "maxMana", "recovery", "level", "boons")) assertFalse(play.says(1, name), name + " is not even sent");
        assertEquals("hero:" + Goods.of("stone_sword").number + ".0.0.0.0.0", play.of(1).type());
    }

    /** Everybody says what they are. Whoever still thinks stops nobody else. */
    @Test
    void eachPlayerChoosesAndNobodyWaitsForTheOther() {
        Play play = new Play(Dungeons.make(9, 1), depths(true), "Ana", "Leo");
        float time = play.stat(1, "time");
        play.rest(1);
        assertEquals(HeroKind.ALL.size(), play.stat(1, "choose"));
        assertEquals(time, play.stat(1, "time"), "with nobody ready, nothing begins");
        assertTrue(play.says(1, "choosing2"));
        // What is not on the list, something else instead, and walking meanwhile.
        float x = play.of(1).x();
        for (int wrong : new int[] {hero(5), hero(63), boon(0, 0), Orders.order(Orders.SELL, 0, 0), CrystalDepthsGame.SPIN | CrystalDepthsGame.SECOND}) play.order(1, wrong);
        for (int i = 0; i < 30; i++) {
            play.press(1, 1, 0, EAST, 0);
            play.tick();
        }
        assertTrue(play.says(1, "choose"));
        assertEquals(x, play.of(1).x(), 0.05f);
        play.order(1, hero(2));
        assertFalse(play.says(1, "choose"));
        assertEquals(2, play.kind(1), "the others see it");
        assertEquals(85, play.stat(1, "maxHealth"));
        assertEquals(Goods.of("bow").number, (int) play.stat(1, "bag0"));
        play.rest(1);
        assertTrue(play.stat(1, "time") > time + 0.5f, "one of them plays already");
        assertTrue(play.says(2, "choose") && play.says(1, "choosing2"));
        // Only once.
        play.order(1, hero(3));
        assertEquals(2, play.kind(1));
        play.order(2, hero(4));
        assertEquals(130, play.stat(2, "maxHealth"));
        assertFalse(play.says(1, "choosing2"));
        // Both are what they were in the next match, by their names, and nobody chooses again.
        Play next = play.again("Ana", "Leo");
        next.tick();
        assertEquals(List.of(2, 4), List.of(next.kind(1), next.kind(2)));
        assertFalse(next.says(1, "choose") || next.says(2, "choose"));
    }

    /** A level between two others may have only one kind, or none. */
    @Test
    void aLevelWithoutKindsDoesNotForgetTheHero() {
        Progress progress = new Progress();
        progress.owner = "Ana";
        progress.hero = "Guardian";
        progress.heroes = true;
        Play between = new Play(level(), progress, "Ana");
        between.tick();
        assertEquals(100, between.stat(1, "maxHealth"));
        between.game.keep();
        Play next = new Play(level(HeroKind.ALL.get(1), HeroKind.ALL.get(4)), between.saved.fromTheStart(), "Ana");
        assertEquals(1, next.kind(1));
        assertFalse(next.says(1, "choose"));
    }

    @Test
    void whoLeftWithoutChoosingIsAskedAgain() {
        Play play = new Play(Dungeons.make(9, 1), depths(true), "Ana", "Leo");
        play.order(1, hero(1));
        play.rest(0.5f);
        Play next = play.again("Ana", "Leo");
        assertFalse(next.says(1, "choose"));
        assertEquals(HeroKind.ALL.size(), next.stat(2, "choose"));
        // The connection of one breaks and comes back in the same match.
        next.order(2, hero(3));
        next.game.leave(2);
        next.rest(0.5f);
        next.game.join(7, "Leo");
        assertEquals(3, next.kind(7));
        assertFalse(next.says(7, "choose"));
    }

    @Test
    void theImprovementsFollowFromTheSeed() {
        List<String> one = improved(9);
        assertEquals(one, improved(9));
        assertNotEquals(one, improved(10));
    }

    /** Takes six, with wrong orders between them, and gives all that was offered. */
    private static List<String> improved(long seed) {
        Progress progress = depths(false);
        progress.seed = seed;
        progress.growth = "" + Growth.needs(6);
        Play play = new Play(Dungeons.make(9, 1), progress, "Ana");
        play.tick();
        List<String> all = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            List<Boon> offer = Growth.offered(play.game.stats(1));
            assertEquals(3, Set.copyOf(offer).size(), "three different ones");
            all.add(offer.toString());
            // Out of the list, one that was already answered, and one that is still to come.
            for (int wrong : new int[] {boon(3, i), boon(63, i), boon(0, i + 1), boon(0, i == 0 ? 63 : i - 1)}) play.order(1, wrong);
            assertEquals(6 - i, play.stat(1, "boons"));
            assertEquals(offer, Growth.offered(play.game.stats(1)), "the same ones until one is taken");
            int before = Growth.times(play.game.stats(1), offer.get(i % 3));
            play.order(1, boon(i % 3, i));
            assertEquals(before + 1, Growth.times(play.game.stats(1), offer.get(i % 3)));
        }
        assertFalse(play.says(1, "boons"));
        play.order(1, boon(0, 6));
        assertEquals(6, Growth.chosen(play.game.stats(1)));
        assertEquals(6, play.happened("improved"));
        // They stay after leaving and in the next depth of the run.
        Play next = play.again("Ana");
        assertEquals(6, Growth.chosen(next.game.stats(1)));
        assertEquals(play.stat(1, "maxHealth"), next.stat(1, "maxHealth"));
        assertEquals(play.saved.growth, play.saved.fromTheStart().growth);
        return all;
    }

    @Test
    void enemiesGiveExperienceToEverybody() {
        Scene level = level();
        Goal goal = add(level, 0, 0, new Goal());
        goal.experience = true;
        foe(level, 6, 6, 500, 0).speed = 0;
        Progress strong = new Progress();
        strong.might = 5;
        strong.sword = true;
        Play play = new Play(level, strong, "Ana", "Leo");
        play.tick();
        for (int i = 0; i < 900 && play.enemy() != null; i++) {
            EntityState me = play.of(1), enemy = play.enemy();
            float dx = enemy.x() - me.x(), dz = enemy.z() - me.z(), far = (float) Math.hypot(dx, dz);
            boolean go = far > 1.4f;
            play.press(1, go ? dx / far : 0, go ? dz / far : 0, (float) Math.atan2(dx, dz), CrystalDepthsGame.ATTACK);
            play.tick();
        }
        assertEquals(1, play.stat(1, "level"), "50 points, and the first one takes " + Growth.needs(1));
        assertEquals(play.stat(1, "experience"), play.stat(2, "experience"));
        assertEquals(1, play.events.stream().filter(e -> e.name().equals("level up") && e.entity() == 2).count());
        play.order(2, boon(0, 0));
        assertEquals(List.of(1, 0), List.of(Growth.chosen(play.game.stats(2)), Growth.chosen(play.game.stats(1))), "each one their own");
        goal.experience = false;
        Play without = new Play(level, new Progress(), "Ana");
        assertFalse(without.says(1, "level"));
    }

    @Test
    void anEditedSaveGivesNothing() {
        for (String text : List.of("", ";;;", "NaN", "-5;vitality 3", "40;vitality 9", "99999999999;vitality 9;vitality 3;drain -2;no 3", "x".repeat(5000), "600;" + "haste 1;".repeat(400))) {
            Growth growth = Growth.read(text);
            assertTrue(growth.chosen() <= growth.level() && growth.level() <= Growth.MOST_LEVEL, text);
            for (Boon boon : Boon.values()) assertTrue(growth.times(boon) >= 0 && growth.times(boon) <= Boon.MOST);
            assertEquals(growth.text(), Growth.read(growth.text()).text());
        }
        Progress progress = depths(false);
        progress.hero = "Nobody " + "x".repeat(9000);
        progress.growth = "1e9;all 99";
        Play play = new Play(Dungeons.make(9, 1), progress, "Ana");
        play.rest(0.2f);
        assertEquals(100, play.stat(1, "maxHealth"));
        assertEquals(0, play.kind(1));
    }

    /** One that 0.16 wrote, before there were kinds: half way of a level, with a friend. */
    @Test
    void aSaveOfBeforeGoesOn() throws Exception {
        String text = new String(HeroesTest.class.getResourceAsStream("/saves/level-0.16.json").readAllBytes(), StandardCharsets.UTF_8);
        // The middle of a level only goes on in the version that wrote it.
        JsonObject json = GSON.fromJson(text, JsonObject.class);
        json.getAsJsonObject("moment").addProperty("version", CrystalDepthsGame.VERSION);
        Scene level = Level.blank(2);
        foe(level, 14, 6, 200, 3);
        Play play = new Play(level, GSON.fromJson(json, Progress.class), "Ana", "Leo");
        play.tick();
        assertEquals(19.1f, play.of(1).x(), 0.3f, "in the middle, where it was");
        assertEquals(77, play.stat(1, "coins"));
        assertEquals(200, play.stat(1, "maxHealth"), "the five upgrades of the shrine");
        for (int id = 1; id <= 2; id++) {
            assertFalse(play.says(id, "choose") || play.says(id, "ability1"));
            assertEquals(0, play.kind(id));
        }
        // In the depths a run from then keeps its hero, and gets experience from now on.
        Play deep = new Play(Dungeons.make(9, 1), depths(false), "Ana");
        deep.tick();
        assertFalse(deep.says(1, "choose"));
        assertTrue(deep.says(1, "level"));
    }

    @Test
    void theMiddleOfAMatchIsKept() {
        Progress progress = depths(false);
        progress.hero = "Mage";
        progress.growth = "300";
        Play play = new Play(Dungeons.make(9, 1), progress, "Ana");
        play.order(1, boon(1, 0));
        play.order(1, CrystalDepthsGame.SPIN);
        play.rest(0.3f);
        Play next = play.again("Ana");
        assertEquals(3, next.kind(1));
        for (String name : List.of("maxMana", "maxHealth", "boons", "level", "experience", "ability1", "ability2")) assertEquals(play.stat(1, name), next.stat(1, name), name);
        assertEquals(play.stat(1, "mana"), next.stat(1, "mana"), 0.5f);
        assertEquals(1, Growth.chosen(next.game.stats(1)));
    }

    /** A lost level begins again as what was chosen in it. */
    @Test
    void aLostLevelIsTriedAgainAsTheSame() {
        Scene level = level(HeroKind.ALL.get(1), HeroKind.ALL.get(4));
        add(level, 0, 0, new Goal()).lives = 1;
        foe(level, 8, 6, 5000, 500);
        Progress progress = Goal.start(level);
        progress.heroes = true;
        Play play = new Play(level, progress, "Ana");
        play.order(1, hero(1));
        for (int i = 0; i < 3000 && play.stat(1, "lost") == 0; i++) {
            play.press(1, play.of(1).x() < 6 ? 1 : 0, 0, EAST, 0);
            play.tick();
        }
        assertEquals(1, play.stat(1, "lost"));
        Play next = new Play(level, play.saved, "Ana");
        assertFalse(next.says(1, "choose"));
        assertEquals(1, next.kind(1));
        assertEquals(130, next.stat(1, "maxHealth"));
        assertTrue(play.saved.bag.contains("shield"), play.saved.bag);
    }

    /** The kinds of a game are in its level, so they go wherever it goes. The file may say anything. */
    @Test
    void aGameHasItsOwnKinds() {
        Scene level = Level.blank(2);
        add(level, 0, 0, HeroKind.made("  Baker ", "Bread\nand   more", "bread", 9000, 50, -3, 6, -1, 99, Ability.CRY, Ability.CRY, "bread 900, iron_helmet, no_such_thing 3, stick x, arrow 5 5"));
        add(level, 0, 0, HeroKind.made("Baker", "", "nothing", 10, 1, 0, 0, 1, 1, null, null, ""));
        add(level, 0, 0, HeroKind.made("x".repeat(90), "", "stick", 10, 1, 0, 0, 1, 1, Ability.BLINK, null, "")).second = "fly";
        List<HeroKind> kinds = HeroKind.of(Level.serializer().read(Level.serializer().write(level)), true);
        assertEquals(List.of("Baker", "x".repeat(HeroKind.MAX_NAME)), kinds.stream().map(kind -> kind.name).toList());
        HeroKind baker = kinds.getFirst();
        assertEquals(List.of(1000f, 2f, 0f, 6f, 0f, 10f, "cry", "", "minecraft:bread"), List.of(baker.health, baker.speed, baker.mana, baker.recovery, baker.blows, baker.shots, baker.first, baker.second, baker.item));
        assertFalse(baker.text.contains("\n"));
        assertEquals("", kinds.get(1).second);
        Play play = new Play(level, new Progress(), "Ana", "Leo");
        play.tick();
        // Where nobody is asked they are the first one, with its things.
        for (int id = 1; id <= 2; id++) {
            assertEquals(1000, play.stat(id, "maxHealth"));
            assertEquals(64, play.stat(id, "many0"));
            assertEquals(Goods.of("iron_helmet").number, (int) play.stat(id, "bag" + Orders.WORN));
        }
        Scene many = Level.blank(1);
        for (int i = 0; i < 20; i++) add(many, 0, 0, HeroKind.made("Hero " + i, "", "stick", 10, 1, 0, 0, 1, 1, null, null, ""));
        assertEquals(HeroKind.MOST, HeroKind.of(many, false).size());
        assertEquals(List.of(HeroKind.usual()), HeroKind.of(Level.blank(1), false));
        assertSame(HeroKind.ALL, HeroKind.of(Level.blank(1), true));
        // The editor says what does not count.
        Set<String> said = LevelCheck.of(level, Level.serializer(), List.of(), model -> true, model -> List.of(), sound -> true).stream().map(problem -> problem.text()).collect(Collectors.toSet());
        assertTrue(said.containsAll(Set.of("Another hero is called {0} too, and only the first one is offered", "There is no ability called {0}", "A hero cannot begin with {0}")), said.toString());
    }

    /** In a scene nobody does anything. */
    @Test
    void nothingBeginsInAScene() {
        Scene level = level(kind(Ability.BASH, Ability.BLINK));
        Cutscene scene = add(level, 0, 0, new Cutscene());
        scene.on = "go";
        Cutscene.Step text = new Cutscene.Step(Cutscene.Kind.TEXT, 0);
        text.text = "Listen";
        text.seconds = 5;
        scene.steps.add(text);
        Timer timer = add(level, 0, 0, new Timer());
        timer.signal = "go";
        timer.every = 1;
        timer.times = 1;
        Play play = new Play(level, new Progress(), "Ana");
        for (int i = 0; i < 90 && !play.says(1, "scene"); i++) play.rest(STEP);
        assertTrue(play.says(1, "scene"));
        play.rest(0.5f);
        float x = play.of(1).x();
        for (int i = 0; i < 20; i++) play.order(1, i % 2 == 0 ? CrystalDepthsGame.SPIN : CrystalDepthsGame.SECOND);
        assertEquals(x, play.of(1).x(), 0.01f);
        assertEquals(0, play.happened("bash") + play.happened("blink"));
    }

    /** A level that sends a signal after a while, and what it does there. */
    private static void after(Scene level, float seconds, String signal) {
        Timer timer = add(level, 0, 0, new Timer());
        timer.signal = signal;
        timer.every = seconds;
        timer.times = 1;
    }

    private static Goal lives(Scene level, int lives) {
        Goal goal = add(level, 0, 0, new Goal());
        goal.lives = lives;
        return goal;
    }

    private static void lose(Play play, int id) {
        for (int i = 0; i < 3000 && play.stat(id, "lost") == 0; i++) {
            play.press(id, play.of(id).x() < 6 ? 1 : 0, 0, EAST, 0);
            play.tick();
        }
        assertEquals(1, play.stat(id, "lost"));
    }

    /** The only one who had chosen leaves in the middle of a scene. */
    @Test
    void whoIsLeftUndecidedInASceneCanStillChoose() {
        Scene level = level(HeroKind.ALL.get(1), HeroKind.ALL.get(4));
        Cutscene scene = add(level, 0, 0, new Cutscene());
        scene.on = "go";
        Cutscene.Step text = new Cutscene.Step(Cutscene.Kind.TEXT, 0);
        text.text = "Listen";
        text.seconds = 3;
        scene.steps.add(text);
        after(level, 1, "go");
        Progress progress = new Progress();
        progress.heroes = true;
        Play play = new Play(level, progress, "Ana", "Leo");
        play.order(2, hero(1));
        for (int i = 0; i < 90 && !play.says(1, "scene"); i++) play.rest(STEP);
        assertTrue(play.says(1, "scene"));
        play.game.leave(2);
        play.rest(6);
        assertFalse(play.says(1, "scene"), "it ends");
        play.order(1, hero(1));
        assertFalse(play.says(1, "choose"));
        assertEquals(1, play.kind(1));
    }

    @Test
    void theOnlyKindKeepsItsThingsAfterLosing() {
        Scene level = level(HeroKind.ALL.get(4));
        lives(level, 1);
        foe(level, 8, 6, 5000, 500);
        Play play = new Play(level, Goal.start(level), "Ana");
        play.tick();
        String bag = HeroKind.ALL.get(4).bag(false, Items.USUAL).text();
        assertEquals(Goods.of("shield").number, (int) play.stat(1, "bag" + (Orders.SLOTS - 1)));
        lose(play, 1);
        assertEquals(bag, play.saved.bag);
    }

    /** The sword of the {@link Goal} is for whoever begins the level, also when they choose what to be. */
    @Test
    void aKindGetsTheSwordThatTheLevelGives() {
        for (int kinds = 1; kinds <= 2; kinds++) {
            Scene level = kinds == 1 ? level(HeroKind.ALL.get(4)) : level(HeroKind.ALL.get(1), HeroKind.ALL.get(4));
            Goal goal = lives(level, 1);
            goal.sword = true;
            foe(level, 8, 6, 5000, 500);
            Progress progress = Goal.start(level);
            progress.heroes = kinds > 1;
            Play play = new Play(level, progress, "Ana");
            play.tick();
            if (kinds > 1) play.order(1, hero(1));
            assertEquals(Goods.of("diamond_sword").number, (int) play.stat(1, "bag0"), kinds + " kinds");
            assertEquals(Goods.of("shield").number, (int) play.stat(1, "bag" + (Orders.SLOTS - 1)), kinds + " kinds");
            lose(play, 1);
            assertEquals(HeroKind.ALL.get(4).bag(true, Items.USUAL).text(), play.saved.bag);
        }
    }

    /** Leo has not chosen when the level is lost for the first time, and then he does. */
    @Test
    void whoChoosesInTheSecondTryKeepsTheirThingsInTheThird() {
        Scene level = level(HeroKind.ALL.get(1), HeroKind.ALL.get(4));
        lives(level, 1);
        foe(level, 8, 6, 5000, 500);
        Progress progress = Goal.start(level);
        progress.heroes = true;
        Play play = new Play(level, progress, "Ana", "Leo");
        play.order(1, hero(0));
        lose(play, 1);
        Play second = new Play(level, play.saved, "Ana", "Leo");
        assertTrue(second.says(2, "choose"));
        second.order(2, hero(1));
        lose(second, 1);
        Play third = new Play(level, second.saved, "Ana", "Leo");
        assertEquals(1, third.kind(2));
        assertEquals(Goods.of("shield").number, (int) third.stat(2, "bag" + (Orders.SLOTS - 1)));
    }
}
