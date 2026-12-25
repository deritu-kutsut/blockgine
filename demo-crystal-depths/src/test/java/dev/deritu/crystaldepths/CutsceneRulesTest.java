package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.deritu.blockgine.logic.Cutscene;
import dev.deritu.blockgine.logic.Cutscene.Kind;
import dev.deritu.blockgine.logic.Cutscene.Step;
import dev.deritu.blockgine.logic.Hazard;
import dev.deritu.blockgine.logic.Script;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.net.InputCommand;
import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Scenes with the real rules of the game. */
class CutsceneRulesTest {
    private static final float STEP = 1 / 30f;
    private static final Gson GSON = new GsonBuilder().serializeSpecialFloatingPointValues().create();

    private static final class Play {
        final Scene level;
        final CrystalDepthsGame game;
        final List<GameEvent> events = new ArrayList<>();
        Progress saved;
        int sequence;

        Play(Scene level, Progress from, String... names) {
            this.level = level;
            game = new CrystalDepthsGame(Level.serializer().read(Level.serializer().write(level)), "file", from, p -> saved = GSON.fromJson(GSON.toJson(p), Progress.class));
            for (int i = 0; i < names.length; i++) game.join(i + 1, names[i]);
        }

        EntityState hero(int id) {
            return game.entities().stream().filter(e -> e.id() == id).findFirst().orElseThrow();
        }

        void press(int id, float x, int buttons) {
            game.input(id, new InputCommand(++sequence, x, 0, 0, buttons), STEP);
        }

        void tick() {
            game.tick(STEP);
            events.addAll(game.drainEvents());
        }

        /** Those players walk to the east meanwhile. The others send nothing. */
        void run(float seconds, float x, int... ids) {
            for (int i = 0; i < Math.round(seconds / STEP); i++) {
                for (int id : ids) press(id, x, 0);
                tick();
            }
        }

        void skip(int id) {
            press(id, 0, CrystalDepthsGame.INTERACT);
            tick();
            press(id, 0, 0);
            tick();
        }

        float stat(int id, String name) {
            return game.stats(id).getOrDefault(name, -1f);
        }

        boolean watching() {
            return stat(1, "scene") > 0;
        }

        /** Texts that the scripts showed. */
        List<String> said() {
            return events.stream().map(e -> ScriptNews.of(ScriptNews.SHOW, e)).filter(java.util.Objects::nonNull).toList();
        }
    }

    private static Entity put(Scene level, String name, float x, float z, Component... components) {
        Entity entity = level.create(name);
        entity.transform.position.set(x, 0, z);
        for (Component component : components) entity.add(component);
        return entity;
    }

    /** The first room of a row, with a scene of four seconds that says "end", and a script that shows each signal that it hears. */
    private static Cutscene scene(Scene level, String on) {
        Cutscene shown = put(level, "hello", 5, 5, new Cutscene()).get(Cutscene.class);
        shown.on = on;
        shown.atEnd = "end";
        Step camera = new Step(Kind.CAMERA, 0), signal = new Step(Kind.SIGNAL, 3), text = new Step(Kind.TEXT, 0);
        camera.y = 4;
        camera.z = 6;
        signal.text = "middle";
        text.text = "Hello";
        shown.steps.addAll(List.of(camera, text, signal));
        Script script = put(level, "script", 0, 0, new Script()).get(Script.class);
        script.text = "on signal \"middle\"\n  show(\"middle\")\nend\non signal \"end\"\n  show(\"end\")\nend\n";
        return shown;
    }

    @Test
    void everybodyIsSafeAndStillAndEnemiesWait() {
        Scene level = Level.blank(1);
        scene(level, "start");
        Hazard fire = put(level, "fire", 3, 8, new Hazard()).get(Hazard.class);
        fire.width = fire.depth = 30;
        fire.damage = 5;
        put(level, "minion", 12, 8, new Spawner("minion"));
        Play play = new Play(level, new Progress(), "Ana");
        play.run(0.1f, 0, 1);
        assertTrue(play.watching());
        EntityState hero = play.hero(1), enemy = play.game.entities().stream().filter(e -> e.type().equals("minion")).findFirst().orElseThrow();
        float health = hero.health(), time = play.stat(1, "time");
        play.press(1, 1, CrystalDepthsGame.ATTACK | CrystalDepthsGame.DODGE);
        play.run(3.5f, 1, 1);
        assertTrue(play.watching());
        assertEquals(hero.x(), play.hero(1).x());
        assertEquals(health, play.hero(1).health());
        assertEquals(time, play.stat(1, "time"), "the clock of the run stands too");
        EntityState now = play.game.entities().stream().filter(e -> e.type().equals("minion")).findFirst().orElseThrow();
        assertEquals(enemy.x(), now.x(), 1e-4);
        assertEquals(List.of(), play.said(), "scripts wait");
        play.run(2, 0, 1);
        assertFalse(play.watching());
        assertEquals(List.of("middle", "end"), play.said());
        assertTrue(play.hero(1).health() < health, "and the fire burns again");
        assertNotEquals(enemy.x(), play.game.entities().stream().filter(e -> e.type().equals("minion")).findFirst().orElseThrow().x());
    }

    @Test
    void aloneOneKeyIsEnoughButNotTheOneThatWasDown() {
        Scene level = Level.blank(1);
        scene(level, "start");
        Play play = new Play(level, new Progress(), "Ana");
        for (int i = 0; i < 30; i++) {
            play.press(1, 0, CrystalDepthsGame.INTERACT);
            play.tick();
        }
        assertTrue(play.watching(), "it was down since before");
        play.press(1, 0, 0);
        play.skip(1);
        play.run(0.2f, 0, 1);
        assertFalse(play.watching());
        assertEquals(List.of("middle", "end"), play.said(), "and nothing is lost");
    }

    @Test
    void moreThanHalfHaveToAgree() {
        for (int players = 2; players <= 4; players++) {
            Scene level = Level.blank(1);
            scene(level, "start").steps.get(1).seconds = 30;
            Play play = new Play(level, new Progress(), List.of("Ana", "Bo", "Cy", "Di").subList(0, players).toArray(String[]::new));
            int[] ids = java.util.stream.IntStream.rangeClosed(1, players).toArray();
            play.run(1, 0, ids);
            int needed = players / 2 + 1;
            assertEquals(needed, play.stat(1, "sceneNeeds"));
            for (int id = 1; id < needed; id++) {
                play.skip(id);
                play.skip(id);
                play.run(0.1f, 0, ids);
                assertTrue(play.watching(), "one has only one vote");
                assertEquals(id, play.stat(players, "sceneSkips"));
                assertEquals(1, play.stat(id, "sceneSkip"));
            }
            play.skip(needed);
            play.run(0.1f, 0, ids);
            assertFalse(play.watching(), players + " players");
        }
    }

    @Test
    void whoIsNotThereHasNoSay() {
        Scene level = Level.blank(1);
        scene(level, "start").steps.get(1).seconds = 30;
        Play play = new Play(level, new Progress(), "Ana", "Bo");
        play.run(1, 0, 1, 2);
        play.skip(1);
        play.run(0.1f, 0, 1, 2);
        assertTrue(play.watching());
        // The connection of Bo is lost.
        play.run(2.5f, 0, 1);
        assertFalse(play.watching());

        play = new Play(level, new Progress(), "Ana", "Bo");
        play.run(1, 0, 1, 2);
        play.skip(1);
        play.game.leave(2);
        play.run(0.1f, 0, 1);
        assertFalse(play.watching());
    }

    @Test
    void whoComesInTheMiddleSeesTheRest() {
        Scene level = Level.blank(1);
        scene(level, "start");
        Play play = new Play(level, new Progress(), "Ana");
        play.run(2, 0, 1);
        play.game.join(2, "Bo");
        play.run(0.1f, 1, 1, 2);
        assertEquals(play.stat(1, "scene"), play.stat(2, "scene"));
        assertTrue(play.stat(2, "sceneTime") > 2);
        assertEquals(2, play.stat(2, "sceneNeeds"));
        float x = play.hero(2).x();
        play.run(1, 1, 1, 2);
        assertEquals(x, play.hero(2).x());
    }

    @Test
    void aSaveInTheMiddleGoesOnAndLaterItIsNotSeenAgain() {
        Scene level = Level.blank(1);
        scene(level, "start");
        Play play = new Play(level, new Progress(), "Ana");
        play.run(2, 0, 1);
        play.game.keep();
        Play later = new Play(level, play.saved, "Ana");
        later.run(0.1f, 0, 1);
        assertTrue(later.stat(1, "sceneTime") > 2);
        later.run(3, 0, 1);
        assertEquals(List.of("middle", "end"), later.said());
        // Another try from the beginning.
        later.game.keep();
        Play again = new Play(level, later.saved.fromTheStart(), "Ana");
        for (int i = 0; i < 15; i++) {
            again.run(STEP, 0, 1);
            assertFalse(again.watching());
        }
        assertEquals(List.of("middle", "end"), again.said(), "a door that waits for its end opens all the same");
        assertTrue(new Play(level, new Progress(), "Ana").saved == null);
    }

    @Test
    void aLostLevelRemembersWhatWasSeen() {
        Scene level = Level.blank(1);
        scene(level, "start");
        Goal goal = put(level, "goal", 0, 0, new Goal()).get(Goal.class);
        goal.lose = "end";
        Play play = new Play(level, new Progress(), "Ana");
        play.run(5, 0, 1);
        assertEquals(1, play.stat(1, "lost"));
        assertEquals(List.of("hello"), play.saved.scenes);
    }

    @Test
    void theEndOfTheMatchEndsTheScene() {
        Scene level = Level.blank(1);
        scene(level, "start");
        put(level, "goal", 0, 0, new Goal()).get(Goal.class).win = "middle";
        Play play = new Play(level, new Progress(), "Ana");
        play.run(3.2f, 0, 1);
        assertTrue(play.game.won());
        assertFalse(play.watching());
    }

    @Test
    void aScriptShowsOne() {
        Scene level = Level.blank(1);
        scene(level, "");
        put(level, "other script", 0, 0, new Script()).get(Script.class).text = "on start\n  wait 1 second\n  if cutscene(\"hello\")\n    show(\"yes\")\n  end\n  wait 0.1 seconds\n  show(\"after\")\n  if not cutscene(\"hello\")\n    show(\"no\")\n  end\nend\n";
        Play play = new Play(level, new Progress(), "Ana");
        play.run(0.9f, 0, 1);
        assertFalse(play.watching());
        play.run(1, 0, 1);
        assertTrue(play.watching());
        assertEquals(List.of("yes"), play.said());
        play.run(5, 0, 1);
        assertTrue(play.said().containsAll(List.of("yes", "middle", "end", "after", "no")), play.said().toString());
    }

    /** One on the floor with a companion halfway through raising them, and another whose connection broke. */
    @Test
    void theFallenAndTheAwayWaitForTheEnd() {
        Scene level = Level.blank(1);
        scene(level, "go").steps.get(1).seconds = 40;
        Hazard fire = put(level, "fire", 12, 8, new Hazard()).get(Hazard.class);
        fire.width = 4;
        fire.depth = 40;
        fire.height = 4;
        fire.damage = 1000;
        put(level, "late", 0, 0, new Script()).get(Script.class).text = "on start\n  wait 12 seconds\n  send(\"go\")\nend\n";
        Play play = new Play(level, new Progress(), "Ana", "Bea", "Cleo");
        play.game.away(3, true);
        for (int i = 0; i < 300 && play.hero(1).health() > 0; i++) play.run(STEP, 1, 1);
        assertEquals(0, play.hero(1).health());
        for (int i = 0; i < 300 && play.stat(2, "help") <= 0; i++) play.run(STEP, 1, 2);
        assertEquals(1, play.stat(2, "help"));
        while (!play.watching() && play.stat(1, "respawn") > 0) play.tick();
        assertTrue(play.watching() && play.hero(1).health() == 0, "the scene comes while one is on the floor");
        float respawn = play.stat(1, "respawn");
        EntityState away = play.hero(3);
        for (int i = 0; i < 15 / STEP; i++) {
            // Nobody is raised meanwhile, and with the key they only ask to go on.
            play.press(2, 0, i < 5 / STEP ? CrystalDepthsGame.INTERACT : 0);
            play.press(1, 0, 0);
            play.tick();
        }
        assertTrue(play.watching(), "one of the two that are there is not enough, and the one away does not count");
        assertEquals(2, play.stat(1, "sceneNeeds"));
        assertEquals(respawn, play.stat(1, "respawn"), 1e-3, "15 seconds took nothing from the 12 that they have");
        assertEquals(0, play.hero(1).health());
        assertEquals(away, play.hero(3));
        // Back in the middle of it, and cut again.
        play.game.away(3, false);
        play.tick();
        play.game.away(3, true);
        play.skip(1);
        play.skip(2);
        play.run(0.2f, 0, 1, 2);
        assertFalse(play.watching());
        for (int i = 0; i < 3 / STEP; i++) {
            play.press(2, 0, CrystalDepthsGame.INTERACT);
            play.press(1, 0, 0);
            play.tick();
        }
        assertEquals(0.5f, play.hero(1).health(), 0.01f, "raised as if there had been no scene");
        assertEquals(1, play.hero(3).health());
    }

    @Test
    void scenesOfTheSameNameAreToldApart() {
        Scene level = Level.blank(1);
        Cutscene one = put(level, "scene", 0, 0, new Cutscene()).get(Cutscene.class);
        assertEquals("scene", CrystalDepthsGame.sceneKey(level, one));
        Cutscene other = put(level, "scene", 0, 0, new Cutscene()).get(Cutscene.class);
        assertNotEquals(CrystalDepthsGame.sceneKey(level, one), CrystalDepthsGame.sceneKey(level, other));
        one.entity().name = "x".repeat(500);
        assertEquals(Progress.MAX_SCENE, CrystalDepthsGame.sceneKey(level, one).length());
    }

    @Test
    void aSaveFromAStrangerIsChecked() {
        Progress progress = GSON.fromJson("{\"scenes\":[null,\"a\",\"a\",\"" + "b".repeat(1000) + "\"]}", Progress.class);
        assertEquals(List.of("a"), progress.checked().scenes);
        assertEquals(List.of(), GSON.fromJson("{\"scenes\":null}", Progress.class).checked().scenes);
        List<String> many = java.util.stream.IntStream.range(0, 5000).mapToObj(i -> "s" + i).toList();
        progress.scenes = many;
        assertEquals(Progress.MAX_SCENES, progress.checked().scenes.size());
    }

    @Test
    void theGolemIsIntroducedOnce() {
        Progress progress = new Progress();
        progress.room = 4;
        Play play = new Play(Level.build(), progress, "Ana");
        play.run(2.2f, 1, 1);
        assertTrue(play.watching(), play.hero(1).toString());
        Map<String, Float> stats = play.game.stats(1);
        assertEquals("boss iron_golem", play.level.entity(stats.get("scene").intValue()).name);
        play.run(6, 0, 1);
        assertFalse(play.watching());
        assertEquals(List.of("boss iron_golem"), play.saved.scenes);
        play = new Play(Level.build(), play.saved.fromTheRoom(), "Ana");
        for (int i = 0; i < 80; i++) {
            play.run(STEP, 1, 1);
            assertFalse(play.watching());
        }
    }
}
