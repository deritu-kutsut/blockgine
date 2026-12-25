package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.editor.EditorHost.Problem;
import dev.deritu.blockgine.logic.LevelLogic;
import dev.deritu.blockgine.logic.Liquid;
import dev.deritu.blockgine.logic.Mover;
import dev.deritu.blockgine.logic.Script;
import dev.deritu.blockgine.logic.Trigger;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.net.InputCommand;
import dev.deritu.blockgine.scene.BoxCollider;
import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.script.Program;
import dev.deritu.blockgine.script.ScriptException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Scripts with the real rules of the game, and the ones that docs/SCRIPTING.md teaches. */
class ScriptedLevelTest {
    private static final float STEP = 1 / 30f;
    private static final Gson GSON = new GsonBuilder().serializeSpecialFloatingPointValues().create();

    @TempDir
    Path folder;

    private static final class Play {
        final Scene level;
        final CrystalDepthsGame game;
        final int players;
        final List<GameEvent> events = new ArrayList<>();
        Progress saved;
        int sequence;
        /** The one who walks. The others stand still. */
        int walker = 1;

        Play(Scene level, Progress from, String... names) {
            this.level = level;
            players = names.length;
            game = new CrystalDepthsGame(Level.serializer().read(Level.serializer().write(level)), "file", from, p -> saved = GSON.fromJson(GSON.toJson(p), Progress.class));
            for (int i = 0; i < names.length; i++) game.join(i + 1, names[i]);
        }

        EntityState hero(int id) {
            return game.entities().stream().filter(e -> e.id() == id).findFirst().orElseThrow();
        }

        void tick(float x, float z, float aim, int buttons) {
            for (int id = 1; id <= players; id++) game.input(id, new InputCommand(++sequence, id == walker ? x : 0, id == walker ? z : 0, aim, buttons), STEP);
            game.tick(STEP);
            events.addAll(game.drainEvents());
            assertEquals(List.of(), said(ScriptNews.MISTAKE));
        }

        Play rest(float seconds) {
            for (int i = 0; i < Math.round(seconds / STEP); i++) tick(0, 0, 0, 0);
            return this;
        }

        void walk(float x, float z) {
            for (int i = 0; i < 400; i++) {
                float dx = x - hero(walker).x(), dz = z - hero(walker).z(), far = (float) Math.hypot(dx, dz);
                if (far < 0.12f) return;
                float speed = Math.min(1, far / (PlayerMotion.SPEED * STEP));
                tick(dx / far * speed, dz / far * speed, 0, 0);
            }
            fail("could not reach " + x + " " + z);
        }

        /** Goes for the closest enemy, and rests while there is none. */
        void fight(float seconds) {
            for (int i = 0; i < Math.round(seconds / STEP) && !game.over(); i++) {
                EntityState me = hero(1), enemy = foes().stream().min(java.util.Comparator.comparingDouble(e -> Math.hypot(e.x() - me.x(), e.z() - me.z()))).orElse(null);
                if (enemy == null) {
                    tick(0, 0, 0, 0);
                    continue;
                }
                float dx = enemy.x() - me.x(), dz = enemy.z() - me.z(), far = (float) Math.hypot(dx, dz);
                tick(far > 1.5f ? dx / far : 0, far > 1.5f ? dz / far : 0, (float) Math.atan2(dx, dz), CrystalDepthsGame.ATTACK);
            }
        }

        List<EntityState> foes() {
            return game.entities().stream().filter(e -> (e.type().startsWith(Foe.TYPE) || List.of("minion", "warrior", "mage", "golem").contains(e.type())) && e.health() > 0).toList();
        }

        List<String> said(String word) {
            return events.stream().map(e -> ScriptNews.of(word, e)).filter(java.util.Objects::nonNull).toList();
        }

        float stat(String name) {
            return game.stats(1).get(name);
        }

        Play again() {
            game.keep();
            return new Play(level, saved, "Ana");
        }
    }

    private static Entity put(Scene level, String name, float x, float z, Component... components) {
        Entity entity = level.create(name);
        entity.transform.position.set(x, 0, z);
        for (Component component : components) entity.add(component);
        return entity;
    }

    private static Script script(String text) {
        Script script = new Script();
        script.text = text;
        return script;
    }

    private static Trigger trigger(String signal, float size) {
        Trigger trigger = new Trigger();
        trigger.signal = signal;
        trigger.width = trigger.depth = size;
        return trigger;
    }

    /** One room with nothing to fight, won by a signal. */
    private static Scene room(String win) {
        Scene level = Level.blank(1);
        level.all(Spawner.class).stream().filter(spawner -> spawner.kind.equals("altar") || spawner.kind.equals("chest")).map(Component::entity).toList().forEach(Entity::remove);
        put(level, "goal", 0, 0, new Goal()).get(Goal.class).win = win;
        return level;
    }

    private static Progress strong() {
        Progress progress = new Progress();
        progress.might = progress.vigor = 5;
        return progress;
    }

    private static List<String> examples() throws IOException {
        return Pattern.compile("(?ms)^```\n(.*?)^```$").matcher(Files.readString(Path.of("../docs/SCRIPTING.md")).replace("\r", "")).results().map(found -> found.group(1)).toList();
    }

    private static String example(String part) throws IOException {
        return examples().stream().filter(text -> text.contains(part)).findFirst().orElseThrow();
    }

    private List<Problem> problems(Scene level) {
        return new DepthsEditor(folder, null, new Language(), open -> {}, name -> {}, () -> {}).problems(level);
    }

    private static List<String> texts(List<Problem> problems) {
        Language language = new Language();
        return problems.stream().map(p -> language.tr(p.text(), p.values().stream().map(v -> v instanceof Problem in ? language.tr(in.text(), in.values().toArray()) : v).toArray())).toList();
    }

    // ---- The guide ----

    @Test
    void theExamplesOfTheGuideAreWellWritten() throws IOException {
        List<String> examples = examples();
        assertEquals(9, examples.size());
        for (String text : examples) Program.of(text);
        assertEquals(Script.EXAMPLE, examples.getFirst(), "it says that the editor begins with this one");
    }

    @Test
    void theLevelOfTheWavesIsWonByTwoPlayers() throws IOException {
        Scene level = room("arena won");
        put(level, "arena", 8, 8, trigger("arena", 4));
        put(level, "mark 1", 14, 4);
        put(level, "mark 2", 14, 12);
        put(level, "waves", 0, 0, script(example("let waves")));
        assertEquals(List.of(), problems(level));

        Play play = new Play(level, strong(), "Ana", "Leo");
        play.rest(3);
        assertEquals(List.of(), play.foes());
        play.walk(8, 8);
        play.rest(3);
        assertEquals(2, play.foes().size());
        play.fight(120);
        assertTrue(play.game.over());
        assertEquals(1, play.stat("won"));
        assertEquals(List.of("Wave 1 of 3", "Wave 2 of 3", "Wave 3 of 3"), play.said(ScriptNews.SHOW));
        assertEquals(3, play.said(ScriptNews.SOUND).size());
        for (int id = 1; id <= 2; id++) assertTrue(play.game.stats(id).get("coins") >= 25, "coins of " + id);
        assertFalse(play.saved.moment != null, "a victory has nothing to go back to");
    }

    @Test
    void theCodeOpensOnlyInItsOrder() throws IOException {
        Scene level = room("code");
        float x = 6;
        for (String colour : List.of("red", "green", "blue")) {
            Trigger button = put(level, colour, x += 3, 8, trigger(colour, 1)).get(Trigger.class);
            button.repeat = true;
        }
        put(level, "code", 0, 0, script(example("let code")));
        Play play = new Play(level, new Progress(), "Ana");
        float[] red = {9, 5}, green = {12, 5}, blue = {15, 5};
        for (float[] one : List.of(red, green, green, red)) {
            play.walk(one[0], 5);
            play.walk(one[0], 8);
            play.walk(one[0], 5);
        }
        assertEquals(3, play.said(ScriptNews.SHOW).size(), "only the first green was right");
        assertFalse(play.game.over());
        for (float[] one : List.of(green, red, blue)) {
            play.walk(one[0], 5);
            play.walk(one[0], 8);
            if (one != blue) play.walk(one[0], 5);
        }
        play.rest(0.2f);
        assertEquals(1, play.stat("won"));
    }

    @Test
    void theBossCallsForHelpOnce() throws IOException {
        Scene level = room("never");
        Foe boss = put(level, "boss", 20, 8, new Foe()).get(Foe.class);
        boss.health = 200;
        boss.speed = 0;
        put(level, "crystal", 20, 6);
        put(level, "help", 0, 0, script(example("let called")));
        put(level, "blow", 0, 0, script("on start\n  wait 2 seconds\n  hurt(\"boss\", 60)\nend"));
        Play play = new Play(level, new Progress(), "Ana").rest(1.5f);
        assertEquals(1, play.foes().size());
        play.rest(4);
        assertEquals(3, play.foes().size());
        assertFalse(play.said(ScriptNews.PARTICLES).isEmpty());
        play.rest(4);
        assertEquals(3, play.foes().size());
        assertEquals(1, play.said(ScriptNews.SHOW).size());
    }

    @Test
    void theLiftWaitsForEverybody() throws IOException {
        Scene level = room("never");
        Mover mover = new Mover();
        mover.on = "nobody";
        Entity lift = put(level, "lift", 14, 6, mover, new BoxCollider(6, 1, 6));
        lift.transform.position.y = -0.9f;
        put(level, "on the lift", 14, 6, trigger("", 5));
        put(level, "rules", 0, 0, script(example("let up")));
        Play play = new Play(level, new Progress(), "Ana", "Leo");
        play.walk(14, 6);
        play.rest(6);
        assertEquals(0.1f, play.hero(1).y(), 0.05f, "one is not on it");
        play.walker = 2;
        play.walk(13, 6);
        play.rest(7);
        for (int id = 1; id <= 2; id++) assertEquals(4.1f, play.hero(id).y(), 0.05f);
        play.rest(7.3f);
        assertEquals(0.1f, play.hero(1).y(), 0.15f);
    }

    @Test
    void theTideComesAndGoes() throws IOException {
        Scene level = room("never");
        Liquid sea = new Liquid();
        sea.on = "flood";
        sea.off = "ebb";
        sea.width = sea.depth = 40;
        sea.height = 3;
        put(level, "sea", 14, 6, sea);
        put(level, "rules", 0, 0, script(example("send \"flood\"")));
        Play play = new Play(level, new Progress(), "Ana");
        play.rest(2);
        assertEquals(0, play.hero(1).y(), 0.1f);
        play.rest(20);
        assertTrue(play.hero(1).y() > 1.8f, "it swims at " + play.hero(1).y());
        assertEquals(List.of("The water comes"), play.said(ScriptNews.SHOW));
        play.rest(10);
        assertEquals(0, play.hero(1).y(), 0.1f);
    }

    // ---- What a script may do ----

    /** Runs a part of a script and gives what it shows. */
    private static List<String> run(Scene level, String lines) {
        put(level, "rules", 0, 0, script("on start\n" + lines + "\nend"));
        return new Play(level, new Progress(), "Ana").rest(1).said(ScriptNews.SHOW);
    }

    @Test
    void thePlayersGetWhatAScriptGives() {
        Scene level = room("never");
        put(level, "rules", 0, 0, script("""
                on start
                  let me = players()[1]
                  show(health(me))
                  show(hurt(me, 30))
                  show(health(me) < 100)
                  show(heal(me, 1000))
                  show(health(me))
                  show(heal(me, 10))
                  show(give(me, "coins", 12))
                  show(give(me, "Potions", 500) < 500)
                  show(give(me, "diamond_sword"))
                  show(drop("coins", [8, 0, 8], 5))
                  show(drop("bread", [8, 0, 8], 3))
                  show(drop("bread", [8, -40, 8]))
                  show(spawn("golem", [8, -40, 8]) == nothing)
                  show(length(enemies()))
                end
                """));
        Play play = new Play(level, new Progress(), "Ana").rest(0.2f);
        assertEquals(List.of("100", "true", "true", "true", "100", "false", "12", "true", "1", "true", "true", "false", "true", "0"), play.said(ScriptNews.SHOW));
        assertEquals(12, play.stat("coins"));
        play.walk(8, 8);
        play.rest(1);
        assertEquals(17, play.stat("coins"));
        play.game.keep();
        assertTrue(play.saved.bag.contains("diamond_sword"));
        assertTrue(play.saved.bag.contains("bread"));
    }

    @Test
    void enemiesOfAScriptAreCountedAndEnd() {
        Scene level = room("never");
        put(level, "like this", 25, 8, new Foe()).get(Foe.class).on = "never";
        assertEquals(List.of("true", "1", "true", "40"), run(level, """
                let one = spawn("like this", [20, 0, 8])
                show(one != nothing)
                show(length(enemies()))
                show(hurt(one, 100000))
                let other = spawn("minion", [20, 0, 4])
                show(health(other))
                """));
        // As many as anybody wants, but not more than there may be.
        level = room("never");
        put(level, "rules", 0, 0, script("every 0.1 seconds\n  spawn(\"minion\", [random(18, 28), 0, random(1, 15)])\nend"));
        Play play = new Play(level, strong(), "Ana").rest(25);
        assertEquals(CrystalDepthsGame.MAX_FOES, play.foes().size());
    }

    @Test
    void aMistakeStopsOnlyTheScriptAndIsTold() {
        Scene level = room("never");
        Entity bad = put(level, "broken", 0, 0, script("on start\n  wait 0.5 seconds\n  hurt(\"nobody here\", 5)\nend"));
        put(level, "wrong", 0, 0, script("on start\n  show(\"x\"\nend"));
        put(level, "good", 0, 0, script("every 0.5 seconds\n  show(\"on\")\nend"));
        Play play = new Play(level, new Progress(), "Ana");
        for (int i = 0; i < 60; i++) {
            play.game.input(1, new InputCommand(i + 1, 0, 0, 0, 0), STEP);
            play.game.tick(STEP);
            play.events.addAll(play.game.drainEvents());
        }
        assertEquals(4, play.said(ScriptNews.SHOW).size(), 1);
        List<ScriptException> mistakes = play.events.stream().map(ScriptNews::mistake).filter(java.util.Objects::nonNull).toList();
        assertEquals(2, mistakes.size());
        assertEquals("Line 3: There is no object called nobody here", mistakes.get(1).getMessage());
        assertEquals(bad.id(), play.events.stream().filter(e -> ScriptNews.mistake(e) != null).toList().get(1).entity());
    }

    // ---- Going on ----

    @Test
    void aMatchGoesOnInTheMiddleOfAWait() throws IOException {
        Scene level = room("arena won");
        put(level, "arena", 8, 8, trigger("arena", 4));
        put(level, "mark 1", 14, 4);
        put(level, "mark 2", 14, 12);
        put(level, "waves", 0, 0, script(example("let waves")));
        Play play = new Play(level, strong(), "Ana");
        play.walk(8, 8);
        List<String> shown = new ArrayList<>();
        int stops = 0;
        for (; stops < 400 && !play.game.over(); stops++) {
            play.fight(0.7f);
            shown.addAll(play.said(ScriptNews.SHOW));
            if (!play.game.over()) play = play.again();
        }
        assertTrue(stops > 10, "" + stops);
        assertEquals(List.of("Wave 1 of 3", "Wave 2 of 3", "Wave 3 of 3"), shown);
        assertEquals(1, play.stat("won"));
    }

    @Test
    void whoWasCalledIsNotMixedUpAfterASave() {
        Scene level = room("never");
        put(level, "rules", 0, 0, script("""
                on start
                  let first = spawn("minion", [25, 0, 4])
                  wait 1 second
                  let second = spawn("warrior", [25, 0, 12])
                  hurt(second, 10000)
                  show(alive(first) and not alive(second) and health(first) == 40)
                end
                """));
        Play play = new Play(level, new Progress(), "Ana").rest(0.5f).again().rest(1);
        assertEquals(List.of("true"), play.said(ScriptNews.SHOW));
        assertEquals(1, play.foes().size());
    }

    @Test
    void aDamagedSaveIsNoProblem() throws IOException {
        Scene level = room("arena won");
        put(level, "arena", 4, 6, trigger("arena", 8));
        put(level, "mark 1", 14, 4);
        put(level, "mark 2", 14, 12);
        put(level, "waves", 0, 0, script(example("let waves")));
        Play play = new Play(level, strong(), "Ana").rest(3.3f);
        play.game.keep();
        String whole = GSON.toJson(play.saved);
        assertTrue(whole.contains("called 1"));
        java.util.Random random = new java.util.Random(4);
        List<String> parts = List.of("called 1", "minion", "#999", "called", "-1", "1e9", "null", "2", "true", "[]", "\"\"");
        int read = 0;
        for (int i = 0; i < 300; i++) {
            String text = whole;
            int from = text.indexOf("\"moment\"") + random.nextInt(text.length() - text.indexOf("\"moment\"") - 10);
            java.util.regex.Matcher value = Pattern.compile("-?\\d+(\\.\\d+)?|\"[^\"]*\"(?!:)|true|false").matcher(text);
            if (!value.find(from)) continue;
            String other = parts.get(random.nextInt(parts.size()));
            if (value.group().startsWith("\"") && !other.startsWith("\"")) other = "\"" + other + "\"";
            text = text.substring(0, value.start()) + other + text.substring(value.end());
            Progress damaged;
            try {
                damaged = GSON.fromJson(text, Progress.class);
            } catch (RuntimeException e) {
                continue;
            }
            read++;
            Play next = new Play(level, damaged, "Ana");
            for (int tick = 0; tick < 20; tick++) next.game.tick(STEP);
        }
        assertTrue(read > 100, "" + read);
        // Nobody can bring in more enemies than there may be, nor the same one twice.
        Moment moment = play.saved.moment;
        Moment.Enemy one = moment.enemies().getFirst();
        play.saved.moment = new Moment(moment.version(), moment.level(), moment.cleared(), moment.announced(), moment.waiting(), java.util.Collections.nCopies(500, one), moment.items(), moment.loot(), moment.barrels(), moment.heroes(), moment.logic(), moment.called(), moment.signals());
        assertEquals(1, new Play(level, play.saved, "Ana").foes().size());
    }

    // ---- Check ----

    @Test
    void checkReadsTheScripts() {
        Scene level = Level.blank(1);
        put(level, "bench", 5, 5);
        put(level, "rules", 0, 0, script("""
                on signal "nobody sends this"
                  spawn("dragon", "bench")
                  spawn("minion", "chair")
                  drop("excalibur", [1, 0, 1])
                  move("bench", 0, 1, 0)
                  players("bench")
                  particles("confetti", "bench")
                  health("somebody")
                  send "for nobody"
                end
                """));
        List<Problem> found = problems(level);
        assertEquals(List.of(
                "Line 2 of its script: There is no enemy called dragon",
                "Line 3 of its script: There is no object called chair",
                "Line 5 of its script: bench needs a Mover to be moved by a script",
                "Line 6 of its script: bench is no area. A Trigger or a room is one",
                "Line 8 of its script: There is no object called somebody"), texts(found).stream().filter(text -> text.startsWith("Line") && !text.startsWith("Line 4") && !text.startsWith("Line 7")).toList());
        List<String> all = texts(found);
        assertTrue(all.stream().anyMatch(text -> text.startsWith("Line 4") && text.contains("excalibur")), all.toString());
        assertTrue(all.stream().anyMatch(text -> text.startsWith("Line 7") && text.contains("confetti")), all.toString());
        assertTrue(all.stream().anyMatch(text -> text.contains("nobody sends this")), all.toString());
        assertTrue(all.stream().anyMatch(text -> text.contains("for nobody")), all.toString());
        assertTrue(found.stream().noneMatch(Problem::error));

        level = Level.blank(1);
        Entity broken = put(level, "rules", 0, 0, script("on start\n  show(\nend"));
        found = problems(level);
        assertEquals(1, found.size());
        assertTrue(found.getFirst().error());
        assertEquals(broken.id(), found.getFirst().entity().id());
        assertTrue(texts(found).getFirst().startsWith("Line 3 of its script: "), texts(found).toString());
    }

    @Test
    void checkKnowsTheWaysThatAScriptOpens() {
        for (String text : List.of("", "on start\n  move(\"gate\", 0, -6, 0)\nend", "on start\n  send \"open\"\nend", "on start\n  send \"op\" + \"en\"\nend",
                "on start\n  let far = -6\n  move(\"gate\", 0, far, 0)\nend", "on start\n  turn(\"gate\", 90)\nend")) {
            Scene level = Level.blank(1);
            Mover mover = new Mover();
            mover.on = text.contains("op") ? "open" : "nobody sends it";
            mover.moveY = text.contains("op") ? -6 : 0;
            put(level, "gate", 15, 8, mover, new BoxCollider(1, 5, 24));
            put(level, "rules", 0, 0, script(text));
            List<String> found = texts(WayCheck.of(level, Rooms.of(level), List.of()));
            if (text.isEmpty()) assertTrue(found.getFirst().startsWith("The players cannot reach"), found.toString());
            else if (text.contains("far")) assertTrue(found.size() == 1 && found.getFirst().startsWith("A script moves things"), found.toString());
            else assertEquals(List.of(), found, text);
        }
    }

    // ---- What strangers send ----

    @Test
    void aServerCannotShowAnything() {
        for (String text : List.of("script mistake", "script mistake\n", "script mistake\nx\ny", "script mistake\n99999999999\ny", "script mistake\n5")) assertNull(ScriptNews.mistake(new GameEvent(text, 1, 0, 0, 0, 0)), text);
        ScriptException long_ = ScriptNews.mistake(new GameEvent("script mistake\n5\n" + "a\u00A7k".repeat(5000) + "\n1".repeat(500), 1, 0, 0, 0, 0));
        assertTrue(long_.text.length() <= 200 && long_.values.length <= 6);
        assertNull(ScriptNews.sound("../../secret name"));
        assertNull(ScriptNews.sound("a".repeat(500)));
        try (DepthsApp app = new DepthsApp(DepthsAssets.open(), (name, volume, pitch, pan) -> {}, folder, "Ana", "en", () -> {})) {
            app.action("new");
            for (int i = 0; i < 400 && app.view() == null; i++) app.frame(STEP, 1280, 720);
            assertNotNull(app.view());
            for (float bad : new float[] {Float.NaN, Float.POSITIVE_INFINITY, -1e30f, 1e30f}) {
                for (String name : List.of("script show\nhello", "script show\n", "script sound\nblock.bell.use", "script sound\n%&", "script particles\nflame", "script particles\nnone", "script other\nx")) {
                    app.view().event(new GameEvent(name, 0, bad, bad, bad, bad));
                }
                for (int i = 0; i < 5; i++) app.frame(STEP, 1280, 720);
            }
        }
    }
}
