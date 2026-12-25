package dev.deritu.blockgine.minecraft;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.animation.AnimationClip;
import dev.deritu.blockgine.animation.Pose;
import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.asset.AssetException;
import dev.deritu.blockgine.asset.BakedMesh;
import dev.deritu.blockgine.asset.ModelData;
import dev.deritu.blockgine.core.ResourceId;
import dev.deritu.blockgine.minecraft.MinecraftModels.Face;
import dev.deritu.blockgine.minecraft.MinecraftModels.Part;
import dev.deritu.blockgine.plugin.Extensions;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.joml.Vector3f;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Mobs made of parts invented here, about as those of Minecraft. The real ones have their own test where Minecraft is. */
class MobsTest {
    private final Map<String, byte[]> files = new HashMap<>();
    private final Map<String, Part> shapes = new HashMap<>();
    private final Extensions extensions = new Extensions();

    @BeforeEach
    void start() {
        shapes.put("zombie", person());
        shapes.put("stray", person());
        shapes.put("stray#outer", person());
        shapes.put("skeleton", person());
        for (String picture : List.of("zombie/zombie", "skeleton/stray", "skeleton/stray_overlay", "skeleton/skeleton")) picture("entity/" + picture);
        picture("item/bow");
        files.put("items/bow.json", "{\"model\": {\"type\": \"minecraft:model\", \"model\": \"minecraft:item/bow\"}}".getBytes(StandardCharsets.UTF_8));
        files.put("models/item/bow.json", "{\"parent\": \"minecraft:item/generated\", \"textures\": {\"layer0\": \"minecraft:item/bow\"}}".getBytes(StandardCharsets.UTF_8));
        files.put("models/item/generated.json", "{\"parent\": \"builtin/generated\"}".getBytes(StandardCharsets.UTF_8));
        extensions.minecraft = new MinecraftModels() {
            @Override
            public byte[] read(String path) {
                return files.get(path);
            }

            @Override
            public Part mob(String layer) {
                return shapes.get(layer);
            }
        };
    }

    private void picture(String name) {
        int[] pixels = new int[64 * 64];
        Arrays.fill(pixels, 0xFF608040);
        files.put("textures/" + name + ".png", Sprite.encode(64, 64, pixels));
    }

    private static Part person() {
        return new Part("root", 0, 0, 0, 0, 0, 0, 1, 1, 1, List.of(), List.of(part("head", 0, 0, -4, -8, -4, 8, 8, 8), part("body", 0, 0, -4, 0, -2, 8, 12, 4),
                part("right_arm", -5, 2, -3, -2, -2, 4, 12, 4), part("left_arm", 5, 2, -1, -2, -2, 4, 12, 4), part("right_leg", -2, 12, -2, 0, -2, 4, 12, 4),
                part("left_leg", 2, 12, -2, 0, -2, 4, 12, 4)));
    }

    /** One box at some place, from one corner and as large as said. */
    private static Part part(String name, float atX, float atY, float x, float y, float z, float w, float h, float d) {
        List<Face> faces = new ArrayList<>();
        float[] low = {x, y, z}, size = {w, h, d};
        for (int axis = 0; axis < 3; axis++) {
            for (int side = 0; side < 2; side++) {
                float[] corners = new float[20];
                for (int i = 0; i < 4; i++) {
                    int a = i == 1 || i == 2 ? 1 : 0, b = i > 1 ? 1 : 0;
                    corners[i * 5 + axis] = low[axis] + side * size[axis];
                    corners[i * 5 + (axis + 1) % 3] = low[(axis + 1) % 3] + (side == 1 ? a : b) * size[(axis + 1) % 3];
                    corners[i * 5 + (axis + 2) % 3] = low[(axis + 2) % 3] + (side == 1 ? b : a) * size[(axis + 2) % 3];
                    corners[i * 5 + 3] = a;
                    corners[i * 5 + 4] = b;
                }
                float way = side * 2 - 1;
                faces.add(new Face(corners, axis == 0 ? way : 0, axis == 1 ? way : 0, axis == 2 ? way : 0));
            }
        }
        return new Part(name, atX, atY, 0, 0, 0, 0, 1, 1, 1, faces, List.of());
    }

    private ModelData load(String json) {
        AssetDatabase assets = new AssetDatabase(extensions);
        assets.mount("t", path -> json.getBytes(StandardCharsets.UTF_8));
        return assets.model(ResourceId.parse("t:a.mob"));
    }

    private static Vector3f place(ModelData model, String clip, float share, String node) {
        Pose pose = new Pose(model);
        AnimationClip found = model.clip(clip);
        pose.sample(found, found.duration() * share);
        return pose.world()[model.nodeIndex(node)].getTranslation(new Vector3f());
    }

    @Test
    void standsOnTheFloorAsLargeAsTheFileSays() {
        ModelData model = load("{\"mob\": \"zombie\"}");
        assertEquals(List.of(), model.warnings);
        assertEquals(6 * 12, model.triangleCount());
        BakedMesh mesh = new BakedMesh(model);
        assertEquals(0, mesh.min.y, 0.02f);
        assertEquals(2, mesh.max.y, 0.03f);
        assertTrue(mesh.max.z > 0.5f, "its arms go ahead, to +Z: " + mesh.max);
        assertTrue(place(model, "idle", 0, "right_arm").x < 0, "looking to +Z the right hand is at -X");
        assertEquals(mesh.max.y * 1.5f, new BakedMesh(load("{\"mob\": \"minecraft:zombie\", \"size\": 1.5}")).max.y, 0.01f);
    }

    @Test
    void itsLayersAndWhatItHoldsArePartOfTheModel() {
        int alone = load("{\"mob\": \"skeleton\"}").triangleCount();
        assertEquals(alone * 2, load("{\"mob\": \"stray\"}").triangleCount(), "one coat over the other");
        ModelData armed = load("{\"mob\": \"skeleton\", \"holds\": \"minecraft:bow\"}");
        assertTrue(armed.triangleCount() > alone);
        assertEquals(List.of(), armed.warnings);
        // A picture that is not there is said, and does not stop the game.
        files.remove("textures/entity/skeleton/skeleton.png");
        assertFalse(load("{\"mob\": \"skeleton\"}").warnings.isEmpty());
    }

    @Test
    void theBlowComesHalfWay() {
        ModelData model = load("{\"mob\": \"skeleton\"}");
        float before = place(model, "attack", 0.25f, "right_hand").z, blow = place(model, "attack", 0.5f, "right_hand").z;
        assertTrue(blow > before + 0.2f, "the hand goes ahead: " + before + " to " + blow);
        assertTrue(place(model, "death", 1, "head").y < 0.6f, "it ends on the floor");
        assertTrue(place(model, "sleep", 0, "body").y < 0.3f, "it comes out of the ground");
        assertEquals(place(model, "idle", 0, "body").y, place(model, "spawn", 1, "body").y, 0.05f);
    }

    /** What works with one, picking and tests included, works with the other. */
    @Test
    void withoutMinecraftItIsMadeOfBoxes() {
        extensions.minecraft = MinecraftModels.NONE;
        for (String mob : Mobs.names()) {
            ModelData model = load("{\"mob\": \"" + mob + "\", \"holds\": \"minecraft:bow\"}");
            BakedMesh mesh = new BakedMesh(model);
            Mobs.Size size = Mobs.size(mob);
            float tall = mesh.max.y - mesh.min.y;
            assertTrue(tall > size.height() * 0.4f && tall < size.height() * 1.8f, mob + " is " + tall + " and not " + size.height());
            assertEquals(MobClips.NAMES, model.clips.stream().map(AnimationClip::name).toList(), mob);
            for (AnimationClip clip : model.clips) {
                Pose pose = new Pose(model);
                pose.sample(clip, clip.duration() / 2);
                for (var joint : pose.world()) assertTrue(joint.isFinite(), mob + " " + clip.name());
            }
        }
        List<String> boxes = load("{\"mob\": \"zombie\"}").nodes.stream().map(ModelData.Node::name).toList();
        assertTrue(boxes.containsAll(List.of("head", "body", "right_arm", "left_arm", "right_leg", "left_leg", "right_hand", "left_hand")), "" + boxes);
    }

    @Test
    void damagedFilesAreRefused() {
        for (String bad : List.of("", "[]", "{}", "null", "{\"mob\": 5}", "{\"mob\": {}}", "{\"mob\": \"dodo\"}", "{\"mob\": \"../zombie\"}", "{\"mob\": \"zombie\", \"size\": 0}", "{\"mob\": \"zombie\", \"size\": 1e30}",
                "{\"mob\": \"zombie\", \"size\": \"NaN\"}", "{\"mob\": \"zombie\", \"size\": []}", "{\"mob\": \"zombie\", \"holds\": \"../../secret\"}", "{\"mob\": \"zombie\", \"holds\": {}}",
                "[".repeat(16_000), "{\"mob\": \"zombie\"}" + " ".repeat(20_000))) {
            assertThrows(AssetException.class, () -> load(bad), bad.length() > 100 ? "long" : bad);
        }
    }

    @Test
    void everyMobIsAFileThatALevelCanName() throws Exception {
        AssetDatabase assets = new AssetDatabase();
        assets.mount(MobFiles.NAMESPACE, new MobFiles());
        List<ResourceId> all = assets.models(MobFiles.NAMESPACE);
        assertEquals(Mobs.names().size(), all.size());
        for (ResourceId id : all) assertTrue(new BakedMesh(assets.model(id)).vertexCount > 0, id.toString());
        assertEquals("cow_cold", MobFiles.mob(MobFiles.model("cow_cold")));
        assertEquals("cow", Mobs.kind("cow_cold"));
        // White, sheared and the other fifteen colours.
        assertEquals(17, Mobs.names().stream().filter(mob -> Mobs.kind(mob).equals("sheep")).count());
        for (String none : List.of("minecraft:mob/dodo.mob", "minecraft:mob/zombie", "minecraft:block/stone.mob", "project:mob/zombie.mob")) assertNull(MobFiles.mob(none));
        assertThrows(AssetException.class, () -> assets.read(ResourceId.parse("minecraft:mob/dodo.mob")));
        assertThrows(AssetException.class, () -> assets.read(ResourceId.parse("minecraft:textures/block/stone.png")));
    }
}
