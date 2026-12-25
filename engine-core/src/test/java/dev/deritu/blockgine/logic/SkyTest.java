package dev.deritu.blockgine.logic;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.physics.Body;
import dev.deritu.blockgine.physics.PhysicsWorld;
import dev.deritu.blockgine.render.Heaven;
import dev.deritu.blockgine.render.LightRig;
import dev.deritu.blockgine.render.Pace;
import dev.deritu.blockgine.scene.BlockGrid;
import dev.deritu.blockgine.scene.BoxCollider;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.scene.SceneSerializer;
import dev.deritu.blockgine.script.ScriptException;
import dev.deritu.blockgine.script.Thing;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/** The hour and the weather of a level, on the server and as a computer shows them. */
class SkyTest {
    private static final float TICK = 1 / 30f;

    private static final class Play implements LevelLogic.Host, ScriptWorld {
        final Body player = new Body(0.8f, 1.8f);
        final List<String> signals = new ArrayList<>(), failures = new ArrayList<>(), shown = new ArrayList<>();
        final List<float[]> bolts = new ArrayList<>();
        final LevelLogic logic;

        Play(Scene scene) {
            player.manual = true;
            player.position.set(100, 3, -50);
            logic = new LevelLogic(scene, new PhysicsWorld(), this);
        }

        Play run(float seconds) {
            for (int i = 0; i < Math.round(seconds / TICK); i++) logic.tick(TICK, List.of(player));
            return this;
        }

        EntityState sky() {
            return logic.states().stream().filter(state -> state.type().equals(SkyClock.TYPE)).findFirst().orElse(null);
        }

        public void hurt(Body body, float damage) {}

        public void message(Entity entity) {}

        public void signal(String name) {
            signals.add(name);
        }

        public void happened(String name, Entity entity) {}

        public void lightning(float x, float y, float z) {
            bolts.add(new float[] {x, y, z});
        }

        public ScriptWorld scripts() {
            return this;
        }

        public List<Thing> players() {
            return List.of();
        }

        public Body body(Thing thing) {
            return null;
        }

        public float health(Thing thing) {
            return 0;
        }

        public boolean hurt(Thing thing, float amount) {
            return false;
        }

        public boolean heal(Thing thing, float amount) {
            return false;
        }

        public void show(String text, float seconds) {
            shown.add(text);
        }

        public void sound(String name, Vector3f at) {}

        public void particles(String name, Vector3f at, int count) {}

        public void failed(Entity entity, ScriptException why) {
            failures.add(why.getMessage());
        }
    }

    private final Scene scene = new Scene();
    private final Sky sky = scene.create("sky").add(new Sky());

    private SkyChange change(String on) {
        SkyChange change = scene.create(on).add(new SkyChange());
        change.on = on;
        return change;
    }

    private void timer(String signal, float seconds) {
        Timer timer = scene.create(signal).add(new Timer());
        timer.signal = signal;
        timer.every = seconds;
        timer.times = 1;
    }

    @Test
    void aDayGoesByAndSaysWhenTheSunComesAndGoes() {
        sky.hour = 5;
        sky.dayMinutes = 1;
        sky.dawn = "wake";
        sky.dusk = "lamps";
        Play play = new Play(scene).run(2);
        assertFalse(play.signals.contains("wake"));
        play.run(1);
        assertTrue(play.signals.contains("wake"));
        assertFalse(play.signals.contains("lamps"));
        assertEquals(6.2f, play.sky().x(), 0.02f);
        play.run(120);
        assertEquals(3, play.signals.stream().filter("wake"::equals).count());
        assertEquals(2, play.signals.stream().filter("lamps"::equals).count());
        assertEquals(54.2f, play.sky().x(), 0.1f, "the day counts, for the moon");
    }

    @Test
    void anHourThatIsFixedStaysAndALevelWithoutASkyHasNone() {
        sky.hour = 17.5f;
        assertEquals(17.5f, new Play(scene).run(30).sky().x());
        assertNull(new Play(new Scene()).run(1).sky());
    }

    @Test
    void aSignalChangesHourAndWeatherLittleByLittle() {
        sky.hour = 17;
        sky.dusk = "dark";
        timer("now", 1);
        SkyChange change = change("now");
        change.weather = "storm";
        change.toHour = 20;
        change.seconds = 10;
        Play play = new Play(scene).run(6);
        EntityState half = play.sky();
        assertEquals(18.5f, half.x(), 0.1f);
        assertEquals(0.5f, half.y(), 0.03f);
        assertTrue(play.signals.contains("dark"));
        assertTrue(play.bolts.isEmpty(), "no lightning before there is a storm");
        play.run(5.2f);
        assertEquals(20, play.sky().x(), 0.01f);
        assertEquals(1, play.sky().health());
        assertEquals("storm", play.sky().animation());
        play.run(40);
        assertEquals(20, play.sky().x(), 0.01f, "it stops there");
        assertTrue(play.bolts.size() >= 2 && play.bolts.size() < 10, "" + play.bolts.size());
        for (float[] bolt : play.bolts) {
            double away = Math.hypot(bolt[0] - 100, bolt[2] + 50);
            assertTrue(away >= 11.9 && away <= 36.1, "" + away);
            assertEquals(3, bolt[1]);
        }
    }

    @Test
    void timeOnlyGoesForward() {
        sky.hour = 20;
        sky.dawn = "day";
        timer("now", 0.1f);
        change("now").toHour = 7;
        Play play = new Play(scene).run(11);
        assertEquals(31, play.sky().x(), 0.02f);
        assertTrue(play.signals.contains("day"));
    }

    @Test
    void halfAChangeIsSaved() {
        sky.hour = 8;
        timer("now", 0.1f);
        SkyChange change = change("now");
        change.weather = "snow";
        change.toHour = 12;
        Play whole = new Play(scene).run(4);
        Gson gson = new Gson();
        String saved = gson.toJson(whole.logic.save());
        Play again = new Play(new SceneSerializer().read(new SceneSerializer().write(scene)));
        again.logic.restore(gson.fromJson(saved, LevelLogic.State.class));
        assertEquals(whole.sky(), again.sky());
        assertTrue(again.sky().z() > 0.3f && again.sky().z() < 0.5f);
        assertEquals(whole.run(3).sky(), again.run(3).sky());
        // One of an older version knows nothing of it.
        JsonObject old = gson.fromJson(saved, JsonObject.class);
        old.remove("sky");
        Play older = new Play(scene);
        older.logic.restore(gson.fromJson(old, LevelLogic.State.class));
        assertEquals(8, older.sky().x());
        // And one that somebody wrote gives no strange numbers.
        for (String text : List.of("{\"hour\":1e308,\"rain\":77,\"snow\":-3,\"ahead\":1e300,\"softly\":-5,\"weather\":\"frogs\"}", "{\"hour\":-5}", "{}")) {
            JsonObject bad = gson.fromJson(saved, JsonObject.class);
            bad.add("sky", gson.fromJson(text, JsonObject.class));
            Play strange = new Play(scene);
            strange.logic.restore(gson.fromJson(bad, LevelLogic.State.class));
            EntityState state = strange.run(2).sky();
            assertTrue(state.x() >= 0 && state.x() <= SkyClock.AROUND + 30, "" + state);
            assertTrue(state.y() >= 0 && state.y() <= 1 && state.z() >= 0 && state.z() <= 1, "" + state);
        }
    }

    @Test
    void scriptsReadAndChangeIt() {
        sky.hour = 9;
        Script script = scene.create("script").add(new Script());
        script.text = "on start\nshow(hour())\nshow(weather())\nsetweather(\"rain\", 0)\nsethour(15, 2)\nwait 3\nshow(hour())\nshow(weather())\nsetweather(\"frogs\")\nend";
        Play play = new Play(scene).run(4);
        assertEquals(List.of("9", "clear", "15", "rain"), play.shown, () -> "" + play.failures);
        assertEquals(1, play.failures.size());
        assertTrue(play.failures.getFirst().contains("clear, rain, storm, snow"), play.failures.getFirst());
        Scene none = new Scene();
        none.create("script").add(new Script()).text = "on start\nsethour(3)\nend";
        assertEquals(1, new Play(none).run(1).failures.size());
    }

    @Test
    void renamedSignalsAndFiles() {
        sky.dawn = "a, b";
        sky.dusk = "c";
        assertEquals(List.of("a", "b", "c"), sky.sends());
        sky.rename(Map.of("b", "x"));
        SkyChange change = change("x");
        change.rename(Map.of("x", "y"));
        assertEquals("y", change.on);
        assertTrue(sky.dawn.contains("x"));
        Scene read = new SceneSerializer().read(new SceneSerializer().write(scene));
        assertEquals(sky.dawn, Sky.of(read).dawn);
        assertEquals("y", read.all(SkyChange.class).getFirst().on);
    }

    @Test
    void roofsStopTheRain() {
        BlockGrid grid = scene.create("hut").add(new BlockGrid());
        for (int x = 0; x < 4; x++) for (int z = 0; z < 4; z++) {
            grid.set(x, 0, z, "minecraft:stone");
            if (x < 2) grid.set(x, 5, z, "minecraft:oak_planks");
        }
        grid.set(3, 1, 3, "minecraft:poppy");
        Entity floor = scene.create("floor");
        floor.transform.position.set(20.5f, 0, 0.5f);
        floor.add(new BoxCollider(3, 2, 3));
        Roofs roofs = new Roofs(scene);
        assertEquals(6, roofs.at(0.5f, 0.5f), 0.01f);
        assertEquals(1, roofs.at(2.5f, 2.5f), 0.01f);
        assertEquals(1, roofs.at(3.5f, 3.5f), 0.01f, "rain falls through a flower");
        assertTrue(roofs.at(20.5f, 0.5f) > 0);
        assertEquals(Roofs.NONE, roofs.at(10.5f, 0.5f));
        assertEquals(Roofs.NONE, roofs.at(-900, 0));
        // As the shader reads it.
        int pixel = roofs.pixels()[(0 - roofs.z) * roofs.size - roofs.x];
        assertEquals(6, ((pixel >> 16 & 255) * 256 + (pixel >> 8 & 255)) / 64f - 512, 0.02f);
    }

    @Test
    void aRoofThatMovesOpens() {
        Entity roof = scene.create("roof");
        roof.transform.position.set(2, 4, 2);
        roof.add(new BoxCollider(4, 1, 4));
        Mover mover = roof.add(new Mover());
        mover.on = "open";
        mover.moveX = 6;
        mover.seconds = 1;
        timer("open", 1);
        Play play = new Play(scene).run(0.5f);
        Roofs roofs = new Roofs(scene);
        float closed = roofs.at(1.5f, 2.5f);
        assertTrue(closed > 3);
        play.run(3);
        Map<Integer, EntityState> states = new java.util.HashMap<>();
        for (EntityState state : play.logic.states()) states.put(state.id(), state);
        int before = roofs.version();
        roofs.follow(states);
        assertEquals(Roofs.NONE, roofs.at(1.5f, 2.5f));
        assertEquals(closed, roofs.at(7.5f, 2.5f), 0.01f);
        assertNotEquals(before, roofs.version());
        roofs.follow(states);
        assertEquals(before + 1, roofs.version(), "nothing moved since");
    }

    private static LightRig rig() {
        LightRig rig = new LightRig();
        rig.sunColor.set(0.2f, 0.25f, 0.4f);
        rig.skyColor.set(0.1f, 0.12f, 0.2f);
        rig.groundColor.set(0.05f, 0.05f, 0.08f);
        rig.fogColor.set(0.02f, 0.02f, 0.05f);
        return rig;
    }

    private static float light(LightRig rig) {
        return rig.skyColor.x + rig.skyColor.y + rig.skyColor.z + rig.sunColor.x + rig.sunColor.y + rig.sunColor.z;
    }

    @Test
    void theLightFollowsTheHourWithoutJumps() {
        Heaven heaven = new Heaven(sky);
        LightRig before = null;
        float noon = 0, midnight = 0;
        for (int step = 0; step <= 24 * 60; step++) {
            heaven.hour = step / 60.0;
            LightRig rig = rig();
            heaven.light(rig);
            assertTrue(rig.sunDirection.y < -0.2f, "shadows have an end at " + heaven.hour);
            for (Vector3f color : List.of(rig.sunColor, rig.skyColor, rig.groundColor, rig.fogColor, heaven.zenith)) assertTrue(color.x >= 0 && color.y >= 0 && color.z >= 0 && color.isFinite(), heaven.hour + " " + color);
            if (before != null) {
                assertTrue(before.sunColor.distance(rig.sunColor) < 0.05f && before.skyColor.distance(rig.skyColor) < 0.03f && before.fogColor.distance(rig.fogColor) < 0.05f, "it jumps at " + heaven.hour);
                // The other light only takes over while there is none.
                if (before.sunDirection.distance(rig.sunDirection) > 0.2f) assertTrue(rig.sunColor.length() < 0.02f, "shadows jump at " + heaven.hour);
            }
            before = rig;
            if (step == 720) noon = light(rig);
            if (step == 0) midnight = light(rig);
        }
        assertTrue(noon > midnight * 2, noon + " " + midnight);
        LightRig same = rig();
        heaven.hour = 0;
        heaven.light(same);
        assertEquals(rig().skyColor, same.skyColor, "at midnight a level has the light of its night");
        heaven.hour = 12;
        assertEquals(0, heaven.night());
        heaven.hour = 23;
        assertEquals(1, heaven.night());
    }

    @Test
    void aFlashObeysTheComfortOfThePlayer() {
        Heaven heaven = new Heaven(sky);
        Downpour downpour = new Downpour(heaven);
        List<String> heard = new ArrayList<>();
        downpour.strike(20, 0, 0);
        assertEquals(1, heaven.flash());
        heaven.flashes = 0;
        assertEquals(0, heaven.flash());
        LightRig dark = rig();
        int lamps = dark.points.size();
        downpour.light(dark);
        assertEquals(lamps, dark.points.size());
        for (int i = 0; i < 60; i++) downpour.update(1 / 30f, new Vector3f(), 100, null, (sound, volume, pitch, x, z) -> heard.add(sound));
        assertEquals(List.of(Downpour.STRIKE, Downpour.THUNDER), heard, "it is still heard");
        assertEquals(0, downpour.bolts());
        downpour.strike(Float.NaN, 0, 0);
        for (int i = 0; i < 100; i++) downpour.strike(i, 0, 0);
        assertTrue(downpour.bolts() <= 8);
    }

    @Test
    void aSlowComputerDrawsLessRain() {
        Pace pace = new Pace(true);
        int all = pace.sheets();
        for (int i = 0; i < 300; i++) pace.frame(0.1f, false);
        assertEquals(all, pace.sheets(), "nothing falls");
        for (int i = 0; i < 300; i++) pace.frame(0.05f, true);
        assertTrue(pace.sheets() < all && !pace.shadows());
        // It comes back, but does not go up and down for ever.
        int ups = 0;
        for (int round = 0; round < 10; round++) {
            for (int i = 0; i < 60 * 70; i++) pace.frame(1 / 60f, true);
            if (pace.sheets() == all) ups++;
            for (int i = 0; i < 300; i++) pace.frame(0.05f, true);
        }
        assertTrue(ups < 3, "" + ups);
        assertTrue(new Pace(false).sheets() < all);
    }
}
