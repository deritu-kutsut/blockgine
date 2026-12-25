package dev.deritu.blockgine;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.animation.Pose;
import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.asset.AssetException;
import dev.deritu.blockgine.asset.BakedMesh;
import dev.deritu.blockgine.asset.ImportText;
import dev.deritu.blockgine.asset.ModelData;
import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.core.ResourceId;
import java.io.IOException;
import java.lang.reflect.Modifier;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/** Files of Blockbench, Blender and Mine-imator, written here by hand. */
class ImportTest {
    private final Map<String, byte[]> files = new HashMap<>();

    private ModelData load(String file) {
        AssetDatabase assets = new AssetDatabase();
        assets.mount("t", new AssetDatabase.Source() {
            @Override
            public byte[] read(String path) {
                return files.get(path);
            }

            @Override
            public List<String> list() {
                return List.copyOf(files.keySet());
            }
        });
        return assets.model(ResourceId.parse("t:" + file));
    }

    private void file(String name, String text) {
        files.put(name, text.getBytes(StandardCharsets.UTF_8));
    }

    /** Where a direction of a node ends up at that time of a clip. */
    private static Vector3f turned(ModelData model, String clip, float time, String node, float x, float y, float z) {
        Pose pose = new Pose(model);
        pose.sample(model.clip(clip), time);
        return pose.world()[model.nodeIndex(node)].transformDirection(new Vector3f(x, y, z));
    }

    private static void near(float x, float y, float z, Vector3f found) {
        assertTrue(found.distance(x, y, z) < 1e-3f, found.toString());
    }

    private static String png() {
        try {
            var out = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(4, 4, java.awt.image.BufferedImage.TYPE_INT_ARGB), "png", out);
            return Base64.getEncoder().encodeToString(out.toByteArray());
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    // ---- Blockbench ----

    @Test
    void blockbenchMeshesGroupsAndTurns() {
        file("m.bbmodel", """
                {"meta":{"format_version":"5.0","model_format":"free"},
                 "elements":[{"uuid":"e1","type":"mesh","origin":[0,0,0],
                   "vertices":{"a":[0,0,0],"b":[16,0,0],"c":[16,16,0],"d":[0,16,0]},
                   "faces":{"f":{"vertices":["a","b","d","c"],"texture":false,"uv":{}},"edge":{"vertices":["a","b"]}}},
                  {"uuid":"e2","type":"locator","position":[0,0,0]}],
                 "outliner":[{"uuid":"g1","name":"arm","children":["e1","e2"]},{"uuid":"g2","name":"arm","children":[]}],
                 "animations":[{"name":"spin","length":2,"animators":{"g1":{"type":"bone","keyframes":[
                   {"channel":"rotation","time":0,"data_points":[{"x":"0","y":"0","z":"0"}],"interpolation":"linear"},
                   {"channel":"rotation","time":1,"data_points":[{"x":0,"y":360,"z":0}],"interpolation":"linear"},
                   {"channel":"scale","time":0,"uniform":true,"data_points":[{"x":"2"}]}]}}}]}""");
        ModelData model = load("m.bbmodel");
        assertEquals(2, model.triangleCount(), "the crossed face is put in order");
        BakedMesh mesh = new BakedMesh(model);
        near(0, 0, 0, mesh.min);
        near(1, 1, 0, mesh.max);
        assertEquals(1, model.primitives.getFirst().normals()[2], 1e-5);
        assertTrue(model.warnings.isEmpty(), model.warnings.toString());
        assertTrue(model.nodeIndex("arm") >= 0 && model.nodeIndex("arm_2") >= 0);
        near(0, 0, -2, turned(model, "spin", 0.25f, "arm", 1, 0, 0));
        assertEquals(2, model.clip("spin").duration(), 1e-5, "as long as the animation says");
    }

    @Test
    void blockbenchAsksForTheMissingTexture() {
        String text = """
                {"resolution":{"width":16,"height":16},"textures":[{"name":"skin.png"}],
                 "elements":[{"uuid":"c","from":[0,0,0],"to":[16,16,16],"faces":{"north":{"uv":[0,0,16,16],"texture":0}}}],"outliner":["c"]}""";
        file("m.bbmodel", text);
        AssetException problem = assertThrows(AssetException.class, () -> load("m.bbmodel"));
        assertEquals(ImportText.of(ImportText.EMBED, "t:m.bbmodel"), problem.getMessage());
        files.put("skin.png", Base64.getDecoder().decode(png()));
        assertEquals(1, load("m.bbmodel").textures.size(), "the file next to it");
    }

    // ---- Blender ----

    private static String triangle(String extra, String nodes) {
        ByteBuffer data = ByteBuffer.allocate(36 + 24 + 36).order(ByteOrder.LITTLE_ENDIAN);
        for (float f : new float[] {0, 0, 0, 1, 0, 0, 0, 1, 0}) data.putFloat(f);
        for (float f : new float[] {0, 0, 1, 0, 0, 1}) data.putFloat(f);
        for (float f : new float[] {1, 0, 0, 0, 1, 0, 0, 0, 1}) data.putFloat(f);
        return """
                {"asset":{"version":"2.0"},"nodes":%s,%s
                 "meshes":[{"primitives":[{"attributes":{"POSITION":0,"TEXCOORD_0":1,"COLOR_0":2},"material":0}]}],
                 "images":[{"uri":"data:image/png;base64,%s"}],"textures":[{"source":0}],
                 "materials":[{"pbrMetallicRoughness":{"baseColorTexture":{"index":0,
                   "extensions":{"KHR_texture_transform":{"offset":[0.5,0],"scale":[0.5,1]}}}}}],
                 "accessors":[{"bufferView":0,"componentType":5126,"count":3,"type":"VEC3"},{"bufferView":1,"componentType":5126,"count":3,"type":"VEC2"},
                   {"bufferView":2,"componentType":5126,"count":3,"type":"VEC3"},
                   {"bufferView":0,"byteOffset":8,"componentType":5126,"count":2,"type":"SCALAR"},{"bufferView":0,"componentType":5126,"count":2,"type":"VEC3"}],
                 "bufferViews":[{"buffer":0,"byteLength":36},{"buffer":0,"byteOffset":36,"byteLength":24},{"buffer":0,"byteOffset":60,"byteLength":36}],
                 "buffers":[{"byteLength":96,"uri":"data:;base64,%s"}]}""".formatted(nodes, extra, png(), Base64.getEncoder().encodeToString(data.array()));
    }

    @Test
    void blenderNamesImagesAndColours() {
        // A bone and an object with the same name: the one that the animation moves keeps it.
        String animation = """
                "animations":[{"name":"go","samplers":[{"input":3,"output":4}],"channels":[{"sampler":0,"target":{"node":1,"path":"translation"}}]}],""";
        file("m.gltf", triangle(animation, "[{\"name\":\"Head\",\"mesh\":0},{\"name\":\"Head\"}]"));
        ModelData model = load("m.gltf");
        assertEquals("Head_2", model.nodes.get(0).name());
        assertEquals("Head", model.nodes.get(1).name());
        assertArrayEquals(new float[] {0.5f, 0, 1, 0, 0.5f, 1}, model.primitives.getFirst().uvs(), 1e-5f);
        assertEquals(List.of(ImportText.of(ImportText.VERTEX_COLORS, "t:m.gltf")), model.warnings);
    }

    @Test
    void blenderExportsThatCannotBeReadSayHowToExportThem() {
        for (var each : Map.of("KHR_draco_mesh_compression", ImportText.COMPRESSED, "EXT_texture_webp", ImportText.IMAGE_FORMAT, "X_other", ImportText.EXTENSION).entrySet()) {
            file("m.gltf", "{\"asset\":{\"version\":\"2.0\"},\"extensionsRequired\":[\"" + each.getKey() + "\"]}");
            assertEquals(ImportText.of(each.getValue(), "t:m.gltf (" + each.getKey() + ")"), assertThrows(AssetException.class, () -> load("m.gltf")).getMessage());
        }
    }

    // ---- Mine-imator ----

    private static final String FIGURE = """
            {"name":"figure","texture":"skin","texture_size":[64,64],"parts":[{"name":"body","position":[0,12,0],
              "bend":{"offset":6,"part":"upper","axis":["x","y","z"]},
              "shapes":[{"type":"block","from":[-4,0,-2],"to":[4,12,2],"uv":[20,20]}],
              "parts":[{"name":"head","position":[0,12,0],"shapes":[{"type":"block","from":[-4,0,-4],"to":[4,8,4],"uv":[8,8]}]},
                {"name":"arm","position":[6,10,0],"bend":{"offset":-4,"part":"lower","axis":"x","direction_min":0,"invert":true},
                 "shapes":[{"type":"block","from":[-2,-10,-2],"to":[2,2,2],"uv":[44,20]}]}]}]}""";

    @Test
    void mineImatorModelWithItsKeyframes() {
        file("hero.mimodel", FIGURE);
        files.put("skin.png", Base64.getDecoder().decode(png()));
        file("hero.wave.miframes", """
                {"format":34,"is_model":true,"tempo":24,"length":24,"keyframes":[
                  {"position":0,"part_name":"arm","values":{}},
                  {"position":24,"part_name":"arm","values":{"BEND_ANGLE_X":90}},
                  {"position":0,"values":{}},
                  {"position":12,"values":{"POS_Z":16}},
                  {"position":0,"part_name":"tail","values":{"ROT_X":1}}]}""");
        file("other.run.miframes", "{}");
        ModelData model = load("hero.mimodel");
        BakedMesh mesh = new BakedMesh(model);
        assertEquals(0.75f, mesh.min.y, 1e-4, "the lower end of the arm");
        assertEquals(2, mesh.max.y, 1e-4, "the top of the head");
        ModelData.Node head = model.nodes.get(model.nodeIndex("head"));
        assertEquals(model.nodeIndex("body.bend"), head.parent(), "it goes with the half that bends");
        assertEquals(6 / 16f, head.translation().y, 1e-5);
        for (ModelData.Primitive primitive : model.primitives) {
            if (primitive.node() != model.nodeIndex("head")) continue;
            for (int i = 0; i < primitive.vertexCount(); i++) {
                if (primitive.normals()[i * 3 + 2] < 0.9f) continue;
                float u = primitive.uvs()[i * 2], v = primitive.uvs()[i * 2 + 1];
                assertTrue(u >= 8 / 64f && u <= 16 / 64f && v >= 8 / 64f && v <= 16 / 64f, "the face of the front: " + u + " " + v);
            }
        }
        assertEquals(List.of("wave"), model.clips.stream().map(clip -> clip.name()).toList());
        near(0, 0, 1, turned(model, "wave", 1, "arm.bend", 0, -1, 0));
        Pose pose = new Pose(model);
        pose.sample(model.clip("wave"), 0.5f);
        assertEquals(1, pose.world()[0].m31(), 1e-4, "Z of the keyframes is up");
        assertEquals(List.of(ImportText.of(ImportText.NO_PART, "t:hero.mimodel (wave: tail)")), model.warnings);
    }

    @Test
    void mineImatorObjectWithAModelFile() {
        file("hero.mimodel", FIGURE);
        file("thing.miobject", """
                {"templates":[{"id":"T","type":"model","model":"R"}],"resources":[{"id":"R","type":"model","filename":"hero.mimodel"}],
                 "timelines":[{"id":"A","type":"model","temp":"T","keyframes":{"0":{},"24":{"POS_Z":16}}},
                   {"id":"B","type":"bodypart","temp":"T","part_of":"A","model_part_name":"head","keyframes":{"0":{"ROT_Z":90}}}]}""");
        ModelData model = load("thing.miobject");
        near(0, 0, -1, turned(model, "animation", 0, "head", 1, 0, 0));
        assertEquals(1, model.clip("animation").duration(), 1e-5);
        assertEquals(List.of(ImportText.of(ImportText.MISSING_TEXTURE, "t:thing.miobject (skin)")), model.warnings);
        file("zombie.miobject", "{\"templates\":[{\"id\":\"T\",\"type\":\"char\",\"model\":{\"name\":\"zombie\"}}]}");
        assertEquals(ImportText.of(ImportText.NO_MODEL_FILE, "t:zombie.miobject"), assertThrows(AssetException.class, () -> load("zombie.miobject")).getMessage());
        file("bad.mimodel", "{\"parts\":[{\"name\":\"x\",\"shapes\":[{\"type\":\"block\"}]}]}");
        assertThrows(AssetException.class, () -> load("bad.mimodel"));
    }

    // ---- What the creator reads ----

    @Test
    void everyProblemIsTranslated() throws IllegalAccessException {
        List<String> codes = List.of("de", "es", "fr", "ja", "pt_br", "zh_cn");
        Language language = new Language().addShipped(Language.class, "/blockgine/lang", codes);
        for (var field : ImportText.class.getFields()) {
            if (!Modifier.isStatic(field.getModifiers()) || field.getType() != String.class) continue;
            String text = (String) field.get(null);
            assertTrue(text.endsWith(": {0}"), text);
            for (String code : codes) {
                language.use(code);
                String said = language.sentence(ImportText.of(text, "t:a.glb"));
                assertNotEquals(ImportText.of(text, "t:a.glb"), said, code);
                assertTrue(said.endsWith(": t:a.glb"), said);
            }
        }
    }
}
