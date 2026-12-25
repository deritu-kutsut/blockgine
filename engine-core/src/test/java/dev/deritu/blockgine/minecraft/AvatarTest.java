package dev.deritu.blockgine.minecraft;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.animation.AnimationClip;
import dev.deritu.blockgine.animation.Pose;
import dev.deritu.blockgine.asset.BakedMesh;
import dev.deritu.blockgine.asset.ModelData;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

class AvatarTest {
    private final Map<String, byte[]> files = new HashMap<>();

    /** Each corner of the image has something: only the hat is clear. */
    private static byte[] skin(int height) {
        int[] pixels = new int[64 * height];
        Arrays.fill(pixels, 0xFF808080);
        for (int y = 0; y < 16; y++) Arrays.fill(pixels, y * 64 + 32, y * 64 + 64, 0);
        return Sprite.encode(64, height, pixels);
    }

    private ModelData avatar(byte[] skin, boolean slim) {
        return Avatar.model(files::get, skin, slim, null, null, null, null);
    }

    private static Vector3f place(ModelData avatar, String clip, float time, String node, Vector3f point) {
        Pose pose = new Pose(avatar);
        if (clip != null) pose.sample(avatar.clip(clip), time);
        return pose.world()[avatar.nodeIndex(node)].transformPosition(point);
    }

    @Test
    void standsOnTheFloorLookingForward() {
        ModelData model = avatar(skin(64), false);
        assertEquals(List.of(), model.warnings);
        BakedMesh mesh = new BakedMesh(model);
        assertEquals(1.8f, mesh.max.y, 0.02f);
        assertEquals(0, mesh.min.y, 0.02f);
        assertTrue(place(model, null, 0, "right_arm", new Vector3f()).x < 0, "looking to +Z the right hand is at -X");
        // In its hand, up of an item is forward and its front looks down.
        assertTrue(model.nodes.get(model.nodeIndex("right_hand")).rotation().transform(new Vector3f(0, 1, 0)).equals(new Vector3f(0, 0, 1), 1e-5f));
        assertEquals(0.9f, place(model, null, 0, "right_hand", new Vector3f(1, 0, 0)).distance(place(model, null, 0, "right_hand", new Vector3f())), 1e-4f);
        BakedMesh slim = new BakedMesh(avatar(skin(64), true));
        assertEquals(2 * 1.8f / 32, mesh.max.x - mesh.min.x - (slim.max.x - slim.min.x), 1e-4f);
        // The old ones have no second layer.
        ModelData old = avatar(skin(32), false);
        assertEquals(6 * 12, old.triangleCount());
        assertEquals(List.of(), old.warnings);
    }

    @Test
    void movesInEachClip() {
        ModelData model = avatar(skin(64), false);
        for (String name : new String[] {"idle", "run", "attack", "attack2", "finisher", "spin", "leap", "retreat", "cry", "cast", "bash", "dodge", "hit", "death", "interact", "eat", "throw", "shoot", "block"}) {
            AnimationClip clip = model.clip(name);
            assertNotNull(clip, name);
            float moved = 0;
            for (String hand : new String[] {"left_hand", "right_hand"}) {
                moved = Math.max(moved, place(model, null, 0, hand, new Vector3f()).distance(place(model, name, clip.duration() * 0.4f, hand, new Vector3f())));
            }
            assertTrue(moved > 0.01f, name);
        }
        for (String loop : new String[] {"idle", "run"}) {
            float end = model.clip(loop).duration();
            assertTrue(place(model, loop, 0, "right_hand", new Vector3f()).distance(place(model, loop, end, "right_hand", new Vector3f())) < 0.001f, loop + " jumps");
        }
        assertTrue(place(model, "death", 0.8f, "head", new Vector3f()).y < 0.6f, "it ends on the floor");
        assertTrue(place(model, "attack", 0.2f, "right_hand", new Vector3f()).x > place(model, "attack2", 0.2f, "right_hand", new Vector3f()).x, "each blow goes to its side");
        assertTrue(place(model, "shoot", 0.2f, "right_hand", new Vector3f()).z > 0.4f);
    }

    @Test
    void wearsWhatTheFilesSay() {
        int[] pixels = new int[64 * 32];
        Arrays.fill(pixels, 0xFFFFFFFF);
        byte[] image = Sprite.encode(64, 32, pixels);
        for (String kind : new String[] {"humanoid", "humanoid_leggings", "wings"}) files.put("textures/entity/equipment/" + kind + "/cloth.png", image);
        files.put("equipment/cloth.json", """
                {"layers":{"humanoid":[{"texture":"minecraft:cloth","dyeable":{"color_when_undyed":-6265536}},{"texture":"cloth","dyeable":{}}],
                "humanoid_leggings":[{"texture":"cloth"}]}}""".getBytes(StandardCharsets.UTF_8));
        files.put("equipment/wings.json", "{\"layers\":{\"wings\":[{\"texture\":\"cloth\"}]}}".getBytes(StandardCharsets.UTF_8));
        int bare = avatar(skin(64), false).triangleCount();
        ModelData boots = Avatar.model(files::get, skin(64), false, null, null, null, "minecraft:cloth");
        assertEquals(bare + 2 * 12, boots.triangleCount());
        assertTrue(boots.materials.stream().anyMatch(m -> Math.abs(m.red() - 0xA0 / 255f) < 1e-4f), "leather has its colour");
        assertEquals(bare + (2 + 3 + 3 + 2) * 12, Avatar.model(files::get, skin(64), false, "cloth", "cloth", "cloth", "cloth").triangleCount());
        BakedMesh wings = new BakedMesh(Avatar.model(files::get, skin(64), false, null, "minecraft:wings", null, null));
        assertEquals(bare + 2 * 12, wings.model.triangleCount());
        assertTrue(wings.min.z < -0.3f, "on the back");
    }

    @Test
    void neverFailsWithBrokenFiles() {
        files.put("equipment/broken.json", "{\"layers\":[".getBytes(StandardCharsets.UTF_8));
        files.put("equipment/lost.json", "{\"layers\":{\"humanoid\":[{\"texture\":\"nowhere\"}]}}".getBytes(StandardCharsets.UTF_8));
        ModelData model = Avatar.model(files::get, new byte[] {1, 2, 3}, false, "minecraft:broken", "lost", "../x", "nothing");
        assertEquals(5, model.warnings.size());
        assertEquals(1.8f, new BakedMesh(model).max.y, 0.02f);
        assertNotNull(Avatar.model(files::get, null, true, null, null, null, null));
        assertNotNull(Avatar.model(files::get, Sprite.encode(3, 7, new int[21]), true, null, null, null, null));
        assertFalse(Avatar.defaultSlim(-1));
        assertTrue(Avatar.defaultSlim(0));
        assertTrue(Avatar.defaultSkin(files::get, Integer.MIN_VALUE).length > 0);
    }
}
