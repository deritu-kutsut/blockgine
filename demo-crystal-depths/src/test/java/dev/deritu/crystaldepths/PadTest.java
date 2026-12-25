package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.deritu.blockgine.input.Keys;
import dev.deritu.blockgine.input.Pad;
import dev.deritu.blockgine.logic.Cutscene;
import dev.deritu.blockgine.logic.Timer;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.ui.UiPainter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The game without a mouse: every window with only a gamepad or only the arrows, and a match. */
class PadTest {
    /** A gamepad that does what the test says. */
    private static final class Pretended implements Pad {
        final State now = new State();
        boolean there = true;

        @Override
        public boolean read(State state) {
            if (!there) return false;
            System.arraycopy(now.down, 0, state.down, 0, now.down.length);
            state.leftX = now.leftX;
            state.leftY = now.leftY;
            state.rightX = now.rightX;
            state.rightY = now.rightY;
            state.leftTrigger = now.leftTrigger;
            state.rightTrigger = now.rightTrigger;
            state.style = now.style;
            return true;
        }
    }

    private static final Pad.Button[] WAYS = {Pad.Button.RIGHT, Pad.Button.DOWN, Pad.Button.LEFT, Pad.Button.UP};

    @TempDir
    Path folder;
    private DepthsApp app;
    private final Pretended pad = new Pretended();
    private int width = 1280, height = 720;
    private final List<String> texts = new ArrayList<>();
    private String sounds = "";

    @BeforeEach
    void open() {
        app = new DepthsApp(DepthsAssets.open(), (name, volume, pitch, pan) -> sounds += name + "@" + volume + " ", folder, "Ana", "en_us", () -> {});
        app.pad(pad);
        frames(2);
    }

    @AfterEach
    void close() {
        app.close();
    }

    private void frames(int count) {
        for (int i = 0; i < count; i++) {
            app.frame(0.034f, width, height);
            texts.clear();
            app.drawInterface(new UiPainter() {
                public void rect(float x, float y, float w, float h, float radius, int color) {}

                public void ellipse(float x, float y, float w, float h, int color) {}

                public void text(String text, float x, float y, float w, float h, float size, int color, boolean bold, int align, int valign) {
                    texts.add(text);
                }

                public void lines(List<Line> lines, float x, float y, float w, float h) {}

                public void image(String image, float x, float y, float w, float h, int tint) {}
            });
        }
    }

    private void press(Pad.Button button) {
        pad.now.down[button.ordinal()] = true;
        frames(1);
        pad.now.down[button.ordinal()] = false;
        frames(1);
    }

    private static void sleep() {
        try {
            Thread.sleep(2);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    private String chosen() {
        return app.focus.on() ? app.focus.last().name() : "";
    }

    private Set<String> all() {
        Set<String> names = new TreeSet<>();
        for (Focus.Spot spot : app.spots()) names.add(spot.name());
        return names;
    }

    /** Goes everywhere that the ways lead to, as somebody who does not know the window. Returns what was never reached. */
    private Set<String> unreached(int ways, java.util.function.IntConsumer go) {
        Set<String> left = all();
        Map<String, String[]> leads = new HashMap<>();
        left.remove(chosen());
        // The pages of these are turned with the shoulders or Tab, and not chosen.
        if (app.items.walks()) left.removeIf(name -> name.contains(" Page ") || name.contains(" Tab "));
        for (int moves = 0; moves < 6000; moves++) {
            left.removeAll(Set.of(chosen()));
            // The nearest place from where one way was not tried.
            ArrayDeque<List<Integer>> paths = new ArrayDeque<>(List.of(List.of()));
            ArrayDeque<String> places = new ArrayDeque<>(List.of(chosen()));
            Set<String> seen = new TreeSet<>(places);
            List<Integer> path = null;
            while (path == null && !places.isEmpty()) {
                String[] from = leads.computeIfAbsent(places.poll(), k -> new String[ways]);
                List<Integer> before = paths.poll();
                for (int way = 0; way < ways && path == null; way++) {
                    List<Integer> next = new ArrayList<>(before);
                    next.add(way);
                    if (from[way] == null) path = next;
                    else if (seen.add(from[way])) {
                        places.add(from[way]);
                        paths.add(next);
                    }
                }
            }
            if (path == null || left.isEmpty()) break;
            for (int way : path) {
                String from = chosen();
                go.accept(way);
                leads.computeIfAbsent(from, k -> new String[ways])[way] = chosen();
                left.remove(chosen());
            }
        }
        return left;
    }

    /** One window: all of it with the cross, with the arrows and with Tab, and then out of it. */
    private void through(String what, Runnable open) {
        for (int[] size : new int[][] {{1280, 720}, {854, 480}}) {
            width = size[0];
            height = size[1];
            frames(1);
            open.run();
            press(Pad.Button.L3);

            String where = what + " at " + width;
            Set<String> before = all();
            assertFalse(before.isEmpty(), where);
            // Moving never opens anything.
            assertEquals(Set.of(), unreached(WAYS.length, way -> press(WAYS[way])), where + " with the cross");
            assertTrue(app.usesPad() && app.focus.on() || app.items.walks(), where);
            assertEquals(before.isEmpty(), all().isEmpty(), where);
            if (!app.items.walks()) assertEquals(Set.of(), unreached(2, way -> press(way == 0 ? Pad.Button.RB : Pad.Button.LB)).stream().filter(name -> !app.items.isOpen()).collect(java.util.stream.Collectors.toSet()), where + " with the shoulders");
            app.pointer(1 + width, height / 3f);
            String[] keys = {"key.right", "key.down", "key.left", "key.up"};
            assertEquals(Set.of(), unreached(4, way -> {
                app.key(keys[way], false);
                frames(1);
            }), where + " with the arrows");
            assertFalse(app.usesPad(), where);
            press(Pad.Button.L3);
            for (int i = 0; i < 8 && !home(); i++) press(Pad.Button.B);
            assertTrue(home(), where + " cannot be left: " + texts);
        }
    }

    private boolean home() {
        return app.session() == null ? texts.contains("Crystal Depths") && texts.contains("Options") && !app.items.isOpen() && !app.overlaid() : !app.windowed();
    }

    @Test
    void everyWindowOfTheMenu() {
        through("menu", () -> {});
        for (String action : List.of("options", "games", "levels", "coop", "new game", "plugins", "advancements", "statistics")) through(action, () -> app.action(action));
        for (String page : List.of("controls", "sounds", "accessibility")) through(page, () -> app.action(page));
        through("story", () -> {
            app.action("story");
            for (int i = 0; i < 1000 && !texts.contains("Edit a copy"); i++) {
                frames(1);
                sleep();
            }
        });
        through("naming", () -> {
            app.action("games");
            app.action("game create");
        });
        through("letters", () -> app.typing.open("", 20, text -> {}));
    }

    /** It has more than a thousand things, and one never has to pass through all of them. */
    @Test
    void theCollection() {
        app.action("collection");
        frames(2);
        press(Pad.Button.L3);
        Set<String> seen = new TreeSet<>();
        for (int i = 0; i < 400; i++) {
            press(Pad.Button.DOWN);
            seen.add(chosen());
        }
        assertTrue(seen.size() > 90, seen.size() + " rows");
        for (int i = 0; i < 400 && chosen().contains(" item "); i++) press(Pad.Button.UP);
        for (int i = 0; i < 20 && !chosen().endsWith("Search"); i++) press(Pad.Button.RB);
        assertTrue(chosen().endsWith("Search"), chosen());
        press(Pad.Button.A);
        assertTrue(app.typing.isOpen());
        press(Pad.Button.B);
        assertFalse(app.typing.isOpen());
        assertTrue(app.items.isOpen());
        press(Pad.Button.B);
        assertFalse(app.items.isOpen());
    }

    private void level(Consumer<Scene> more) throws Exception {
        Scene level = Level.blank(1);
        more.accept(level);
        Path file = Files.createDirectories(folder.resolve("project/scenes")).resolve("one.scene.json");
        Files.writeString(file, Level.serializer().write(level));
        app.action("levels");
        app.action("level play");
        for (int i = 0; i < 400 && !app.items.bag.known(); i++) {
            frames(1);
            Thread.sleep(2);
        }
        frames(140);
        assertNotNull(app.view());
    }

    private static org.joml.Vector3f entrance(Scene level) {
        var at = Rooms.of(level).entrance(0);
        return new org.joml.Vector3f(at.x, at.y, at.z);
    }

    @Test
    void everyWindowOfAMatch() throws Exception {
        level(level -> {
            Merchant merchant = level.create("villager").add(new Merchant());
            merchant.profession = "farmer";
            merchant.entity().transform.position.set(entrance(level)).add(0, 0, 1.5f);
        });
        through("pause", () -> press(Pad.Button.START));
        through("options in the pause", () -> {
            press(Pad.Button.START);
            app.action("options");
        });
        through("controls in the pause", () -> {
            press(Pad.Button.START);
            app.action("controls");
        });
        through("bag", () -> press(Pad.Button.BACK));
        through("trade", () -> {
            press(Pad.Button.X);
            assertTrue(app.items.isOpen(), texts.toString());
        });
        through("advancements in a match", () -> app.key("key.l", false));
    }

    private void until(String what, java.util.function.BooleanSupplier done) throws InterruptedException {
        for (int i = 0; i < 1500 && !done.getAsBoolean(); i++) {
            frames(1);
            Thread.sleep(2);
        }
        assertTrue(done.getAsBoolean(), what + ": " + texts);
    }

    /** What the hero is, what it can do and what it gets better at. */
    @Test
    void theHeroIsChosenAndGetsBetter() throws Exception {
        press(Pad.Button.L3);
        app.action("new");
        until("the choice", () -> app.view() != null && app.heroes.choosing());
        assertEquals(Set.of(), unreached(WAYS.length, way -> press(WAYS[way])));
        for (int i = 0; i < 10 && !chosen().endsWith("row 0"); i++) press(Pad.Button.UP);
        for (int i = 0; i < 3; i++) press(Pad.Button.DOWN);
        assertEquals("Mage", app.heroes.chosen().name);
        // Out of it there is the pause, and the choice is there again after it.
        press(Pad.Button.B);
        assertTrue(texts.contains("Paused") && !texts.contains("Improvements"), texts.toString());
        press(Pad.Button.B);
        assertTrue(app.heroes.choosing());
        for (int i = 0; i < 10 && !chosen().endsWith("row 3"); i++) press(Pad.Button.UP);
        press(Pad.Button.A);
        until("a mage", () -> app.stats().containsKey("ability1") && !app.windowed());
        until("the tips", () -> texts.contains("LT  Fireball") && texts.contains("B"));
        press(Pad.Button.B);
        until("the second one", () -> app.stats().getOrDefault("rest2", 0f) > 0);
        app.close();

        Progress progress = new Progress();
        progress.hero = "Guardian";
        progress.growth = "300";
        progress.seed = 5L;
        Files.writeString(folder.resolve("saves/progress.json"), new com.google.gson.Gson().toJson(progress));
        open();
        press(Pad.Button.L3);
        app.action("continue");
        until("the match", () -> app.view() != null && app.stats().getOrDefault("boons", 0f) > 0);
        frames(3);
        // It has no button of its own.
        assertTrue(texts.contains("Menu  Choose an improvement"), texts.toString());
        through("improvements", () -> {
            press(Pad.Button.START);
            assertTrue(texts.contains("Improvements"), texts.toString());
            app.action("improve");
            assertTrue(app.heroes.improving());
        });
        float before = app.stats().get("boons");
        app.action("improve");
        frames(1);
        press(Pad.Button.DOWN);
        press(Pad.Button.A);
        until("one less", () -> app.stats().getOrDefault("boons", 0f) == before - 1);
        assertTrue(before > 1, "" + before);

        // The same while the bot plays and somebody looks.
        app.autoplay();
        app.action("improve");
        frames(1);
        press(Pad.Button.DOWN);
        press(Pad.Button.A);
        until("another less", () -> app.stats().getOrDefault("boons", 0f) == before - 2);
    }

    @Test
    void theTeamIsChosenWithIt() throws Exception {
        level(level -> {
            Goal goal = level.create("goal").add(new Goal());
            goal.kind = Goal.FALLS;
            goal.points = 3;
            for (int i = 0; i < 3; i++) goal.teams.add(new Goal.Team());
        });
        assertTrue(app.items.gathers() && texts.contains("Choose your team"), "" + texts);
        press(Pad.Button.L3);
        assertEquals(Set.of(), unreached(WAYS.length, way -> press(WAYS[way])));
        for (int team = 3; team > 0; team--) {
            to("Join " + team);
            press(Pad.Button.A);
            int now = team;
            until("team " + team, () -> app.stats().get("team") == now);
        }
        press(Pad.Button.B);
        assertTrue(texts.contains("Paused") && !texts.contains("Choose your team"), "" + texts);
        press(Pad.Button.B);
        frames(2);
        assertTrue(texts.contains("Choose your team"), "" + texts);
        to("Ready");
        press(Pad.Button.A);
        until("it begins", () -> !app.stats().containsKey("gather"));
        frames(2);
        assertFalse(app.windowed());
    }

    private void to(String name) {
        for (int i = 0; i < 40 && !chosen().endsWith(name); i++) press(i % 8 < 4 ? Pad.Button.UP : Pad.Button.RIGHT);
        for (int i = 0; i < 40 && !chosen().endsWith(name); i++) press(i % 8 < 5 ? Pad.Button.DOWN : Pad.Button.LEFT);
        assertTrue(chosen().endsWith(name), name + " is not reached, but " + chosen());
    }

    @Test
    void theTableOfEnchantments() throws Exception {
        level(level -> level.create("table").add(new Enchanter()).entity().transform.position.set(entrance(level)).add(0, 0, 1.5f));
        through("enchant", () -> {
            press(Pad.Button.X);
            assertTrue(app.items.isOpen(), texts.toString());
        });
    }

    @Test
    void aMatchIsPlayedWithIt() throws Exception {
        level(level -> {});
        assertTrue(app.usesPad() || !texts.isEmpty());
        press(Pad.Button.L3);
        assertTrue(texts.contains("RT  Use item") && texts.contains("A  Dodge"), texts.toString());
        // Half of the stick is a slow walk, and the server and the prediction agree.
        float[] far = new float[2];
        for (int i = 0; i < 2; i++) {
            float before = app.view().camera.target.x;
            pad.now.leftX = i == 0 ? 0.5f : 1;
            frames(20);
            pad.now.leftX = 0;
            frames(20);
            far[i] = app.view().camera.target.x - before;
            pad.now.leftX = -1;
            frames(i == 0 ? 8 : 20);
            pad.now.leftX = 0;
            frames(20);
        }
        assertTrue(far[0] > 0.3f && far[0] < far[1] * 0.65f, far[0] + " and " + far[1]);
        // The trigger attacks where the right stick points.
        sounds = "";
        pad.now.rightX = 1;
        pad.now.rightTrigger = 1;
        frames(10);
        pad.now.rightTrigger = 0;
        pad.now.rightX = 0;
        frames(2);
        assertFalse(sounds.isEmpty());
        // Whoever takes the keyboard sees its keys at once.
        app.key("key.w", false);
        frames(1);
        assertTrue(texts.contains("Click  Use item") && texts.contains("Space  Dodge"), texts.toString());
        // The names of the buttons are those of the gamepad.
        pad.now.style = Keys.Style.SHAPES;
        press(Pad.Button.L3);
        assertTrue(texts.contains("R2  Use item") && texts.contains("Cross  Dodge"), texts.toString());
    }

    @Test
    void whoPlaysAloneWaitsWhenItIsUnplugged() throws Exception {
        level(level -> {});
        pad.now.leftX = 1;
        frames(3);
        pad.there = false;
        frames(2);
        assertTrue(app.windowed(), "it is paused");
        assertTrue(texts.contains("The gamepad was disconnected"), texts.toString());
        assertEquals(0, app.input().axis("left", "right"));
        // Nothing happens in the dungeon meanwhile.
        int tick = app.session().client().latestTick();
        frames(60);
        assertEquals(tick, app.session().client().latestTick());
        assertTrue(texts.contains("The dungeon waits for you."), texts.toString());
        // And with it again it goes on.
        pad.now.leftX = 0;
        pad.there = true;
        frames(2);
        press(Pad.Button.START);
        assertFalse(app.windowed());
        frames(10);
        assertTrue(app.session().client().latestTick() > tick + 5);
        // Whoever has it there and plays with the keys does not notice.
        app.key("key.w", false);
        pad.there = false;
        frames(3);
        assertFalse(app.windowed());
    }

    @Test
    void aSliderAndABoxWithoutAMouse() {
        app.action("sounds");
        frames(1);
        press(Pad.Button.L3);
        while (!chosen().endsWith("slide:music")) press(Pad.Button.DOWN);
        press(Pad.Button.RIGHT);
        assertTrue(texts.contains("Music: 100%"));
        press(Pad.Button.A);
        for (int i = 0; i < 3; i++) press(Pad.Button.LEFT);
        assertTrue(texts.contains("Music: 85%"), texts.toString());
        assertEquals(0.85f, app.musicVolume(), 0.001f);
        press(Pad.Button.B);
        assertTrue(app.overlaid(), "it only lets the slider go");
        press(Pad.Button.B);
        assertFalse(app.overlaid());
        String[] written = {""};
        app.boxes((box, text) -> written[0] = box + "=" + text);
        app.action("coop");
        frames(1);
        for (int i = 0; i < 20 && !chosen().equals("box address"); i++) press(Pad.Button.UP);
        assertEquals("address", app.box());
        press(Pad.Button.A);
        assertTrue(app.typing.isOpen());
        press(Pad.Button.A);
        press(Pad.Button.START);
        assertFalse(app.typing.isOpen());
        assertEquals("box address".length() + "=".length(), written[0].length() - 1 + "box ".length(), written[0]);
    }

    /** An enemy that falls next to the level gives an improvement, and later the level sends {@code go}. */
    private void improving(Consumer<Scene> more) throws Exception {
        level(level -> {
            Goal goal = level.create("goal").add(new Goal());
            goal.experience = true;
            Foe foe = level.create("foe").add(new Foe());
            foe.health = 1000;
            foe.entity().transform.position.set(entrance(level)).add(0, 40, 60);
            Timer timer = level.create("timer").add(new Timer());
            timer.signal = "go";
            timer.every = 8;
            timer.times = 1;
            more.accept(level);
        });
        until("an improvement", () -> app.stats().getOrDefault("boons", 0f) > 0);
        app.action("improve");
        frames(1);
        assertTrue(app.heroes.improving());
    }

    @Test
    void aSceneIsSkippedWithTheImprovementsOpen() throws Exception {
        improving(level -> {
            Cutscene scene = level.create("scene").add(new Cutscene());
            scene.on = "go";
            Cutscene.Step text = new Cutscene.Step(Cutscene.Kind.TEXT, 0);
            text.text = "Listen";
            text.seconds = 60;
            scene.steps.add(text);
        });
        until("the scene", () -> app.stats().containsKey("scene"));
        frames(60);
        press(Pad.Button.X);
        frames(20);
        assertFalse(app.stats().containsKey("scene"));
    }

    @Test
    void theEndHasItsButtonsWithTheImprovementsOpen() throws Exception {
        improving(level -> level.all(Goal.class).getFirst().win = "go");
        until("the end", () -> app.stats().getOrDefault("won", 0f) > 0);
        frames(3);
        Focus.Spot leave = app.spots().stream().filter(spot -> spot.name().contains("Leave")).findFirst().orElseThrow();
        app.click(leave.middleX(), leave.middleY());
        frames(2);
        assertEquals(null, app.session());
    }

    @Test
    void aHeroWithOnlyTheSecondAbilitySeesIt() throws Exception {
        level(level -> {
            HeroKind kind = level.create("kind").add(new HeroKind());
            kind.first = "";
            kind.second = "blink";
        });
        app.key("key.w", false);
        frames(2);
        assertTrue(texts.contains("V"), texts.toString());
    }

    /** Neither the match nor what is seen of it, also in a scene, and nothing is heard. */
    @Test
    void aPauseAloneStopsEverything() throws Exception {
        level(level -> {
            Cutscene scene = level.create("scene").add(new Cutscene());
            scene.on = "go";
            Cutscene.Step text = new Cutscene.Step(Cutscene.Kind.TEXT, 0);
            text.text = "Listen";
            text.seconds = 60;
            scene.steps.add(text);
            Timer timer = level.create("timer").add(new Timer());
            timer.signal = "go";
            timer.every = 1;
            timer.times = 1;
        });
        until("the scene", () -> app.stats().containsKey("scene"));
        frames(30);
        press(Pad.Button.START);
        Map<String, Float> before = app.stats();
        float time = app.view().time(), scene = app.view().sceneTime();
        frames(2);
        sounds = "";
        frames(400);
        assertEquals(before, app.stats());
        assertEquals(time, app.view().time());
        assertEquals(scene, app.view().sceneTime(), 0.05f);
        assertEquals("", sounds);
        press(Pad.Button.START);
        frames(30);
        assertTrue(app.stats().get("sceneTime") > before.get("sceneTime") + 0.5f);
        assertTrue(app.stats().get("sceneTime") < before.get("sceneTime") + 3);
    }
}
