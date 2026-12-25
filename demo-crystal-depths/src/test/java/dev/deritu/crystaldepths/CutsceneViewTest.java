package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.logic.Cutscene;
import dev.deritu.blockgine.logic.Cutscene.Kind;
import dev.deritu.blockgine.logic.Cutscene.Step;
import dev.deritu.blockgine.logic.CutsceneTrack;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.physics.PhysicsWorld;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.IntStream;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/** What each player sees of a scene, and what those of the bosses show. */
class CutsceneViewTest {
    private static final Map<Integer, EntityState> HERO = Map.of(1, new EntityState(1, "hero:1.0.0.0.0.0", 1, 0, 1, 0, 0, "idle", 0, 1));
    private final List<String> heard = new ArrayList<>();
    private final Scene level = FreeLevels.tower();

    private DepthsView view() {
        DepthsView view = new DepthsView(DepthsAssets.open(), level, (name, volume, pitch, pan) -> heard.add(name));
        for (int i = 0; i < 60; i++) frame(view, Map.of());
        heard.clear();
        return view;
    }

    private static void frame(DepthsView view, Map<String, Float> stats) {
        view.follow(stats, 0.05f);
        view.update(HERO, 1, 0.05f);
    }

    private static Map<String, Float> at(Entity scene, float time) {
        return Map.of("scene", (float) scene.id(), "sceneTime", time);
    }

    private Entity scene(boolean camera) {
        Entity entity = level.create("scene");
        entity.transform.position.set(4, 0, 4);
        Cutscene scene = entity.add(new Cutscene());
        for (int i = 0; camera && i < 2; i++) {
            Step step = new Step(Kind.CAMERA, i * 4);
            step.y = 3;
            step.z = 6 - i * 4;
            step.view = 60;
            scene.steps.add(step);
        }
        Step sound = new Step(Kind.SOUND, 1), other = new Step(Kind.SOUND, 1), text = new Step(Kind.TEXT, 0);
        sound.text = "chime";
        other.text = "entity.wither.spawn";
        text.text = "Hello";
        scene.steps.addAll(List.of(sound, other, text));
        return entity;
    }

    @Test
    void theCameraGoesWithTheSceneAndComesBack() {
        Entity scene = scene(true);
        DepthsView view = view();
        Vector3f before = view.camera().position();
        float yaw = view.camera().yaw, fov = view.camera().fov;
        assertNotNull(view.cutaway(), "the walls in front of the hero open");
        for (int i = 0; i < 80; i++) frame(view, at(scene, i * 0.05f));
        assertNull(view.cutaway(), "and in a scene they are whole");
        assertEquals(0, view.camera().position().distance(new Vector3f(4, 3, 6)), 0.3f);
        assertEquals(Math.toRadians(60), view.camera().fov, 1e-4);
        assertEquals(1, heard.stream().filter("chime"::equals).count(), heard.toString());
        assertEquals(1, heard.stream().filter("minecraft:entity.wither.spawn"::equals).count());
        frame(view, Map.of());
        assertEquals(0, view.camera().position().distance(before), 1e-3f);
        assertEquals(yaw, view.camera().yaw);
        assertEquals(fov, view.camera().fov);
        assertNotNull(view.cutaway());
        assertNull(view.scene());
    }

    @Test
    void whoComesLateBeginsInTheMiddle() {
        Entity scene = scene(true);
        DepthsView view = view();
        frame(view, at(scene, 3));
        assertEquals(3, view.sceneTime(), 0.06f);
        assertTrue(view.camera().position().z < 7.5f, "" + view.camera().position());
        for (int i = 0; i < 10; i++) frame(view, at(scene, 3 + i * 0.05f));
        assertFalse(heard.contains("chime"), "it is over");
    }

    /** The news of the server come in jumps, and the scene goes on between them. */
    @Test
    void itMovesBetweenTheNews() {
        Entity scene = scene(true);
        DepthsView view = view();
        frame(view, at(scene, 0));
        float last = view.sceneTime();
        for (int i = 1; i < 60; i++) {
            frame(view, at(scene, i / 4 * 0.2f));
            assertTrue(view.sceneTime() > last && view.sceneTime() < last + 0.1f, last + " to " + view.sceneTime());
            last = view.sceneTime();
        }
        assertEquals(60 * 0.05f, last, 0.3f);
        // A stranger may say anything.
        frame(view, Map.of("scene", Float.NaN, "sceneTime", Float.NaN));
        frame(view, Map.of("scene", 1e30f, "sceneTime", 1f));
        frame(view, Map.of("scene", (float) scene.id(), "sceneTime", Float.POSITIVE_INFINITY));
        assertNull(view.scene());
    }

    @Test
    void withoutPointsTheCameraOfTheGameStays() {
        Entity scene = scene(false);
        DepthsView view = view();
        Vector3f before = view.camera().position();
        for (int i = 0; i < 20; i++) frame(view, at(scene, i * 0.05f));
        assertEquals(0, view.camera().position().distance(before), 1e-3f);
        assertNotNull(view.cutaway());
        assertNotNull(view.scene());
    }

    /** Nothing is between the camera and the boss, from the first moment to the last, in any theme. */
    @Test
    void everyBossIsSeen() {
        TreeSet<String> seen = new TreeSet<>();
        List<Scene> levels = new ArrayList<>(IntStream.range(0, 40).parallel().mapToObj(i -> Dungeons.make(i * 7919L - 5, 1 + i % 12)).toList());
        levels.add(Level.build());
        for (Scene each : levels) {
            PhysicsWorld world = Level.physics(each);
            Cutscene scene = each.all(Cutscene.class).stream().filter(one -> one.entity().name.startsWith("boss ")).findFirst().orElseThrow();
            seen.add(scene.entity().name);
            CutsceneTrack track = new CutsceneTrack(scene);
            CutsceneTrack.Pose pose = new CutsceneTrack.Pose();
            for (float time = 0; time <= track.length(); time += 0.25f) {
                assertTrue(track.pose(time, pose));
                assertTrue(world.free(Box.centered(pose.eye.x, pose.eye.y - 0.3f, pose.eye.z, 0.6f, 0.6f, 0.6f)), scene.entity().name + " at " + time + ": in a wall");
                Vector3f way = new Vector3f(pose.look).sub(pose.eye);
                float far = way.length();
                way.div(far);
                for (float t = 0; t < far - 0.2f; t += 0.1f) {
                    Vector3f on = new Vector3f(pose.eye).fma(t, way);
                    assertTrue(world.free(Box.centered(on.x, on.y, on.z, 0.01f, 0.01f, 0.01f)), scene.entity().name + " at " + time + ": behind " + on);
                }
            }
        }
        assertEquals(BossScenes.texts().size(), seen.size(), seen.toString());
    }
}
