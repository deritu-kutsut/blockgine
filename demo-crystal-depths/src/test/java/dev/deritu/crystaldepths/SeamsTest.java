package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.scene.Scene;
import org.junit.jupiter.api.Test;

/** Where two parts of the game that were made alone meet: the difficulty, the goals, jumping and the saves. */
class SeamsTest {
    private static QuestTest.Play resumed(QuestTest.Play play, Difficulty on) {
        play.saved.difficulty = on.id;
        return new QuestTest.Play(play.level, play.saved, 1);
    }

    private static Scene race(float seconds) {
        Scene level = QuestTest.hall();
        QuestTest.goal(level, "Race").seconds = seconds;
        QuestTest.put(level, 25, 15, new Checkpoint());
        return level;
    }

    /** Leaving on hard and going on with easy is a time of easy. */
    @Test
    void theTimeOfALevelThatGoesOnOnAnotherDifficultyIsOfTheEasiest() {
        Progress hard = new Progress();
        hard.difficulty = Difficulty.HARD.id;
        QuestTest.Play play = new QuestTest.Play(race(60), hard, 1);
        play.rest(1);
        play.game.keep();
        play = resumed(play, Difficulty.EASY);
        assertEquals(-1, play.stat("record"));
        play.walk(1, 25, 15);
        assertEquals(1, play.stat("won"));
        assertEquals(0, play.saved.bestHard);
        assertTrue(play.saved.bestEasy > 1);
    }

    /** A save from before there was any was played on normal. */
    @Test
    void anOldSaveThatGoesOnOnHardIsStillATimeOfNormal() {
        QuestTest.Play play = new QuestTest.Play(race(60), new Progress(), 1);
        play.rest(1);
        play.game.keep();
        play.saved.easiest = null;
        play = resumed(play, Difficulty.HARD);
        assertEquals(-1, play.stat("record"), "nothing is said of normal");
        assertEquals(1, play.stat("difficulty"));
    }

    /** What was hurt stays as hurt as it was, as when it changes in the pause. */
    @Test
    void enemiesOfASaveKeepTheirPartOfTheHealth() {
        Scene level = QuestTest.hall();
        QuestTest.goal(level, "Survive").seconds = 600;
        Foe foe = QuestTest.put(level, 25, 15, new Foe());
        foe.health = 100;
        foe.speed = 0.01f;
        for (Difficulty from : Difficulty.values()) for (Difficulty to : Difficulty.values()) {
            Progress progress = new Progress();
            progress.difficulty = from.id;
            QuestTest.Play play = new QuestTest.Play(level, progress, 1);
            play.rest(0.5f);
            play.game.keep();
            float before = play.enemies().getFirst().health();
            assertEquals(1, before, 0.001f);
            assertEquals(before, resumed(play, to).enemies().getFirst().health(), 0.001f, from + " to " + to);
        }
    }

    /** What an enemy takes from something to defend is as much more or less as what it takes from a player. */
    @Test
    void theDifficultyCountsForWhatIsDefended() {
        float[] lost = new float[3];
        for (Difficulty on : Difficulty.values()) {
            Scene level = QuestTest.hall();
            Goal goal = QuestTest.goal(level, "Defend");
            goal.seconds = 600;
            Guarded guarded = QuestTest.put(level, 5, 5, new Guarded());
            guarded.health = 1000;
            Foe foe = QuestTest.put(level, 7, 5, new Foe());
            foe.damage = 10;
            foe.windup = 0.5f;
            foe.cooldown = 1000;
            Progress progress = new Progress();
            progress.difficulty = on.id;
            QuestTest.Play play = new QuestTest.Play(level, progress, 1);
            play.rest(5);
            lost[on.ordinal()] = (1 - play.stat("guarded0")) * 1000;
        }
        assertEquals(10, lost[1], 0.1f);
        assertEquals(10 * Difficulty.EASY.damage, lost[0], 0.1f);
        assertEquals(10 * Difficulty.HARD.damage, lost[2], 0.1f);
    }

    /** Nobody climbs a wall by jumping again and again against it. */
    @Test
    void aWallIsNoFloorToJumpFrom() {
        Scene level = QuestTest.hall0(1.5f);
        QuestTest.Play play = new QuestTest.Play(level);
        for (int way = 0; way < 16; way++) {
            float x = (float) Math.sin(way * Math.PI / 8), z = (float) Math.cos(way * Math.PI / 8), top = 0;
            for (int i = 0; i < 300; i++) {
                play.press(1, x, z, 0, i % 2 == 0 ? CrystalDepthsGame.JUMP : 0);
                top = Math.max(top, play.hero(1).y());
            }
            assertTrue(top < 1.6f, way + ": " + top);
        }
    }

    /** Whoever passed the second of two places with the same number comes back there after a save too. */
    @Test
    void aSaveKeepsWhichCheckpointItWas() {
        Scene level = QuestTest.hall();
        QuestTest.goal(level, "Race").seconds = 600;
        QuestTest.put(level, 3, 3, new Checkpoint());
        QuestTest.put(level, 25, 15, new Checkpoint());
        QuestTest.put(level, 3, 27, new Checkpoint()).order = 2;
        dev.deritu.blockgine.logic.Hazard spikes = QuestTest.put(level, 15, 5, new dev.deritu.blockgine.logic.Hazard());
        spikes.width = spikes.depth = 6;
        spikes.damage = 1000;
        QuestTest.Play play = new QuestTest.Play(level);
        play.walk(1, 25, 15);
        assertEquals(1, play.stat("passed"));
        QuestTest.Play again = play.again();
        assertEquals(1, again.stat("passed"));
        for (int i = 0; i < 300 && again.stat("health") > 0; i++) again.press(1, -0.8f, -0.6f, 0, 0);
        assertEquals(0, again.stat("health"));
        again.rest(4);
        assertEquals(25, again.hero(1).x(), 1);
        assertEquals(15, again.hero(1).z(), 1);
    }

    /** A floor that goes eight metres to the east as the level begins, with something on it. */
    private static <T extends dev.deritu.blockgine.scene.Component> T carried(Scene level, float x, float z, T thing) {
        var floor = level.create("platform");
        floor.transform.position.set(x, 0, z);
        floor.add(new dev.deritu.blockgine.scene.BoxCollider(4, 0.2f, 4));
        var mover = floor.add(new dev.deritu.blockgine.logic.Mover());
        mover.on = "start";
        mover.moveX = 8;
        var on = level.create("on it");
        on.transform.position.set(0, 0.2f, 0);
        on.parent(floor);
        return on.add(thing);
    }

    @Test
    void aCheckpointGoesWithWhatCarriesIt() {
        Scene level = QuestTest.hall();
        QuestTest.goal(level, "Race").seconds = 600;
        carried(level, 10, 24, new Checkpoint());
        QuestTest.put(level, 3, 3, new Checkpoint()).order = 2;
        dev.deritu.blockgine.logic.Hazard spikes = QuestTest.put(level, 15, 5, new dev.deritu.blockgine.logic.Hazard());
        spikes.width = spikes.depth = 6;
        spikes.damage = 1000;
        QuestTest.Play play = new QuestTest.Play(level);
        play.rest(2);
        play.walk(1, 10, 24);
        assertEquals(0, play.stat("passed"), "it is not there any more");
        play.walk(1, 18, 24);
        assertEquals(1, play.stat("passed"));
        for (QuestTest.Play each : java.util.List.of(play, play.again())) {
            for (int i = 0; i < 300 && each.stat("health") > 0; i++) each.press(1, -0.15f, -1, 0, 0);
            each.rest(4);
            assertEquals(18, each.hero(1).x(), 1.5f);
            assertEquals(24, each.hero(1).z(), 1.5f);
        }
    }

    @Test
    void aWaveComesFromWhereItsPlaceIsNow() {
        Scene level = QuestTest.hall();
        QuestTest.wave(QuestTest.goal(level, "Waves"), 1, "minion", 1);
        level.all(Goal.class).getFirst().rest = 3;
        carried(level, 10, 24, new WavePlace());
        QuestTest.Play play = new QuestTest.Play(level);
        while (play.enemies().isEmpty()) play.rest(0.05f);
        assertEquals(18, play.enemies().getFirst().x(), 1);
        assertEquals(24, play.enemies().getFirst().z(), 1);
    }

    /** As an enemy or an item, it has its own place. */
    @Test
    void whatIsDefendedCannotBeCarried() {
        Scene level = QuestTest.hall();
        QuestTest.goal(level, "Defend").seconds = 60;
        carried(level, 10, 24, new Guarded());
        assertTrue(assertThrows(IllegalArgumentException.class, () -> new QuestTest.Play(level)).getMessage().contains("cannot have a mover"));
        assertTrue(LevelCheck.of(level, Level.serializer(), java.util.List.of(), m -> true, m -> java.util.List.of(), x -> true).stream().anyMatch(problem -> problem.error()));
    }

    /** What is left of a rest is of the difficulty from before, and that is one blow a little sooner or later. */
    @Test
    void theFirstBlowOfASaveComesWhenItShould() {
        for (Difficulty from : Difficulty.values()) for (Difficulty to : Difficulty.values()) {
            float[] times = new float[2];
            for (int i = 0; i < 2; i++) {
                Scene level = QuestTest.hall();
                QuestTest.goal(level, "Survive").seconds = 600;
                Foe foe = QuestTest.put(level, 16.5f, 15, new Foe());
                foe.damage = 1;
                foe.cooldown = 3;
                foe.windup = 1;
                Progress progress = new Progress();
                progress.difficulty = (i == 0 ? from : to).id;
                QuestTest.Play play = new QuestTest.Play(level, progress, 1);
                while (play.happened("hurt") == 0) play.rest(0.05f);
                play.game.keep();
                play = resumed(play, to);
                while (play.happened("hurt") == 0) {
                    play.rest(0.05f);
                    times[i] += 0.05f;
                }
            }
            assertEquals(times[1], times[0], 0.6f, from + " to " + to);
        }
    }

    /** Along a ladder, and over what leans, with and without the key to jump. */
    @Test
    void laddersAndRampsWithAJump() {
        for (float degrees : new float[] {20, 40, 60, 80}) {
            Scene level = QuestTest.hall0(1.5f);
            var ramp = level.create("ramp");
            ramp.transform.position.set(22, 0, 15);
            ramp.transform.rotation.rotationZ((float) Math.toRadians(degrees));
            ramp.add(new dev.deritu.blockgine.scene.BoxCollider(6, 0.4f, 6)).lean = true;
            Lagged match = new Lagged(level);
            match.join(new Lagged.Net(100, 20, 0));
            float[] most = new float[2];
            match.run(12, new Lagged.Guest() {
                EntityState before;
                int ticks;

                @Override
                public void before(dev.deritu.blockgine.net.GameClient client) {
                    before = client.entities().get(client.player());
                }

                @Override
                public float[] input(dev.deritu.blockgine.net.GameClient client, EntityState me) {
                    if (++ticks > 60 && before != null) most[0] = Math.max(most[0], Lagged.apart(before, me));
                    most[1] = Math.max(most[1], me.y());
                    return new float[] {ticks % 120 < 90 ? 1 : -1, 0, ticks % 2 == 0 ? CrystalDepthsGame.JUMP : 0};
                }
            });
            assertTrue(most[0] < 0.1f, degrees + ": corrected " + most[0]);
            // Its highest edge, and one jump from there.
            float edge = 3 * (float) Math.sin(Math.toRadians(degrees)) + 0.5f;
            assertTrue(most[1] < edge + 1.6f, degrees + ": " + most[1]);
        }
        Scene level = PlayedLevelsTest.ladder();
        QuestTest.goal(level, "").jump = 1.5f;
        QuestTest.Play play = new QuestTest.Play(level, Goal.start(level), 1);
        float top = 0;
        for (int i = 0; i < 300; i++) {
            EntityState me = play.hero(1);
            play.press(1, 1, Math.clamp(6 - me.z(), -1, 1), 0, i % 9 == 0 ? CrystalDepthsGame.JUMP : 0);
            // Farther on there are things to jump on.
            if (me.x() < 18) top = Math.max(top, me.y());
        }
        assertEquals(5, play.hero(1).y(), 1.6f, "he got up");
        assertTrue(top < 6.7f, "" + top);
    }

    /** A generated dungeon is a level like any other, so its author may put a sky in it. */
    @Test
    void weatherInAGeneratedDungeon() {
        for (Theme theme : Theme.values()) {
            Scene level = Dungeons.make(77, 3, theme);
            dev.deritu.blockgine.logic.Sky sky = level.create("sky").add(new dev.deritu.blockgine.logic.Sky());
            sky.weather = "storm";
            sky.hour = 17;
            sky.dayMinutes = 1;
            QuestTest.Play play = new QuestTest.Play(level, new Progress(), 1);
            DepthsView view = new DepthsView(DepthsAssets.open(), level, dev.deritu.blockgine.audio.AudioOutput.SILENT);
            for (int i = 0; i < 60; i++) {
                play.rest(0.1f);
                java.util.Map<Integer, EntityState> all = new java.util.HashMap<>();
                for (EntityState state : play.game.entities()) all.put(state.id(), state);
                view.update(all, 1, 0.1f);
            }
            assertTrue(play.again().game.entities().stream().anyMatch(state -> state.type().equals(dev.deritu.blockgine.logic.SkyClock.TYPE)), theme.id);
        }
    }

    /** What comes down, or up, to the players is within their reach, though it is not where it begins. */
    @Test
    void theCheckFollowsWhatIsCarried() {
        for (boolean comes : new boolean[] {true, false}) {
            Scene level = QuestTest.hall();
            Goal goal = QuestTest.goal(level, "Race");
            goal.seconds = 600;
            QuestTest.wave(goal, 1, "minion", 1);
            Checkpoint point = carried(level, 10, 24, new Checkpoint());
            var platform = point.entity().parent();
            platform.transform.position.y = 20;
            platform.get(dev.deritu.blockgine.logic.Mover.class).moveY = comes ? -20 : -1;
            long wrong = WayCheck.of(level, Rooms.of(level), java.util.List.of()).size();
            assertEquals(comes ? 0 : 1, wrong);
        }
    }

    /** The arrow and the map, where the players see it. */
    @Test
    void theMapShowsACheckpointWhereItIsNow() {
        Scene level = QuestTest.hall();
        QuestTest.goal(level, "Race").seconds = 600;
        carried(level, 10, 24, new Checkpoint());
        QuestTest.Play play = new QuestTest.Play(level);
        play.rest(2);
        DepthsView view = new DepthsView(DepthsAssets.open(), level, dev.deritu.blockgine.audio.AudioOutput.SILENT);
        java.util.Map<Integer, EntityState> all = new java.util.HashMap<>();
        for (EntityState state : play.game.entities()) all.put(state.id(), state);
        view.update(all, 1, 0.05f);
        float[] x = new float[1];
        new QuestPanel(level, level.all(Goal.class).getFirst(), null).marks(play.game.stats(1), view::moved, (px, pz, color) -> x[0] = px, new Sight());
        assertEquals(18, x[0], 0.01f);
    }
}
