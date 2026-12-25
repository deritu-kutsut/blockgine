package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.scene.Scene;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The rules that the goal of a level changes: whether the players hurt each other, whether anybody fights, and what they begin with. */
class LevelRulesTest {
    private static Goal timed(Scene level) {
        Goal goal = QuestTest.goal(level, "Survive");
        goal.seconds = 300;
        return goal;
    }

    private static void thing(Goal goal, String item, int howMany) {
        Goal.Thing thing = new Goal.Thing();
        thing.item = item;
        thing.howMany = howMany;
        goal.carries.add(thing);
    }

    private static float health(QuestTest.Play play, int id) {
        return play.game.stats(id).get("health");
    }

    /** The first one hits, spins and shoots at the second, who stands two metres to the east. Returns the health that each of them took, or 0. */
    private static float[] attack(boolean friendlyFire, Difficulty difficulty) {
        Scene level = QuestTest.hall();
        Goal goal = timed(level);
        goal.friendlyFire = friendlyFire;
        thing(goal, "bow", 1);
        thing(goal, "arrow", 20);
        Progress start = Goal.start(level);
        start.difficulty = difficulty.id;
        QuestTest.Play play = new QuestTest.Play(level, start, 2);
        play.rest(5);
        EntityState other = play.hero(2);
        play.walk(1, other.x() - 1.6f, other.z());
        float quarter = (float) Math.PI / 2;
        float[] taken = new float[3];
        float before = health(play, 2);
        for (int i = 0; i < 30; i++) play.press(1, 0, 0, quarter, CrystalDepthsGame.ATTACK);
        taken[0] = before - health(play, 2);
        play.rest(1);
        before = health(play, 2);
        play.press(1, 0, 0, quarter, CrystalDepthsGame.SPIN);
        for (int i = 0; i < 25; i++) play.press(1, 0, 0, quarter, 0);
        taken[1] = before - health(play, 2);
        play.walk(1, other.x() - 5, other.z());
        int bow = 0;
        while (DepthsBot.at(play.game.stats(1), bow, Items.USUAL) != Goods.of("bow")) bow++;
        play.press(1, 0, 0, quarter, Orders.hold(bow));
        before = health(play, 2);
        for (int i = 0; i < 60; i++) play.press(1, 0, 0, quarter, CrystalDepthsGame.ATTACK);
        taken[2] = before - health(play, 2);
        assertEquals(100, health(play, 1), 0.01f, "never their own");
        return taken;
    }

    @Test
    void thePlayersHurtEachOtherOnlyWhereTheGoalSaysIt() {
        for (float taken : attack(false, Difficulty.NORMAL)) assertEquals(0, taken);
        float[] all = attack(true, Difficulty.NORMAL);
        for (float taken : all) assertTrue(taken > 5, java.util.Arrays.toString(all));
        // The difficulty says how much the enemies hurt, and a friend is none.
        for (Difficulty other : Difficulty.values()) assertArrayEquals(all, attack(true, other), 0.01f, other.id);
    }

    @Test
    void whereNobodyFightsTheRoomsOpen() {
        Scene level = Level.blank(3);
        FreeLevels.put(level, "minion", 6, 0, 11, 0);
        Goal goal = level.create("goal").add(new Goal());
        goal.noFighting = true;
        QuestTest.Play play = new QuestTest.Play(level);
        play.rest(1);
        assertEquals(1, play.happened("door"), "nobody waits for the enemy");
        for (int i = 0; i < 40; i++) play.press(1, 0, 0, 0, i % 2 * (CrystalDepthsGame.ATTACK | CrystalDepthsGame.SPIN));
        assertEquals(0, play.happened("swing") + play.happened("spin"));
        assertEquals(1, play.enemies().size());
        // The things that do no harm still work.
        for (int players = 1; players <= 2; players++) assertEquals(1, QuestTest.bots(level, players, 60)[0]);
        goal.noFighting = false;
        play = new QuestTest.Play(level);
        play.rest(1);
        assertEquals(0, play.happened("door"));
    }

    @Test
    void everybodyBeginsWithWhatTheGoalSaysOnce() {
        Scene level = QuestTest.hall();
        Goal goal = timed(level);
        thing(goal, "minecraft:apple", 7);
        thing(goal, "nothing of the sort", 1);
        thing(goal, "iron_helmet", 1);
        QuestTest.Play play = new QuestTest.Play(level, Goal.start(level), 2);
        for (int id = 1; id <= 2; id++) assertEquals(7, apples(play, id));
        // Whoever goes on where they were has no more of them.
        assertEquals(7, apples(play.again(), 1));
        // Neither has who tries again.
        Progress retry = play.saved.fromTheStart();
        assertTrue(apples(new QuestTest.Play(level, retry, 1), 1) <= 7);
        assertTrue(texts(level).contains("There is no item called {0}"));
        // What comes from the level before is enough.
        Progress before = Goal.start(level);
        before.bag = Bag.read(before.checked().bag).text();
        Bag full = Bag.start(true);
        full.add(Goods.of("emerald"), 1);
        before.bag = full.text();
        assertEquals(0, apples(new QuestTest.Play(level, before, 1), 1));
    }

    private static int apples(QuestTest.Play play, int id) {
        int many = 0;
        for (int slot = 0; slot < Orders.BAG; slot++) if (DepthsBot.at(play.game.stats(id), slot, Items.USUAL) == Goods.of("apple")) many += DepthsBot.slot(play.game.stats(id), "many" + slot);
        return many;
    }

    private static List<String> texts(Scene level) {
        return LevelCheck.of(level, Level.serializer(), List.of(), model -> true, model -> List.of(), sound -> true).stream().map(problem -> problem.text()).toList();
    }

    @Test
    void theCheckSaysThatNobodyMayFightTheWaves() {
        Scene level = QuestTest.hall();
        Goal goal = QuestTest.goal(level, "Waves");
        QuestTest.wave(goal, 1, "minion", 2);
        goal.noFighting = true;
        QuestTest.put(level, 3, 3, new WavePlace());
        assertTrue(texts(level).contains("The waves have to fall, and nobody may fight in this level"));
        goal.noFighting = false;
        assertFalse(texts(level).contains("The waves have to fall, and nobody may fight in this level"));
    }

    @Test
    void theFileKeepsTheRulesAndOldOnesHaveNone(@org.junit.jupiter.api.io.TempDir java.nio.file.Path folder) throws Exception {
        Scene level = QuestTest.hall();
        Goal goal = timed(level);
        goal.jump = 2;
        goal.view = "Side";
        goal.noFighting = goal.friendlyFire = true;
        thing(goal, "bread", 2);
        Goal read = Goal.of(Level.serializer().read(Level.serializer().write(level)));
        assertEquals(2, read.jump());
        assertEquals("Side", read.view);
        assertTrue(read.noFighting && read.friendlyFire);
        assertEquals(2, read.carries.getFirst().howMany);
        read = Goal.of(Level.serializer().read(Level.serializer().write(level).replaceAll("\"(jump|view|noFighting|friendlyFire)\": [^\\n]*\\n", "")));
        assertFalse(read.noFighting || read.friendlyFire || read.jump() > 0 || !read.view.isEmpty());
        // An older engine would play each of these with other rules.
        for (int rule = 0; rule < 5; rule++) {
            Scene one = QuestTest.hall();
            Goal with = one.create("goal").add(new Goal());
            with.win = "x";
            if (rule == 0) with.jump = 1;
            if (rule == 1) with.noFighting = true;
            if (rule == 2) with.friendlyFire = true;
            if (rule == 3) thing(with, "bread", 1);
            var projects = new dev.deritu.blockgine.project.Projects(folder.resolve("" + rule), "test", () -> "My game");
            var game = projects.create("Game", "one", Level.serializer().write(one));
            try (var zip = new java.util.zip.ZipFile(projects.share(game, List.of(), (path, bytes) -> {}).toFile())) {
                String manifest = new String(zip.getInputStream(zip.getEntry("game.json")).readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                assertTrue(manifest.contains("\"format\": " + (rule == 4 ? 1 : 6)), rule + manifest);
            }
        }
        goal.jump = Float.NaN;
        assertEquals(0, goal.jump());
        goal.jump = 1000;
        assertEquals(Goal.HIGHEST, goal.jump());
    }
}
