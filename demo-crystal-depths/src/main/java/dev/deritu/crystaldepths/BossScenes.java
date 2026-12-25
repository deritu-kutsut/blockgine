package dev.deritu.crystaldepths;

import dev.deritu.blockgine.logic.Cutscene;
import dev.deritu.blockgine.logic.Cutscene.Ease;
import dev.deritu.blockgine.logic.Cutscene.Kind;
import dev.deritu.blockgine.logic.Cutscene.Step;
import dev.deritu.blockgine.logic.CutsceneTrack;
import dev.deritu.blockgine.logic.Trigger;
import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.physics.PhysicsWorld;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import java.util.List;
import java.util.Map;
import org.joml.Vector3f;

/** How each boss is introduced when the players enter its room. A save sees each one once, because a scene is remembered by its name. */
final class BossScenes {
    static final String ENTERED = "boss room";

    private record Intro(String item, String sound, String text) {}

    private static final Map<String, Intro> ALL = Map.of(
            "iron_golem", new Intro("carved_pumpkin", "entity.iron_golem.repair", "Nobody takes the crystal. Not while I stand."),
            "giant", new Intro("zombie_head", "entity.zombie.ambient", "Small steps in my cave... I will make them stop."),
            "ravager", new Intro("saddle", "entity.ravager.roar", "It scrapes the ice with its feet. It is going to charge."),
            "evoker", new Intro("totem_of_undying", "entity.evoker.prepare_summon", "You came for my treasure? My vexes were getting bored."),
            "elder_guardian", new Intro("prismarine_crystals", "entity.elder_guardian.curse", "An old eye opens in the water, and it looks at you."),
            "wither", new Intro("wither_skeleton_skull", "entity.wither.ambient", "Three heads turn at the same time. None of them blinks."),
            "piglin_brute", new Intro("golden_axe", "entity.piglin_brute.angry", "This gold has an owner, and the owner has an axe."),
            "warden", new Intro("echo_shard", "entity.warden.roar", "It cannot see you. It has already heard you."),
            "ender_dragon", new Intro("dragon_head", "entity.ender_dragon.growl", "The end of the dungeon was somebody's nest."));

    private BossScenes() {}

    /** What they say, for the test of the translations. */
    static List<String> texts() {
        return ALL.values().stream().map(Intro::text).toList();
    }

    /**
     * Puts the scene of a boss in a level. {@code yaw} is where the players come from, seen from it, {@code height} how tall it is, and
     * {@code front} and {@code side} how much free floor it has before it and beside it. The room is the one that {@code width} and {@code depth} measure around {@code middle}.
     */
    static void add(Scene scene, String mob, Vector3f at, float yaw, float height, float front, float side, Vector3f middle, float width, float depth) {
        Intro intro = ALL.get(mob);
        if (intro == null) return;
        Entity room = scene.create(ENTERED);
        room.transform.position.set(middle);
        Trigger entered = room.add(new Trigger());
        entered.signal = ENTERED;
        entered.width = width;
        entered.depth = depth;
        entered.height = 6;
        Entity entity = scene.create("boss " + mob);
        entity.transform.position.set(at);
        entity.transform.yaw(yaw);
        Cutscene shown = entity.add(new Cutscene());
        shown.on = ENTERED;
        float size = Math.max(1, height / 2.5f), far = Math.min(8.5f * size, front), near = Math.min(5 * size, front), aside = Math.min(2.6f * size, side);
        Step sound = new Step(Kind.SOUND, 0.3f);
        sound.text = intro.sound;
        shown.steps.add(sound);
        Step text = new Step(Kind.TEXT, 0.6f);
        text.seconds = 4.4f;
        text.who = mob;
        text.picture = intro.item;
        text.text = intro.text;
        shown.steps.add(text);
        // The pillars and the things of a room may be in the way, and then it is seen from closer or from the other side.
        PhysicsWorld world = Level.physics(scene);
        for (float part : new float[] {1, 0.8f, 0.65f, 0.5f}) {
            for (float turn : new float[] {1, -1, 0.3f, -0.3f}) {
                List<Step> way = List.of(camera(0, Ease.CUT, 0, 0.9f + height * 0.8f, far * part, height * 0.45f), camera(3.6f, Ease.SMOOTH, aside * turn, 0.5f + height * 0.35f, near * part, height * 0.6f));
                shown.steps.addAll(way);
                if (clear(world, new CutsceneTrack(shown))) {
                    shown.sort();
                    return;
                }
                shown.steps.removeAll(way);
            }
        }
        // Without a place for it, the camera of the game goes on under the words.
    }

    /** Whether the camera is never in something, and sees what it looks at. */
    private static boolean clear(PhysicsWorld world, CutsceneTrack track) {
        CutsceneTrack.Pose pose = new CutsceneTrack.Pose();
        for (float time = 0; time <= track.length(); time += 0.2f) {
            track.pose(time, pose);
            if (!world.free(Box.centered(pose.eye.x, pose.eye.y - 0.35f, pose.eye.z, 0.7f, 0.7f, 0.7f))) return false;
            Vector3f way = new Vector3f(pose.look).sub(pose.eye);
            float far = way.length();
            way.div(far);
            for (float t = 0; t < far; t += 0.1f) {
                Vector3f on = new Vector3f(pose.eye).fma(t, way);
                if (!world.free(Box.centered(on.x, on.y - 0.02f, on.z, 0.04f, 0.04f, 0.04f))) return false;
            }
        }
        return true;
    }

    private static Step camera(float time, Ease ease, float x, float y, float z, float look) {
        Step step = new Step(Kind.CAMERA, time);
        step.ease = ease;
        step.x = x;
        step.y = y;
        step.z = z;
        step.lookY = look;
        step.view = 40;
        return step;
    }
}
