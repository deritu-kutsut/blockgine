package dev.deritu.blockgine;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import dev.deritu.blockgine.logic.*;
import dev.deritu.blockgine.logic.Cutscene.Ease;
import dev.deritu.blockgine.logic.Cutscene.Kind;
import dev.deritu.blockgine.logic.Cutscene.Step;
import dev.deritu.blockgine.physics.Body;
import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.physics.PhysicsWorld;
import dev.deritu.blockgine.render.Camera;
import dev.deritu.blockgine.scene.BoxCollider;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.scene.SceneSerializer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

class CutsceneTest {
    private static final float TICK = 1 / 30f;

    private final Scene scene = new Scene();
    private final Body player = new Body(0.8f, 1.8f);
    private final List<String> log = new ArrayList<>();
    private final Set<String> seen = new HashSet<>();
    private LevelLogic logic;
    private float hurt;

    static Step signal(float time, String names) {
        Step step = new Step(Kind.SIGNAL, time);
        step.text = names;
        return step;
    }

    private static Step camera(float time, float x, Ease ease) {
        Step step = new Step(Kind.CAMERA, time);
        step.x = x;
        step.y = 5;
        step.z = 10;
        step.lookX = x;
        step.ease = ease;
        return step;
    }

    private static Step text(float time, float seconds, String text) {
        Step step = new Step(Kind.TEXT, time);
        step.seconds = seconds;
        step.text = text;
        return step;
    }

    private Cutscene show(String name, String on, String then, Step... steps) {
        Cutscene shown = scene.create(name).add(new Cutscene());
        shown.on = on;
        shown.atEnd = then;
        shown.steps.addAll(List.of(steps));
        return shown;
    }

    private void start() {
        PhysicsWorld world = new PhysicsWorld();
        world.addStatic(new Box(-50, -1, -50, 50, 0, 50));
        player.manual = true;
        logic = new LevelLogic(scene, world, new LevelLogic.Host() {
            public void hurt(Body body, float damage) {
                hurt += damage;
            }

            public void message(Entity entity) {}

            public void signal(String name) {
                log.add(name);
            }

            public void happened(String name, Entity entity) {}

            public boolean seen(Cutscene shown) {
                return seen.contains(shown.entity().name);
            }

            public void shown(Cutscene shown) {
                log.add("[" + shown.entity().name + "]");
            }
        });
    }

    private void run(float seconds) {
        for (int i = 0; i < Math.round(seconds / TICK); i++) logic.tick(TICK, List.of(player));
    }

    private void again() {
        Gson gson = new Gson();
        String saved = gson.toJson(logic.save());
        start();
        logic.restore(gson.fromJson(saved, LevelLogic.State.class));
    }

    // ---- What is seen ----

    @Test
    void theCameraGoesThroughEveryPointWithoutJumps() {
        Cutscene shown = show("s", "", "", camera(1, 0, Ease.EVEN), camera(2, 4, Ease.EVEN), camera(4, 6, Ease.SMOOTH), camera(5, 20, Ease.EVEN), camera(6, 90, Ease.CUT), camera(7, 90, Ease.EVEN), camera(8, 80, Ease.EVEN));
        CutsceneTrack track = new CutsceneTrack(shown);
        assertEquals(8, track.length());
        CutsceneTrack.Pose pose = new CutsceneTrack.Pose();
        for (Step step : shown.steps) {
            assertTrue(track.pose(step.time, pose));
            assertEquals(step.x, pose.eye.x, 1e-3, "at " + step.time);
        }
        track.pose(0, pose);
        assertEquals(0, pose.eye.x, "before the first one");
        track.pose(100, pose);
        assertEquals(80, pose.eye.x, "after the last one");
        float before = 0, fastest = 0;
        for (float time = 1; time < 5.99f; time += 0.01f) {
            track.pose(time, pose);
            fastest = Math.max(fastest, Math.abs(pose.eye.x - before));
            before = pose.eye.x;
        }
        assertTrue(fastest < 0.5f, "a jump of " + fastest);
        track.pose(5.999f, pose);
        assertEquals(20, pose.eye.x, "it waits for the cut");
        for (float time = 6; time < 7; time += 0.05f) {
            track.pose(time, pose);
            assertEquals(90, pose.eye.x, 1e-3, "it does not swing while it stands");
        }
    }

    @Test
    void aWayHasNoCornerAtAPoint() {
        CutsceneTrack track = new CutsceneTrack(show("s", "", "", camera(0, 0, Ease.EVEN), camera(1, 2, Ease.EVEN), camera(3, 9, Ease.EVEN)));
        CutsceneTrack.Pose pose = new CutsceneTrack.Pose();
        float[] x = new float[3];
        for (int i = 0; i < 3; i++) {
            track.pose(0.999f + i * 0.001f, pose);
            x[i] = pose.eye.x;
        }
        assertEquals(x[1] - x[0], x[2] - x[1], 2e-4);
        assertTrue(x[1] - x[0] > 1e-3, "and it does not stop there");
    }

    @Test
    void theSceneTurnsWithItsObject() {
        Cutscene shown = show("s", "", "", camera(0, 0, Ease.EVEN));
        shown.entity().transform.position.set(100, 0, 0);
        shown.entity().transform.yaw((float) Math.PI / 2);
        CutsceneTrack.Pose pose = new CutsceneTrack.Pose();
        new CutsceneTrack(shown).pose(0, pose);
        assertEquals(110, pose.eye.x, 1e-3);
        assertEquals(5, pose.eye.y, 1e-3);
        assertEquals(100, pose.look.x, 1e-3);
    }

    @Test
    void aCameraOfTheGameTakesAnyPose() {
        Camera camera = new Camera();
        for (float[] at : new float[][] {{1, 2, 3, 4, 5, 6}, {0, 10, 0, 0, 0, 0}, {0, -10, 0, 0, 0, 0}, {5, 5, 5, 5, 5, 5}, {0, 1, 0, 30, 1, 0}, {-3, 1, 8, -3, 7, 2}}) {
            CutsceneTrack.Pose pose = new CutsceneTrack.Pose();
            pose.eye.set(at[0], at[1], at[2]);
            pose.look.set(at[3], at[4], at[5]);
            pose.view = 0.7f;
            pose.set(camera);
            assertTrue(camera.view(0).isFinite());
            assertEquals(0, camera.position().distance(pose.eye), 1e-3);
            Vector3f way = new Vector3f(pose.look).sub(pose.eye), seen = new Vector3f(camera.target).sub(camera.position());
            if (way.length() > 0) assertTrue(way.normalize().dot(seen.normalize()) > 0.99f, List.of(at[0], at[1], at[2]).toString());
        }
    }

    @Test
    void textsAndDarknessFollowTheTime() {
        Step dark = new Step(Kind.FADE, 1), light = new Step(Kind.FADE, 4), sound = new Step(Kind.SOUND, 2);
        light.dark = false;
        sound.text = "item.goat_horn.sound.0";
        CutsceneTrack track = new CutsceneTrack(show("s", "", "", dark, light, sound, text(0, 3, "Hello"), text(2, 5, "Who goes there?")));
        assertEquals(7, track.length());
        assertEquals(0, track.dark(0.5f));
        assertEquals(0.5f, track.dark(1.5f), 1e-4);
        assertEquals(1, track.dark(3));
        assertEquals(0.25f, track.dark(4.75f), 1e-4);
        assertEquals(0, track.dark(6));
        assertEquals("Hello", track.text(1).text);
        assertEquals("Who goes there?", track.text(2.5f).text);
        assertNull(track.text(7));
        assertEquals(15, CutsceneTrack.typed(track.text(3), 2.5f));
        assertEquals(1, track.sounds(1.9f, 2).size());
        assertEquals(0, track.sounds(2, 2.1f).size());
        assertFalse(track.pose(1, new CutsceneTrack.Pose()), "no point, so the camera of the game stays");
    }

    // ---- What the server does ----

    @Test
    void signalsGoOutOnceAndInOrder() {
        show("s", "start", "end", signal(0.5f, "b"), signal(0, "a"), signal(1, "c"));
        start();
        run(0.8f);
        assertEquals(List.of("start", "[s]", "a", "b"), log);
        assertEquals(0.77f, logic.sceneTime(), 0.02f);
        run(3);
        assertEquals(List.of("start", "[s]", "a", "b", "c", "end"), log);
        assertNull(logic.scene());
    }

    @Test
    void whoSkipsItMissesNoSignal() {
        show("s", "start", "end, flash", signal(0.5f, "a"), signal(2, "flash"), signal(3, "flash"), signal(9, "z"));
        at(new Counter(), "flash", "three").count = 3;
        start();
        run(1);
        logic.skip();
        logic.skip();
        run(1);
        assertEquals(List.of("start", "[s]", "a"), log.subList(0, 3));
        for (String once : List.of("a", "z", "end", "three")) assertEquals(1, log.stream().filter(once::equals).count(), once);
        assertEquals(3, log.stream().filter("flash"::equals).count());
        assertTrue(log.indexOf("flash") < log.indexOf("z") && log.indexOf("z") < log.indexOf("end"));
    }

    private Counter at(Counter counter, String on, String signal) {
        scene.create("counter").add(counter);
        counter.on = on;
        counter.signal = signal;
        return counter;
    }

    @Test
    void theLevelWaitsButPlatformsMove() {
        show("s", "go", "", signal(0.1f, "up"), signal(5, "z"));
        Timer timer = scene.create("timer").add(new Timer());
        timer.signal = "tick";
        timer.every = 1;
        Hazard hazard = scene.create("fire").add(new Hazard());
        hazard.width = hazard.depth = 4;
        hazard.every = 0.5f;
        Script script = scene.create("script").add(new Script());
        script.text = "on signal \"up\"\n  send \"heard\"\nend";
        Mover lift = scene.create("lift").add(new Mover());
        lift.entity().transform.position.set(20, 0, 0);
        lift.entity().add(new BoxCollider(1, 1, 1));
        lift.on = "up";
        lift.moveY = 3;
        lift.seconds = 1;
        lift.then = "there";
        start();
        run(1.5f);
        assertEquals(1, log.stream().filter("tick"::equals).count());
        assertTrue(hurt > 0);
        logic.send("go", 0);
        run(0.1f);
        float before = hurt;
        run(4);
        assertEquals(1, log.stream().filter("tick"::equals).count(), "the timer waits");
        assertEquals(before, hurt, "nothing hurts");
        assertTrue(log.contains("there"), "and the gate opens");
        run(3);
        assertTrue(log.stream().filter("tick"::equals).count() > 1);
        assertTrue(hurt > before);
    }

    @Test
    void oneThatTheySawOnlyGivesItsSignals() {
        show("s", "start, again", "end", signal(1, "a"));
        seen.add("s");
        start();
        run(0.2f);
        assertEquals(List.of("start", "a", "end"), log);
        logic.send("again", 0);
        run(0.2f);
        assertEquals(List.of("start", "a", "end", "again"), log, "and not twice");
    }

    @Test
    void scenesWaitForEachOtherAndRepeatWhenTheyMay() {
        show("one", "start", "x", signal(1, "a"));
        show("two", "start, more", "y", signal(1, "b")).once = false;
        start();
        run(1.5f);
        assertEquals(List.of("start", "[one]", "[two]", "a", "x"), log);
        run(1);
        logic.send("more", 0);
        run(1.5f);
        assertEquals(List.of("start", "[one]", "[two]", "a", "x", "b", "y", "more", "[two]", "b", "y"), log);
    }

    @Test
    void aSaveInTheMiddleGoesOnThere() {
        show("one", "start", "x", signal(0.2f, "a"), signal(1, "b"));
        show("two", "start", "y", signal(1, "c"));
        show("three", "start", "z", signal(1, "d"));
        start();
        run(0.5f);
        float time = logic.sceneTime();
        again();
        assertEquals("one", logic.scene().entity().name);
        assertEquals(time, logic.sceneTime());
        run(1);
        again();
        run(3);
        assertEquals(List.of("start", "[one]", "a", "[two]", "b", "x", "[three]", "c", "y", "d", "z"), log);
    }

    @Test
    void theEndOfTheMatchLeavesNoScene() {
        show("one", "start", "x", signal(9, "a"));
        show("two", "start, late", "y", signal(9, "b")).once = false;
        start();
        run(0.2f);
        logic.close();
        run(0.2f);
        assertNull(logic.scene());
        assertEquals(List.of("start", "[one]", "a", "x", "b", "y"), log);
        logic.send("late", 0);
        run(0.2f);
        assertNull(logic.scene());
        assertEquals("y", log.getLast());
    }

    // ---- Files ----

    @Test
    void aFileKeepsItAndAStrangeOneIsRefused() {
        Cutscene shown = show("s", "go", "end", camera(1, 3, Ease.CUT), text(2, 3, "Hi"), signal(1, "a"));
        SceneSerializer serializer = new SceneSerializer();
        String file = serializer.write(scene);
        Cutscene read = serializer.read(file).all(Cutscene.class).getFirst();
        assertEquals(new Gson().toJson(shown.steps), new Gson().toJson(read.steps));
        assertEquals(file, serializer.write(serializer.read(file)));
        for (String[] change : new String[][] {{"\"CUT\"", "\"nonsense\"", "SMOOTH"}, {"\"time\": 1.0", "\"time\": 1e9", "300.0"}, {"\"time\": 1.0", "\"time\": -4", "\"time\":0.0"}, {"\"text\": \"Hi\"", "\"text\": \"" + "x".repeat(5000) + "\"", "\"" + "x".repeat(200) + "\""}, {"\"text\": \"Hi\"", "\"text\": null", "\"text\":\"\""}}) {
            assertTrue(file.contains(change[0]), change[0]);
            String now = new Gson().toJson(serializer.read(file.replace(change[0], change[1])).all(Cutscene.class).getFirst().steps);
            assertTrue(now.contains(change[2]), now);
        }
        for (String[] change : new String[][] {{"\"CAMERA\"", "\"nonsense\""}, {"\"time\": 1.0", "\"time\": NaN"}, {"\"x\": 3.0", "\"x\": \"NaN\""}}) {
            assertThrows(IllegalArgumentException.class, () -> serializer.read(file.replace(change[0], change[1])), change[1]);
        }
        for (int i = 0; i < Cutscene.MAX_STEPS; i++) shown.steps.add(signal(1, "a"));
        assertThrows(IllegalArgumentException.class, () -> serializer.read(serializer.write(scene)));
        shown.steps.clear();
        for (int i = 0; i < Cutscene.MAX; i++) show("s" + i, "", "");
        assertThrows(IllegalArgumentException.class, this::start);
    }

    @Test
    void aPieceRenamesItsSignals() {
        Cutscene shown = show("s", "go", "end", signal(1, "a, b"), text(1, 1, "a"));
        shown.rename(Map.of("a", "a 2", "go", "go 2", "end", "end 2"));
        assertEquals(List.of("a 2", "b", "end 2"), shown.sends());
        assertEquals(List.of("go 2"), shown.hears());
        assertEquals("a", shown.steps.get(1).text, "what is said is no signal");
    }
}
