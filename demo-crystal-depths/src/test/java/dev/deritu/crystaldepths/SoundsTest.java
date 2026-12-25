package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.audio.AudioOutput;
import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.core.SaveStore;
import dev.deritu.blockgine.logic.Mover;
import dev.deritu.blockgine.logic.SoundEmitter;
import dev.deritu.blockgine.logic.Trigger;
import dev.deritu.blockgine.logic.Liquid;
import dev.deritu.blockgine.logic.Push;
import dev.deritu.blockgine.logic.Pushable;
import dev.deritu.blockgine.logic.PushedBox;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.scene.BlockGrid;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.ModelRenderer;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.ui.UiPainter;
import dev.deritu.blockgine.ui.UiView;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Which sound is asked for in each case. What it sounds like is a matter of Minecraft. */
class SoundsTest {
    private record Heard(String name, float volume, float pan) {}

    /** Writes down what it is asked for. */
    private static final class Recorder implements AudioOutput {
        final List<Heard> heard = new ArrayList<>();
        int stops;

        @Override
        public void play(String sound, float volume, float pitch, float pan) {
            heard.add(new Heard(sound, volume, pan));
        }

        @Override
        public void stop() {
            stops++;
        }

        /** The names since the last time, without what is heard while nothing happens. */
        List<String> names() {
            List<String> names = heard.stream().map(Heard::name).filter(name -> !List.of("cave", "crackle", "soul fire", "souls", "chime").contains(name)).toList();
            heard.clear();
            return names;
        }
    }

    private static final float FRAME = 1 / 60f;
    private final AssetDatabase assets = DepthsAssets.open();
    private final Recorder audio = new Recorder();
    private final Map<Integer, EntityState> states = new HashMap<>();
    private Scene scene = new Scene();
    private DepthsView view;

    @BeforeEach
    void open() {
        view = new DepthsView(assets, scene, audio);
    }

    private Entity model(String name, float x, float y, float z) {
        Entity entity = scene.create(name);
        entity.transform.position.set(x, y, z);
        entity.add(new ModelRenderer("crystal-depths:models/" + name + ".blocks"));
        return entity;
    }

    private static int number(String id) {
        return id == null ? 0 : Goods.of(id).number;
    }

    private static String hero(String held) {
        return new Look(number(held), 0, 0, 0, 0, 0).type();
    }

    private void state(int id, String type, String animation, float x, float y, float fall) {
        states.put(id, new EntityState(id, type, x, y, 5, 0, fall, animation, 0, 1));
    }

    private List<String> run(float seconds) {
        for (int i = 0; i < Math.round(seconds / FRAME); i++) view.update(states, 1, FRAME);
        return audio.names();
    }

    private List<String> event(String name, int entity, float amount) {
        view.event(new GameEvent(name, entity, 5, 0, 5, amount));
        return audio.names();
    }

    private void holds(String item, String animation) {
        state(1, hero(item), animation, 5, 0, 0);
        run(FRAME);
    }

    /** A pool of three metres from x 2 to 8, with a wind, a pad and a box. */
    private void pool() {
        scene = new Scene();
        Liquid water = new Liquid();
        water.width = water.depth = 6;
        water.height = 3;
        Entity pool = scene.create("pool");
        pool.transform.position.set(5, -3, 5);
        pool.add(water);
        Push pad = new Push();
        pad.pad = true;
        pad.pushY = 12;
        Entity jumps = scene.create("pad");
        jumps.transform.position.set(12, 0, 5);
        jumps.add(pad);
        Push wind = new Push();
        wind.pushX = 3;
        Entity blows = scene.create("wind");
        blows.transform.position.set(-4, 0, 5);
        blows.add(wind);
        Entity box = scene.create("box");
        box.transform.position.set(15, 0, 5);
        box.add(new Pushable());
        view = new DepthsView(assets, scene, audio);
    }

    @Test
    void theWaterIsHeard() {
        pool();
        state(1, hero(null), "run", -8, 0, 0);
        run(0.1f);
        float before = view.waters.sunk;
        state(1, hero(null), "run", 5, -1, -9);
        assertTrue(run(FRAME).contains("plunge"));
        // It swims two metres with the head under the surface.
        List<String> heard = new ArrayList<>();
        for (int i = 0; i < 120; i++) {
            state(1, hero(null), "run", 5 + i / 60f, -2.5f, 0);
            heard.addAll(run(FRAME));
        }
        assertTrue(heard.contains("swim"), heard.toString());
        assertTrue(heard.stream().noneMatch(name -> name.startsWith("step/") || name.startsWith("land/")), heard.toString());
        assertEquals(0, before);
        assertEquals(1, view.waters.sunk, "all of it is seen through water");
        assertTrue(view.particles.count() > 0);
        state(1, hero(null), "idle", 5, 0, 0);
        run(1);
        assertEquals(0, view.waters.sunk);
        // What is thrown into it splashes too.
        state(8, Look.DROP + number("stick"), "idle", 5, 1, -4);
        run(FRAME);
        state(8, Look.DROP + number("stick"), "idle", 5, -0.5f, -4);
        assertTrue(run(FRAME).contains("splash in"));
    }

    @Test
    void padsWindsAndBoxesAreHeard() {
        pool();
        state(1, hero(null), "idle", 10, 0, 0);
        state(PushedBox.FIRST_ID, PushedBox.TYPE, "idle", 15, 0, 0);
        run(0.1f);
        state(1, hero(null), "idle", 12, 0, 0);
        assertEquals(1, run(0.5f).stream().filter(name -> name.equals("pad")).count());
        List<String> heard = new ArrayList<>();
        for (int i = 0; i < 90; i++) {
            state(PushedBox.FIRST_ID, PushedBox.TYPE, "idle", 15 + i / 45f, 0, 0);
            heard.addAll(run(FRAME));
        }
        assertEquals(2, heard.stream().filter(name -> name.startsWith("step/")).count(), heard.toString());
        heard.clear();
        state(1, hero(null), "idle", -4, 0, 0);
        for (int i = 0; i < 300; i++) heard.addAll(run(FRAME));
        assertTrue(heard.contains("wind"), heard.toString());
        assertTrue(view.particles.count() > 2, "the wind is seen");
    }

    @Test
    void eachWeaponHasItsOwn() {
        String[][] weapons = {{null, "fist", "hit"}, {"diamond_sword", "sweep", "hit"}, {"iron_axe", "swing", "hit"}, {"mace", "mace", "mace hit"}, {"iron_spear", "spear", "spear hit"}, {"wooden_spear", "wooden spear", "wooden spear hit"}};
        for (String[] weapon : weapons) {
            holds(weapon[0], "attack");
            assertEquals(List.of(weapon[1]), event("swing", 1, 0));
            assertEquals(List.of(weapon[2]), event("hit", 9, 10));
        }
        holds("diamond_sword", "finisher");
        assertEquals(List.of("crit"), event("hit", 9, 10));
        holds("mace", "finisher");
        assertEquals(List.of("mace crush"), event("hit", 9, 10));
        holds("mace", "idle");
        assertEquals(List.of("burn"), event("hit", 9, 10), "nobody is hitting");
    }

    @Test
    void whatFliesSoundsLikeWhatItIs() {
        holds("bow", "idle");
        assertEquals(List.of("shoot"), event("shoot", 1, number("arrow")));
        assertEquals(List.of("throw/ender_pearl"), event("throw", 1, number("ender_pearl")));
        assertEquals(List.of("throw/glass"), event("throw", 1, number("glass")));
        assertEquals(List.of("fuse"), event("throw", 1, number("tnt")));
        String[][] thrown = {{"arrow", "land", "fizzle", "land"}, {"trident", "trident hit", "fizzle", "trident land"}, {"glass", "hit/glass", "fizzle", "break/glass"}, {"snowball", "knock", "fizzle", null},
                {"tnt", null, "burst", "burst"}, {"splash_potion", null, "burst", "shatter"}, {"wind_charge", null, "burst", "gust"}, {"firework_rocket", null, "burst", "firework"}, {"anvil", null, "burst", "anvil"}};
        for (String[] item : thrown) {
            state(7, Look.THROWN + number(item[0]), "idle", 5, 1, 0);
            run(FRAME);
            // The enemy is touched in the same moment in which the thing goes away.
            assertEquals(item[1] == null ? List.of() : List.of(item[1]), event("hit", 9, 10), item[0]);
            assertEquals(item[3] == null ? List.of() : List.of(item[3]), event(item[2], 7, 3), item[0]);
        }
    }

    @Test
    void aCrossbowIsLoadedOnlyInTheHand() {
        holds("crossbow", "shoot");
        assertEquals(List.of("crossbow"), event("shoot", 1, number("arrow")));
        assertEquals(List.of("load", "loading", "loaded"), run(1.3f));
        event("shoot", 1, number("arrow"));
        assertEquals(List.of("load"), run(0.6f));
        holds("bread", "idle");
        assertEquals(List.of(), run(1));
    }

    @Test
    void aMealEndsWithABurp() {
        holds("bread", "eat");
        assertEquals(List.of("eat/bread"), event("eat", 1, 20));
        assertEquals(List.of("eat/bread", "eat/bread", "burp"), run(1));
        // One of the belt, with the bread still in the hand.
        assertEquals(List.of("drink"), event("drink", 1, 40));
        assertEquals(List.of("drink", "drink"), run(1));
    }

    @Test
    void clothesAreHeardOnceWhenTheyArePutOn() {
        states.put(1, new EntityState(1, new Look(0, number("iron_helmet"), 0, 0, 0, 0).type(), 5, 0, 5, 0, 0, "idle", 0, 1));
        assertEquals(List.of(), run(0.1f), "it came with it");
        states.put(1, new EntityState(1, new Look(0, number("iron_helmet"), number("diamond_chestplate"), 0, 0, number("shield")).type(), 5, 0, 5, 0, 0, "idle", 0, 1));
        assertEquals(List.of("equip/diamond_chestplate", "equip/shield"), run(0.1f));
        assertEquals(List.of(), event("wear", 1, number("diamond_chestplate")));
        states.put(1, new EntityState(1, hero(null), 5, 0, 5, 0, 0, "idle", 0, 1));
        assertEquals(List.of(), run(0.1f));
    }

    @Test
    void stepsGoWithTheLegsAndTheFloor() {
        model("floor_tile_dark", 5, -0.05f, 5);
        model("platform", 15, 1, 5);
        open();
        state(1, hero(null), "run", 5, 0, 0);
        List<String> steps = run(3);
        assertEquals(10, steps.size(), "two in each turn of 0.6 seconds");
        String block = steps.getFirst();
        assertTrue(block.matches("step/.*(deepslate|blackstone).*"), block);
        // The first one is when the feet are furthest apart.
        states.clear();
        run(FRAME);
        state(1, hero(null), "run", 5, 0, 0);
        assertEquals(List.of(), run(0.12f));
        assertEquals(1, run(0.08f).size());
        state(1, hero(null), "idle", 5, 0, 0);
        assertEquals(List.of(), run(2));
        state(1, hero(null), "run", 15, 1.3f, 0);
        assertTrue(run(0.6f).getFirst().endsWith("_slab"));
        state(1, hero(null), "run", 50, 0, 0);
        assertEquals("step/stone", run(0.6f).getFirst(), "where the floor does not say what it is");
    }

    @Test
    void stepsOnAGridOfBlocks() {
        BlockGrid grid = new BlockGrid();
        var entity = scene.create("grid");
        entity.transform.position.set(10, 1, 4.5f);
        entity.add(grid);
        for (int x = 0; x < 4; x++) grid.set(x, 0, 0, "minecraft:oak_planks");
        grid.set(1, 1, 0, "minecraft:white_carpet");
        grid.set(2, 1, 0, "minecraft:poppy");
        grid.set(3, 1, 0, "minecraft:stone_stairs[facing=east]");
        open();
        String[] heard = {"oak_planks", "white_carpet", "oak_planks", "stone_stairs"};
        for (int x = 0; x < heard.length; x++) {
            state(1, hero(null), "run", 10.5f + x, x == 3 ? 2.5f : 2, 0);
            assertEquals("step/" + heard[x], run(0.6f).getFirst());
        }
    }

    @Test
    void whoeverFallsIsHeardOnTheFloor() {
        for (float high : new float[] {0.3f, 1.5f, 5}) {
            state(1, hero(null), "idle", 5, high, 0);
            run(FRAME);
            for (float y = high; y > 0; y -= 0.1f) {
                state(1, hero(null), "idle", 5, y, -6);
                run(FRAME);
            }
            state(1, hero(null), "idle", 5, 0, 0);
            assertEquals(high < 1 ? List.of() : high < 3 ? List.of("land/stone") : List.of("land/stone", "small fall"), run(0.1f));
        }
    }

    @Test
    void thingsOfTheLevelSoundLikeTheirBlocks() {
        Entity button = model("button", 5, 0, 5), gate = model("wall_gated", 5, 0, 5), platform = model("platform", 5, 0, 5), zone = scene.create("zone");
        button.add(new Trigger());
        for (Entity entity : List.of(button, gate, platform)) entity.add(new Mover());
        open();
        assertEquals(List.of("press/light_weighted_pressure_plate"), event("trigger", button.id(), 0));
        assertEquals(List.of(), event("mover", button.id(), 0));
        assertEquals(List.of("trigger"), event("trigger", zone.id(), 0));
        assertEquals(List.of("bars"), event("mover", gate.id(), 0));
        assertEquals(List.of("mover"), event("mover", platform.id(), 0));
        assertEquals(List.of("open/dark_oak_door"), event("door", 99, 0));
        assertEquals(List.of("break/barrel"), event("smash", 99, 0));
        assertEquals(List.of("open/chest"), event("chest", 99, 0));
    }

    @Test
    void theHeartIsHeardWhenThereIsLittleLifeLeft() {
        for (float health : new float[] {1, 0.26f, 0.2f, 0}) {
            states.put(1, new EntityState(1, hero(null), 5, 0, 5, 0, 0, "idle", 0, health));
            assertEquals(health == 0.2f ? 3 : 0, run(3).size());
        }
    }

    @Test
    void whatIsFarIsSoftAndToItsSide() {
        state(1, hero(null), "idle", 5, 0, 0);
        run(2);
        for (float x : new float[] {6, 20, 60}) view.event(new GameEvent("sell", 1, x, 0, 5, 1));
        assertEquals(2, audio.heard.size(), "one is too far");
        assertEquals(1, audio.heard.getFirst().volume);
        assertTrue(audio.heard.get(1).volume < 0.8f && audio.heard.get(1).pan > 0.9f);
    }

    @Test
    void torchesAndCrystalsAreHeardNearAndNeverPileUp() {
        scene = Level.build();
        open();
        state(1, hero(null), "idle", 6, 0, 0);
        for (int i = 0; i < 60 * 300; i++) view.update(states, 1, FRAME);
        long cracks = audio.heard.stream().filter(heard -> heard.name.equals("crackle")).count(), caves = audio.heard.stream().filter(heard -> heard.name.equals("cave")).count();
        assertTrue(cracks > 70 && cracks < 210, cracks + " cracks in five minutes");
        assertTrue(caves >= 2 && caves <= 5, caves + " caves");
        assertTrue(audio.heard.stream().noneMatch(heard -> heard.name.startsWith("soul")));
        audio.heard.clear();
        states.clear();
        state(1, hero(null), "idle", 104, 0, 0);
        for (int i = 0; i < 60 * 60; i++) view.update(states, 1, FRAME);
        assertTrue(audio.heard.stream().anyMatch(heard -> heard.name.equals("soul fire")));
        assertTrue(audio.heard.stream().anyMatch(heard -> heard.name.equals("chime")));
    }

    // ---- The interface ----

    /** Where each text is on screen. */
    private static final class Texts implements UiPainter {
        final Map<String, float[]> places = new HashMap<>();

        public void rect(float x, float y, float w, float h, float radius, int color) {}

        public void ellipse(float x, float y, float w, float h, int color) {}

        public void text(String text, float x, float y, float w, float h, float size, int color, boolean bold, int align, int valign) {
            places.put(text, new float[] {x + w / 2, y + h / 2});
        }

        public void lines(List<Line> lines, float x, float y, float w, float h) {}

        public void image(String image, float x, float y, float w, float h, int tint) {}
    }

    private DepthsApp app(Path folder) {
        DepthsApp app = new DepthsApp(assets, audio, folder, "Ana", "en_us", () -> {});
        app.frame(FRAME, 1280, 720);
        return app;
    }

    private static void press(DepthsApp app, String button) {
        UiView.Rect box = app.menu().box(button);
        assertTrue(app.click(box.x() + box.width() / 2, box.y() + box.height() / 2));
    }

    @Test
    void theMusicFollowsTheScreenAndLeavingIsSilent(@TempDir Path folder) {
        try (DepthsApp app = app(folder)) {
            assertEquals("minecraft:music.menu", app.music());
            press(app, "New game");
            press(app, "New begin");
            assertEquals(List.of("click"), audio.names().subList(0, 1));
            for (int i = 0; i < 10; i++) app.frame(0.05f, 1280, 720);
            assertEquals("minecraft:music.overworld.dripstone_caves", app.music());
            assertEquals(0, audio.stops);
            app.action("leave");
            assertEquals(1, audio.stops);
            app.action("editor");
            assertEquals("minecraft:music.creative", app.music());
        }
        assertEquals(2, audio.stops, "closing the engine is silent too");
    }

    @Test
    void aFightWithTheGolemHasItsMusic(@TempDir Path folder) {
        Progress progress = new Progress();
        progress.room = 4;
        SaveStore saves = new SaveStore(folder.resolve("saves"));
        saves.save("progress", progress);
        try (DepthsApp app = app(folder)) {
            app.action("continue");
            app.autoplay();
            boolean fight = false;
            for (int i = 0; i < 60 * 30 && !fight; i++) {
                app.frame(FRAME, 1280, 720);
                fight = app.music().equals("minecraft:music.dragon");
                assertEquals(fight, app.stats().getOrDefault("boss", -1f) > 0);
            }
            assertTrue(fight);
        }
    }

    /** A box that falls into the water is heard as what falls from there, and one that floats does not swim. */
    @Test
    void aBoxFallsIntoTheWaterAndFloats() {
        scene = new Scene();
        Liquid lake = scene.create("lake").add(new Liquid());
        lake.width = lake.depth = 30;
        scene.create("box").add(new Pushable());
        open();
        List<String> falling = new ArrayList<>();
        for (float y = 6; y > 1.5f; y -= 0.15f) {
            box(0.5f, y, -9);
            falling.addAll(run(FRAME));
        }
        assertTrue(falling.contains("plunge"), "" + falling);
        List<String> floating = new ArrayList<>();
        for (int i = 0; i < 240; i++) {
            box(0.5f + 0.001f * i, 1.3f, 0);
            floating.addAll(run(FRAME));
        }
        assertFalse(floating.contains("swim"), "" + floating);
    }

    private void box(float x, float y, float fall) {
        states.put(PushedBox.FIRST_ID, new EntityState(PushedBox.FIRST_ID, PushedBox.TYPE, x, y, 1, 0, fall, "idle", 0, 1));
    }

    @Test
    void oneClickForEachPress(@TempDir Path folder) {
        try (DepthsApp app = app(folder)) {
            app.click(2, 2);
            assertEquals(List.of(), audio.names(), "there is nothing there");
            app.action("collection");
            app.frame(FRAME, 1280, 720);
            app.drawInterface(new Texts());
            Map<String, String> expected = Map.of("WEAPON", "click", "item 5", "", "Scroller", "");
            for (Board.Hot hot : app.items.hots()) {
                String sound = expected.get(hot.label());
                if (sound == null) continue;
                audio.names();
                app.click(hot.area().x() + 3, hot.area().y() + 3);
                assertEquals(sound.isEmpty() ? List.of() : List.of(sound), audio.names(), hot.label());
            }
        }
    }

    @Test
    void theVolumeOfTheGameCountsForAll(@TempDir Path folder) {
        try (DepthsApp app = app(folder)) {
            assertEquals(1, app.volume());
            for (float volume : new float[] {0.75f, 0.5f, 0.25f, 0}) {
                app.action("options");
                app.frame(FRAME, 1280, 720);
                app.drawInterface(new Texts());
                UiView.Rect slider = app.menu().box("Sound");
                audio.heard.clear();
                app.click(slider.x() + 1, slider.y() + 5);
                app.pointer(slider.x() + 4 + (slider.width() - 8) * volume, slider.y() + 5);
                app.released();
                app.pointer(0, 0);
                assertEquals(volume, app.volume());
                app.action("options back");
                audio.heard.clear();
                press(app, "Collection");
                assertEquals(volume == 0 ? List.of() : List.of(new Heard("click", volume, 0)), audio.heard);
                app.back();
            }
        }
    }

    @Test
    void theEditorClicksAndKnowsTheSounds(@TempDir Path folder) {
        try (DepthsApp app = app(folder)) {
            app.soundNames(() -> List.of("minecraft:block.bell.use"));
            app.action("editor");
            app.frame(FRAME, 1280, 720);
            Texts texts = new Texts();
            app.drawInterface(texts);
            for (String button : List.of("Solids off", "Search")) {
                var at = app.editor().find(button);
                app.editor().pointer(at.x, at.y);
                audio.names();
                app.editor().press(0, false);
                assertEquals(button.equals("Search") ? List.of() : List.of("click"), audio.names());
            }
        }
        DepthsEditor editor = new DepthsEditor(folder, null, new Language(), open -> {}, level -> {}, () -> {});
        Scene level = Level.blank(3);
        SoundEmitter bell = level.create("bell").add(new SoundEmitter());
        bell.sound = "minecraft:block.bell.usse";
        assertEquals(List.of(), editor.problems(level), "without Minecraft nobody knows");
        editor.sounds = List.of("minecraft:block.bell.use");
        assertEquals("There is no sound called {0}", editor.problems(level).getFirst().text());
        assertSame(bell.entity(), editor.problems(level).getFirst().entity());
        for (String name : List.of("minecraft:block.bell.use", "coin")) {
            assertTrue(editor.choices(bell.entity(), bell, "sound").contains(name));
            bell.sound = name;
            assertEquals(List.of(), editor.problems(level));
        }
        bell.sound = "coinn";
        assertEquals(1, editor.problems(level).size());
    }
}
