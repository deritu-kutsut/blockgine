package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import dev.deritu.blockgine.core.SaveStore;
import dev.deritu.blockgine.input.Pad;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.net.InputCommand;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.ui.UiPainter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What easy and hard change, who may choose them and what is kept. */
class DifficultyTest {
    private static final float STEP = 1 / 30f;
    private CrystalDepthsGame game;
    private Progress saved;
    private int sequence;
    private final List<GameEvent> events = new ArrayList<>();

    private static Foe foe(Scene level, float x, float z) {
        var entity = level.create("foe");
        entity.transform.position.set(x, 0, z);
        Foe foe = entity.add(new Foe());
        foe.health = 100;
        foe.damage = 10;
        foe.windup = 1;
        foe.speed = 0.01f;
        foe.range = 4;
        return foe;
    }

    private void start(Scene level, Progress progress, int players) {
        events.clear();
        game = new CrystalDepthsGame(Level.serializer().read(Level.serializer().write(level)), progress, p -> saved = p);
        for (int i = 1; i <= players; i++) game.join(i, "Ana" + i);
    }

    private static Progress on(Difficulty difficulty) {
        Progress progress = new Progress();
        progress.difficulty = difficulty.id;
        return progress;
    }

    private void press(int buttons) {
        game.input(1, new InputCommand(++sequence, 0, 0, (float) Math.PI / 2, buttons), STEP);
        game.tick(STEP);
        events.addAll(game.drainEvents());
    }

    private EntityState enemy() {
        return game.entities().stream().filter(DepthsBot::enemy).findFirst().orElse(null);
    }

    private float stat(String name) {
        return game.stats(1).getOrDefault(name, 0f);
    }

    /** The seconds from the start of its first blow until that hurts, and how much. */
    private float[] blow() {
        int from = -1;
        for (int i = 0; i < 300; i++) {
            press(0);
            if (from < 0 && enemy().animation().equals("attack")) from = i;
            for (GameEvent event : events) if (event.name().equals("hurt")) return new float[] {(i - from) * STEP, event.amount()};
        }
        return fail("nobody was hurt");
    }

    /** The damage that it takes until it falls. */
    private float health(int players) {
        for (int i = 0; i < 3000 && enemy() != null; i++) press(CrystalDepthsGame.ATTACK);
        double all = events.stream().filter(event -> event.name().equals("hit")).mapToDouble(GameEvent::amount).sum(), last = events.stream().filter(event -> event.name().equals("hit")).toList().getLast().amount();
        assertNull(enemy(), players + " players could not");
        return (float) (all - last / 2);
    }

    /** The place where the players of a blank level begin has something in front. */
    private static Scene fight() {
        Scene level = Level.blank(1);
        var at = Rooms.of(level).entrance(0);
        foe(level, at.x + 1.8f, at.z);
        return level;
    }

    @Test
    void eachOneChangesTheHealthTheDamageAndTheWarnings() {
        for (Difficulty difficulty : Difficulty.values()) {
            start(fight(), on(difficulty), 1);
            float[] blow = blow();
            assertEquals(difficulty.warning, blow[0], 0.07f, difficulty + " warns");
            assertEquals(10 * difficulty.damage, blow[1], 0.01f, difficulty + " hurts");
            assertEquals(difficulty.stat(), stat("difficulty"));
            for (int players = 1; players <= 2; players++) {
                start(fight(), on(difficulty), players);
                float expected = 100 * difficulty.health * (1 + difficulty.company * (players - 1));
                assertEquals(expected, health(players), 25, difficulty + " with " + players);
            }
        }
    }

    /** What is not said is as it was, and so are the saves of before. */
    @Test
    void normalChangesNothing() {
        Difficulty normal = Difficulty.NORMAL;
        assertEquals(List.of(1f, 1f, 1f, 1f, 1f, 0.6f), List.of(normal.health, normal.damage, normal.warning, normal.potions, normal.heals, normal.company));
        Progress old = new Gson().fromJson("{\"room\":0,\"best\":12.5,\"seconds\":3}", Progress.class);
        start(fight(), old, 1);
        press(0);
        assertSame(normal, game.difficulty());
        assertFalse(game.stats(1).containsKey("difficulty") || game.stats(1).containsKey("record"));
        assertEquals(12.5f, stat("best"));
        assertSame(normal, Difficulty.of("anything"));
        for (float odd : new float[] {Float.NaN, Float.POSITIVE_INFINITY, -99}) assertNotNull(Difficulty.of(Map.of("difficulty", odd)));
    }

    @Test
    void aPotionHealsAsMuchAsItSays() {
        for (Difficulty difficulty : Difficulty.values()) {
            Scene level = Level.blank(1);
            start(level, on(difficulty), 1);
            // A quarter of the fall: only an enemy could hurt here, so the save says it.
            Progress hurt = on(difficulty);
            Scene fight = fight();
            fight.all(Foe.class).getFirst().damage = 70 / difficulty.damage;
            start(fight, hurt, 1);
            blow();
            float before = stat("health");
            press(CrystalDepthsGame.POTION);
            assertEquals(Math.min(stat("maxHealth"), before + 40 * difficulty.heals), stat("health"), 0.01f, difficulty.id);
        }
    }

    /** What was hurt stays as hurt as it was, a blow on its way waits for its new time, and the time counts for the easiest one. */
    @Test
    void itChangesInTheMiddleOfAFight() {
        Scene level = fight();
        Goal goal = level.create("goal").add(new Goal());
        goal.win = "foe down";
        level.all(Foe.class).getFirst().signal = "foe down";
        start(level, on(Difficulty.HARD), 1);
        while (enemy().health() > 0.7f) press(CrystalDepthsGame.ATTACK);
        float part = enemy().health();
        while (!enemy().animation().equals("attack")) press(0);
        for (int i = 0; i < 12; i++) press(0);
        events.clear();
        game.difficulty(Difficulty.EASY);
        assertEquals(part, enemy().health(), 1e-4f);
        // Half of the .8 seconds has gone, and the other half is now of 1.3.
        int ticks = 0;
        for (; events.stream().noneMatch(event -> event.name().equals("hurt")); ticks++) press(0);
        assertEquals(0.65f, ticks * STEP, 0.08f);
        assertEquals("easy", saved.difficulty);
        game.difficulty(Difficulty.HARD);
        press(0);
        assertEquals(1, stat("difficulty"));
        assertEquals(-1, stat("record"));
        health(1);
        for (int i = 0; i < 60 && !game.won(); i++) press(0);
        assertTrue(game.won());
        assertTrue(saved.bestEasy > 0, "the time is of the easiest one");
        assertEquals(0, saved.bestHard);
        assertEquals(0, saved.best);
        // The next level begins with what was chosen, and its time is its own.
        Progress next = new Gson().fromJson(new Gson().toJson(saved), Progress.class).begun();
        assertEquals("hard", next.difficulty);
        assertNull(next.easiest);
        start(fight(), next, 1);
        press(0);
        assertEquals(1, stat("record"));
    }

    @Test
    void aLevelMayLimitIt() {
        assertEquals(List.of(Difficulty.values()), Difficulty.allowed(null));
        Goal goal = new Goal();
        for (String limit : Difficulty.LIMITS) {
            goal.difficulty = limit;
            assertEquals(limit, String.join(" or ", Difficulty.allowed(goal).stream().map(one -> one.id).toList()));
        }
        goal.difficulty = "something else";
        assertEquals(3, Difficulty.allowed(goal).size());
        goal.difficulty = null;
        assertEquals(3, Difficulty.allowed(goal).size());
        Scene level = fight();
        level.create("goal").add(new Goal()).difficulty = "normal or hard";
        start(level, on(Difficulty.EASY), 1);
        assertSame(Difficulty.NORMAL, game.difficulty());
        game.difficulty(Difficulty.EASY);
        assertSame(Difficulty.NORMAL, game.difficulty());
        game.difficulty(Difficulty.HARD);
        assertSame(Difficulty.HARD, game.difficulty());
    }

    /** Offered after three falls in the same place, and not for a hole nor when there is nothing easier. */
    @Test
    void whoeverIsStuckIsToldOfAnEasierOne() {
        for (Difficulty difficulty : Difficulty.values()) {
            Scene level = fight();
            level.all(Foe.class).getFirst().damage = 500;
            level.all(Foe.class).getFirst().range = 30;
            level.all(Foe.class).getFirst().shoots = true;
            start(level, on(difficulty), 1);
            long falls = 0;
            for (int i = 0; i < 3000 && falls < 3; i++) {
                assertEquals(0, stat("stuck"), "after " + falls);
                press(0);
                falls = events.stream().filter(event -> event.name().equals("fallen")).count();
            }
            assertEquals(3, falls);
            assertEquals(difficulty == Difficulty.EASY ? 0 : 1, stat("stuck"), difficulty.id);
            assertSame(difficulty, game.difficulty(), "nobody changes it for them");
            game.difficulty(Difficulty.EASY);
            assertEquals(0, stat("stuck"));
        }
    }

    // ---- In the menu and in the windows ----

    private DepthsApp app;
    private final Map<String, float[]> texts = new HashMap<>();
    private final Pad.State pad = new Pad.State();

    private void open(Path folder) {
        app = new DepthsApp(DepthsAssets.open(), (name, volume, pitch, pan) -> {}, folder, "Ana", "en_us", () -> {});
        app.pad(state -> {
            System.arraycopy(pad.down, 0, state.down, 0, pad.down.length);
            return true;
        });
        frame();
    }

    private void frame() {
        app.frame(0.034f, 1280, 720);
        texts.clear();
        app.drawInterface(new UiPainter() {
            public void rect(float x, float y, float w, float h, float radius, int color) {}

            public void ellipse(float x, float y, float w, float h, int color) {}

            public void text(String text, float x, float y, float w, float h, float size, int color, boolean bold, int align, int valign) {
                texts.put(text, new float[] {x + w / 2, y + h / 2});
            }

            public void lines(List<Line> lines, float x, float y, float w, float h) {}

            public void image(String image, float x, float y, float w, float h, int tint) {}
        });
    }

    private void until(String what, BooleanSupplier done) {
        for (int i = 0; i < 1500 && !done.getAsBoolean(); i++) {
            frame();
            try {
                Thread.sleep(3);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        }
        assertTrue(done.getAsBoolean(), what + ": " + texts.keySet());
    }

    private void click(String text) {
        frame();
        float[] at = texts.get(text);
        assertNotNull(at, text + " in " + texts.keySet());
        app.pointer(at[0], at[1]);
        app.click(at[0], at[1]);
        app.released();
        frame();
    }

    private void press(Pad.Button button) {
        pad.down[button.ordinal()] = true;
        frame();
        pad.down[button.ordinal()] = false;
        frame();
    }

    private static void write(Path folder, String name, Scene level) throws Exception {
        Files.writeString(Files.createDirectories(folder.resolve("project/scenes")).resolve(name + ".scene.json"), Level.serializer().write(level));
    }

    @Test
    void aNewGameAsksAndThePauseChanges(@TempDir Path folder) {
        open(folder);
        click("New game");
        assertTrue(texts.containsKey("Difficulty: Normal"), texts.keySet().toString());
        click("Difficulty: Normal");
        assertTrue(texts.containsKey("Difficulty: Hard"));
        click("Start");
        until("the match", () -> app.session() != null && app.session().client().stats().containsKey("health"));
        assertSame(Difficulty.HARD, app.session().difficulty());
        if (app.session().client().stats().containsKey("choose")) app.action("hero take");
        for (int i = 0; i < 60; i++) frame();
        // With real keys: Escape, down to the button and Enter.
        app.back();
        frame();
        assertTrue(texts.containsKey("Paused") && texts.containsKey("Difficulty: Hard"), texts.keySet().toString());
        for (int i = 0; i < 12 && (!app.focus.on() || !app.focus.last().name().endsWith("Pause difficulty")); i++) {
            app.key("key.down", false);
            frame();
        }
        assertTrue(app.focus.last().name().endsWith("Pause difficulty"), app.focus.last().name());
        app.key("key.enter", false);
        until("easy", () -> texts.containsKey("Difficulty: Easy"));
        // And with a gamepad.
        press(Pad.Button.A);
        until("normal", () -> texts.containsKey("Difficulty: Normal"));
        press(Pad.Button.A);
        until("hard", () -> texts.containsKey("Difficulty: Hard"));
        assertTrue(texts.containsKey("Paused"));
        app.action("leave");
        app.close();
        assertEquals("hard", new SaveStore(folder.resolve("saves")).load("progress", Progress.class).difficulty);
        assertEquals("easy", new SaveStore(folder.resolve("saves")).load("progress", Progress.class).easiest);
        // It goes on as it was, and the next new game proposes the last one that was chosen in the menu.
        open(folder);
        click("Continue");
        until("the match", () -> app.session() != null && app.session().client().stats().containsKey("health"));
        assertSame(Difficulty.HARD, app.session().difficulty());
        app.close();
    }

    @Test
    void aListOfLevelsSaysWhichOneAndAnAuthorMayFixIt(@TempDir Path folder) throws Exception {
        Scene fixed = Level.blank(1), free = Level.blank(1);
        fixed.create("goal").add(new Goal()).difficulty = "easy";
        write(folder, "one", free);
        write(folder, "two", fixed);
        open(folder);
        click("My games");
        click("Levels");
        until("the first", () -> texts.containsKey("Difficulty: Normal"));
        click("two");
        until("its own", () -> texts.containsKey("Difficulty: Easy"));
        click("Difficulty: Easy");
        assertTrue(texts.containsKey("Difficulty: Easy"), "nobody can change it");
        click("Play from the start");
        until("the match", () -> app.session() != null && app.session().client().stats().containsKey("health"));
        assertSame(Difficulty.EASY, app.session().difficulty());
        app.back();
        frame();
        click("Difficulty: Easy");
        assertTrue(texts.containsKey("Difficulty: Easy"));
        app.action("leave");
        frame();
        click("one");
        click("Difficulty: Normal");
        assertTrue(texts.containsKey("Difficulty: Hard"));
        click("Play from the start");
        until("the match", () -> app.session() != null && app.session().client().stats().containsKey("health"));
        assertSame(Difficulty.HARD, app.session().difficulty());
        app.close();
    }

    /** A lost level can be tried again on an easier one, for whoever wants. */
    @Test
    void aDefeatOffersAnEasierTry(@TempDir Path folder) throws Exception {
        Scene level = fight();
        Foe foe = level.all(Foe.class).getFirst();
        foe.damage = 500;
        foe.shoots = true;
        foe.range = 30;
        Goal goal = level.create("goal").add(new Goal());
        goal.lives = 1;
        write(folder, "one", level);
        open(folder);
        app.action("levels");
        frame();
        app.action("level play");
        until("the end", () -> texts.containsKey("Try again on Easy"));
        assertTrue(texts.containsKey("Try again"));
        click("Try again on Easy");
        until("another match", () -> app.session() != null && !texts.containsKey("Try again on Easy") && app.session().client().stats().getOrDefault("health", 0f) > 0);
        assertSame(Difficulty.EASY, app.session().difficulty());
        until("the end", () -> texts.containsKey("Try again"));
        assertTrue(texts.keySet().stream().noneMatch(text -> text.startsWith("Try again on")));
        app.close();
    }
}
