package dev.deritu.blockgine;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.render.ModelInstance;
import dev.deritu.blockgine.asset.Images;
import dev.deritu.blockgine.animation.AnimationClip;
import dev.deritu.blockgine.animation.Animator;
import dev.deritu.blockgine.animation.Pose;
import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.asset.AssetException;
import dev.deritu.blockgine.asset.BakedMesh;
import dev.deritu.blockgine.asset.GltfImporter;
import dev.deritu.blockgine.asset.ModelData;
import dev.deritu.blockgine.core.ResourceId;
import dev.deritu.blockgine.render.Camera;
import dev.deritu.blockgine.render.RenderQueue;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

class ModelTest {
    private final Map<String, byte[]> files = new HashMap<>();

    private ModelData load(String file) {
        AssetDatabase assets = new AssetDatabase();
        assets.mount("t", files::get);
        return assets.model(ResourceId.parse("t:" + file));
    }

    @Test
    void objWithQuadsNegativeIndicesAndColours() {
        files.put("m.mtl", "newmtl red\nKd 1 0 0\nnewmtl blue\nKd 0 0 1\n".getBytes());
        files.put("m.obj", "mtllib m.mtl\nv 0 0 0\nv 1 0 0\nv 1 1 0\nv 0 1 0\nusemtl red\nf 1 2 3 4\nusemtl blue\nf -4 -3 -2\n".getBytes());
        ModelData model = load("m.obj");
        assertEquals(3, model.triangleCount());
        BakedMesh mesh = new BakedMesh(model);
        assertEquals(2, mesh.parts.size());
        assertEquals(1, mesh.rest[5], 1e-5, "the normal is computed when the file has none");
        assertEquals(new Vector3f(1, 1, 0), mesh.max);
        files.put("plain.mtl", "newmtl a\nmap_Kd nowhere.png\n".getBytes());
        files.put("plain.obj", "mtllib plain.mtl\nv 0 0 0\nv 1 0 0\nv 1 1 0\nusemtl a\nf 1 2 3\n".getBytes());
        assertEquals(List.of("Missing texture nowhere.png"), load("plain.obj").warnings);
        files.put("bad.obj", "v 0 0 0\nf 1 2 3\n".getBytes());
        assertThrows(AssetException.class, () -> load("bad.obj"));
        files.put("escape.obj", "mtllib ../secret.mtl\nv 0 0 0\n".getBytes());
        assertThrows(AssetException.class, () -> load("escape.obj"));
    }

    private static String triangleGltf(int positionCount) {
        ByteBuffer data = ByteBuffer.allocate(42).order(ByteOrder.LITTLE_ENDIAN);
        for (float f : new float[] {0, 0, 0, 1, 0, 0, 0, 1, 0}) data.putFloat(f);
        for (int i : new int[] {0, 1, 2}) data.putShort((short) i);
        return """
                {"asset":{"version":"2.0"},"scene":0,"scenes":[{"nodes":[1]}],
                 "nodes":[{"name":"child","mesh":0,"translation":[0,2,0]},{"name":"root","children":[0],"translation":[5,0,0]}],
                 "meshes":[{"primitives":[{"attributes":{"POSITION":0},"indices":1}]}],
                 "accessors":[{"bufferView":0,"componentType":5126,"count":%d,"type":"VEC3"},{"bufferView":1,"componentType":5123,"count":3,"type":"SCALAR"}],
                 "bufferViews":[{"buffer":0,"byteLength":36},{"buffer":0,"byteOffset":36,"byteLength":6}],
                 "buffers":[{"byteLength":42,"uri":"data:application/octet-stream;base64,%s"}]}""".formatted(positionCount, Base64.getEncoder().encodeToString(data.array()));
    }

    @Test
    void gltfAppliesTheHierarchyAndRejectsBadData() {
        files.put("a.gltf", triangleGltf(3).getBytes());
        BakedMesh mesh = new BakedMesh(load("a.gltf"));
        assertEquals(new Vector3f(5, 2, 0), mesh.min);
        files.put("b.gltf", triangleGltf(400_000_000).getBytes());
        assertThrows(AssetException.class, () -> load("b.gltf"));
        files.put("material.gltf", triangleGltf(3).replace("\"attributes\"", "\"material\":7,\"attributes\"").getBytes());
        assertThrows(AssetException.class, () -> load("material.gltf"));
        files.put("stride.gltf", triangleGltf(3).replace("\"byteLength\"", "\"byteStride\":0,\"byteLength\"").getBytes());
        assertThrows(AssetException.class, () -> load("stride.gltf"));
        files.put("c.glb", new byte[] {1, 2, 3});
        assertThrows(AssetException.class, () -> load("c.glb"));
        files.put("d.gltf", "not json".getBytes());
        assertThrows(AssetException.class, () -> load("d.gltf"));
    }

    private static ModelData bone() {
        ModelData model = new ModelData("m");
        model.nodes.add(new ModelData.Node("tip", 1, new Vector3f(0, 1, 0), new Quaternionf(), new Vector3f(1)));
        model.nodes.add(new ModelData.Node("arm", -1, new Vector3f(), new Quaternionf(), new Vector3f(1)));
        return model;
    }

    /** A file with one node that moves over a cubic curve. {@code output} is the accessor with the values. */
    private static ModelData curve(float[] numbers, String output) {
        java.nio.ByteBuffer bytes = java.nio.ByteBuffer.allocate(numbers.length * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        for (float number : numbers) bytes.putFloat(number);
        String json = """
                {"asset":{"version":"2.0"},"nodes":[{"name":"n"}],
                 "buffers":[{"byteLength":%d,"uri":"data:;base64,%s"}],"bufferViews":[{"buffer":0,"byteLength":%d}],
                 "accessors":[{"bufferView":0,"componentType":5126,"type":"SCALAR","count":2},%s],
                 "animations":[{"samplers":[{"input":0,"output":1,"interpolation":"CUBICSPLINE"}],"channels":[{"sampler":0,"target":{"node":0,"path":"translation"}}]}]}
                """.formatted(bytes.capacity(), java.util.Base64.getEncoder().encodeToString(bytes.array()), bytes.capacity(), output);
        return new GltfImporter().load("curve", json.getBytes(java.nio.charset.StandardCharsets.UTF_8), path -> null);
    }

    private static float x(ModelData model, float time) {
        Pose pose = new Pose(model);
        pose.sample(model.clips.getFirst(), time);
        return pose.world()[0].m30();
    }

    /** Two bones, a triangle whose tip follows the upper one, and a clip that raises it. */
    @Test
    void gltfWithASkeletonBendsWithItsBones() {
        ByteBuffer data = ByteBuffer.allocate(36 + 12 + 48 + 128 + 8 + 24).order(ByteOrder.LITTLE_ENDIAN);
        for (float f : new float[] {0, 0, 0, 1, 0, 0, 0, 1, 0}) data.putFloat(f);
        for (int joint : new int[] {0, 0, 1}) data.put((byte) joint).put(new byte[3]);
        for (int i = 0; i < 3; i++) for (float f : new float[] {1, 0, 0, 0}) data.putFloat(f);
        // From the model to each bone at rest. The upper one is a metre up.
        for (float up : new float[] {0, -1}) for (float f : new float[] {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, up, 0, 1}) data.putFloat(f);
        for (float f : new float[] {0, 1, 0, 1, 0, 0, 3, 0}) data.putFloat(f);
        String file = """
                {"asset":{"version":"2.0"},"scene":0,"scenes":[{"nodes":[0,1]}],
                 "nodes":[{"name":"figure","mesh":0,"skin":0},{"name":"lower","children":[2]},{"name":"upper","translation":[0,1,0]}],
                 "skins":[{"joints":[1,2],"inverseBindMatrices":3}],
                 "meshes":[{"primitives":[{"attributes":{"POSITION":0,"JOINTS_0":1,"WEIGHTS_0":2}}]}],
                 "accessors":[{"bufferView":0,"componentType":5126,"count":3,"type":"VEC3"},{"bufferView":1,"componentType":5121,"count":3,"type":"VEC4"},
                  {"bufferView":2,"componentType":5126,"count":3,"type":"VEC4"},{"bufferView":3,"componentType":5126,"count":2,"type":"MAT4"},
                  {"bufferView":4,"componentType":5126,"count":2,"type":"SCALAR","min":[0],"max":[1]},{"bufferView":5,"componentType":5126,"count":2,"type":"VEC3"}],
                 "bufferViews":[{"buffer":0,"byteLength":36},{"buffer":0,"byteOffset":36,"byteLength":12},{"buffer":0,"byteOffset":48,"byteLength":48},
                  {"buffer":0,"byteOffset":96,"byteLength":128},{"buffer":0,"byteOffset":224,"byteLength":8},{"buffer":0,"byteOffset":232,"byteLength":24}],
                 "animations":[{"name":"grow","channels":[{"sampler":0,"target":{"node":2,"path":"translation"}}],"samplers":[{"input":4,"output":5}]}],
                 "buffers":[{"byteLength":256,"uri":"data:application/octet-stream;base64,%s"}]}""".formatted(Base64.getEncoder().encodeToString(data.array()));
        files.put("bones.gltf", file.getBytes());
        ModelData model = load("bones.gltf");
        assertEquals(1, model.skins.size());
        BakedMesh mesh = new BakedMesh(model);
        assertEquals(new Vector3f(1, 1, 0), mesh.max);
        Pose pose = new Pose(model);
        pose.sample(model.clip("grow"), 1);
        float[] out = new float[mesh.vertexCount * BakedMesh.STRIDE];
        mesh.deform(pose.world(), pose.shapes(), out);
        float top = 0, side = 0;
        for (int i = 0; i < mesh.vertexCount; i++) {
            top = Math.max(top, out[i * BakedMesh.STRIDE + 1]);
            side = Math.max(side, out[i * BakedMesh.STRIDE]);
        }
        assertEquals(3, top, 1e-4f, "the tip goes with the upper bone");
        assertEquals(1, side, 1e-4f, "and the rest stays");
        files.put("lost.gltf", file.replace("\"joints\":[1,2]", "\"joints\":[1,9]").getBytes());
        assertThrows(AssetException.class, () -> load("lost.gltf"));
    }

    @Test
    void materialsSayHowTheyReflect() throws Exception {
        var image = new java.awt.image.BufferedImage(4, 4, java.awt.image.BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < 16; i++) image.setRGB(i % 4, i / 4, 0x0033FF);
        var png = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(image, "png", png);
        String gltf = """
                {"asset":{"version":"2.0"},"images":[{"uri":"data:image/png;base64,%s"},{"uri":"data:image/png;base64,AAAA"}],"textures":[{"source":0},{"source":1},{}],"materials":[
                {"pbrMetallicRoughness":{"metallicFactor":0,"roughnessFactor":0.3}},{},
                {"pbrMetallicRoughness":{"metallicFactor":0.5,"metallicRoughnessTexture":{"index":0}}},
                {"pbrMetallicRoughness":{"metallicRoughnessTexture":{"index":1}}},
                {"pbrMetallicRoughness":{"metallicRoughnessTexture":{"index":2}}}]}""".formatted(java.util.Base64.getEncoder().encodeToString(png.toByteArray()));
        var model = new GltfImporter().load("m", gltf.getBytes(java.nio.charset.StandardCharsets.UTF_8), path -> null);
        float[][] expected = {{0.3f, 0}, {1, 1}, {1, 0.5f}, {1, 0}, {1, 0}};
        for (int i = 0; i < 5; i++) {
            assertEquals(expected[i][0], model.materials.get(i).roughness(), 0.01f, "roughness " + i);
            assertEquals(expected[i][1], model.materials.get(i).metallic(), 0.01f, "metal " + i);
        }
        assertEquals(new ModelData.Maps(-1, 1, 0, -1, 0, 0, 0), model.materials.get(2).maps(), "its image multiplies both later");
        assertEquals(4, model.warnings.size(), "for each image, that it is not used and that it has no average either");
    }

    @Test
    void cubicCurvesAndSparseAccessorsFollowTheSpecification() {
        // From x = 0 to x = 8 in two seconds, with the tangents of x = t cubed: 0 at the start and 12 at the end.
        float[] whole = {0, 2, 0, 0, 0, 0, 0, 0, 0, 0, 0, 12, 0, 0, 8, 0, 0, 0, 0, 0};
        String output = "{\"bufferView\":0,\"byteOffset\":8,\"componentType\":5126,\"type\":\"VEC3\",\"count\":6";
        for (float t : new float[] {0, 0.5f, 1, 1.7f, 2, 3}) assertEquals(Math.pow(Math.min(t, 2), 3), x(curve(whole, output + "}"), t), 1e-4);
        // The same curve: all zeros but elements 3 and 4. The places come after the numbers.
        float[] few = {0, 2, 12, 0, 0, 8, 0, 0, Float.intBitsToFloat(3 | 4 << 16)};
        String sparse = "{\"componentType\":5126,\"type\":\"VEC3\",\"count\":6,\"sparse\":{\"count\":%d,\"indices\":{\"bufferView\":0,\"byteOffset\":%d,\"componentType\":5123},\"values\":{\"bufferView\":0,\"byteOffset\":8}}}";
        for (float t : new float[] {0, 0.5f, 1.7f}) assertEquals(t * t * t, x(curve(few, sparse.formatted(2, 32)), t), 1e-4);
        few[8] = Float.intBitsToFloat(3 | 6 << 16);
        assertThrows(AssetException.class, () -> curve(few, sparse.formatted(2, 32)), "element 6 does not exist");
        assertThrows(AssetException.class, () -> curve(few, sparse.formatted(2, 34)), "past the end");
        assertThrows(AssetException.class, () -> curve(few, sparse.formatted(7, 0)), "more changes than elements");
        assertThrows(AssetException.class, () -> curve(whole, output.replace("6", "5") + "}"), "a curve without its last tangent");
    }

    private static AnimationClip slide(String name, float to) {
        return new AnimationClip(name, List.of(new AnimationClip.Channel("arm", AnimationClip.Target.TRANSLATION, new float[] {0, 1}, new float[] {0, 0, 0, to, 0, 0}, false)));
    }

    @Test
    void animatorBlendsLoopsAndFiresMarkers() {
        List<String> heard = new ArrayList<>();
        boolean[] go = {false};
        Animator animator = new Animator(bone()).state("a", slide("a", 1), true, 1).state("b", slide("b", 10), false, 1)
                .marker("a", 0.5f, "step").transition("b", "a", 0, 1, () -> go[0]);
        animator.onMarker(heard::add);
        animator.update(0.4f);
        assertEquals(0.4f, animator.world()[0].m30(), 1e-5, "the child listed first still follows its parent");
        assertEquals(1, animator.world()[0].m31(), 1e-5);
        animator.update(0.8f);
        assertEquals(0.2f, animator.world()[1].m30(), 1e-5);
        assertEquals(List.of("step"), heard);
        animator.play("b", 0.2f, false);
        animator.update(0.1f);
        assertEquals((0.2f + 1) / 2, animator.world()[1].m30(), 1e-4, "half way through the fade");
        animator.update(5);
        assertTrue(animator.finished());
        assertEquals(10, animator.world()[1].m30(), 1e-4);
        go[0] = true;
        animator.update(0.1f);
        assertEquals("a", animator.current());
    }

    @Test
    void queueSharesTexturesAndTransforms() {
        files.put("m.obj", "v 0 0 0\nv 1 0 0\nv 0 1 0\nf 1 2 3\n".getBytes());
        BakedMesh mesh = new BakedMesh(load("m.obj"));
        RenderQueue queue = new RenderQueue();
        for (int i = 0; i < 2000; i++) queue.add(mesh, new Matrix4f().translation(i, 0, 0));
        assertEquals(1, queue.batches().size());
        var batch = queue.batches().get(RenderQueue.PLAIN);
        assertEquals(6000, batch.vertexCount());
        assertEquals(1999f, batch.vertices().getFloat(1999 * 3 * dev.deritu.blockgine.render.VertexBatch.VERTEX_SIZE));
        assertEquals(5999, batch.indices().getInt(5999 * 4));
        assertEquals(127, batch.vertices().get(26), "normal towards +Z");
        queue.clear();
        assertEquals(0, batch.indexCount());
    }

    /** A triangle with an image, over one bone. */
    private static ModelData painted(byte[] image, String... bones) {
        ModelData model = new ModelData("painted");
        for (String name : bones) model.nodes.add(new ModelData.Node(name, -1, new Vector3f(), new Quaternionf(), new Vector3f(1)));
        model.add(new ModelData.Texture("image", image));
        model.materials.add(new ModelData.Material("paint", 1, 1, 1, 1, 0, 0, false));
        model.primitives.add(new ModelData.Primitive(0, -1, 0, new float[] {0, 0, 0, 1, 0, 0, 0, 1, 0}, new float[] {0, 0, 1, 0, 0, 1, 0, 0, 1}, new float[6], new int[] {0, 1, 2}, null, null));
        return model;
    }

    @Test
    void queueTellsPixelArtApartAndForgetsWhatIsNotDrawn() {
        BakedMesh soft = new BakedMesh(painted(new byte[] {1, 2}, "bone")), sharp = new BakedMesh(painted(new byte[] {1, 2}, "bone").crisp());
        RenderQueue queue = new RenderQueue(), room = new RenderQueue(queue);
        queue.add(soft, new Matrix4f());
        queue.add(sharp, new Matrix4f());
        room.add(sharp, new Matrix4f());
        assertEquals(2, queue.batches().size());
        String key = room.batches().keySet().iterator().next();
        assertTrue(RenderQueue.crisp(key));
        assertEquals(1, queue.batches().keySet().stream().filter(RenderQueue::crisp).count());
        for (int i = 0; i < 1000; i++) {
            queue.clear();
            queue.add(soft, new Matrix4f());
        }
        assertEquals(1, queue.batches().size());
        assertNull(queue.texture(key));
        assertNotNull(room.texture(key), "the rooms keep theirs");
        queue.add(sharp, new Matrix4f());
        assertNotNull(queue.texture(key));
    }

    @Test
    void queueHasThePicturesOfWhatMayAppear() {
        BakedMesh later = new BakedMesh(painted(new byte[] {1, 2}, "bone").crisp());
        RenderQueue queue = new RenderQueue();
        queue.expect(later);
        assertTrue(queue.batches().isEmpty());
        String key = queue.expected().keySet().iterator().next();
        assertNotNull(queue.texture(key));
        queue.add(later, new Matrix4f());
        assertEquals(queue.expected().keySet(), queue.batches().keySet(), "it is known by the same name");
    }

    @Test
    void anotherModelGoesOnWithTheAnimation() {
        ModelInstance first = new ModelInstance(new BakedMesh(painted(new byte[] {1}, "body", "hand")));
        first.animator.state("wave", slide("wave", 1), true, 1);
        first.animator.update(0.5f);
        BakedMesh other = new BakedMesh(painted(new byte[] {2}, "body", "hand")), wrong = new BakedMesh(painted(new byte[] {2}, "body"));
        assertSame(first.animator, first.changed(other).animator);
        assertThrows(IllegalArgumentException.class, () -> first.changed(wrong));
    }

    @Test
    void cameraProjectsAndPicks() {
        Camera camera = new Camera();
        camera.target.set(3, 0, 4);
        camera.yaw = 0.3f;
        Vector3f centre = camera.project(new Vector3f(3, 0, 4), 800, 600);
        assertEquals(400, centre.x, 0.01);
        assertEquals(300, centre.y, 0.01);
        Vector3f world = new Vector3f(6, 0, 2), pixel = camera.project(world, 800, 600), back = camera.pointOnPlane(pixel.x, pixel.y, 800, 600, 0);
        assertEquals(0, back.distance(world), 0.01);
        assertTrue(camera.project(new Vector3f(3, 0, -4), 800, 600).y < 300, "further away is higher on the screen");
    }

    private static byte[] picture(String format, int width, int height) throws Exception {
        var image = new java.awt.image.BufferedImage(width, height, java.awt.image.BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) image.setRGB(x, y, 0xE02010);
        var out = new java.io.ByteArrayOutputStream();
        assertTrue(javax.imageio.ImageIO.write(image, format, out));
        return out.toByteArray();
    }

    @Test
    void readsPngAndJpegWithinTheLimit() throws Exception {
        for (String format : new String[] {"png", "jpg"}) {
            byte[] file = picture(format, 40, 24);
            assertEquals(40, Images.side(file));
            assertEquals(format.equals("jpg"), Images.isJpeg(file));
            int pixel = Images.read(file, 64, 0).getRGB(20, 12);
            assertEquals(0xE0, pixel >> 16 & 255, 6);
            assertEquals(0x10, pixel & 255, 6);
            assertThrows(java.io.IOException.class, () -> Images.read(file, 32, 0), "too big");
            assertThrows(java.io.IOException.class, () -> Images.read(java.util.Arrays.copyOf(file, 30), 64, 0), "cut short");
        }
        assertEquals(0, Images.side(new byte[] {1, 2, 3}));
    }

    private static ModelData shaped(String targets, int weights) {
        // A triangle, two shapes (up by 2, right by 4), two times and two weights for each time.
        float[] numbers = {0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 2, 0, 0, 2, 0, 0, 2, 0, 4, 0, 0, 4, 0, 0, 4, 0, 0, 0, 1, 0, 0, 1, 0.5f};
        ByteBuffer bytes = ByteBuffer.allocate(numbers.length * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (float number : numbers) bytes.putFloat(number);
        String vec = "{\"bufferView\":0,\"byteOffset\":%d,\"componentType\":5126,\"type\":\"VEC3\",\"count\":3}";
        String json = """
                {"asset":{"version":"2.0"},"nodes":[{"name":"n","mesh":0}],"meshes":[{"weights":[0.5,0],"primitives":[{"attributes":{"POSITION":0},"targets":%s}]}],
                 "buffers":[{"byteLength":132,"uri":"data:;base64,%s"}],"bufferViews":[{"buffer":0,"byteLength":132}],
                 "accessors":[%s,%s,%s,{"bufferView":0,"byteOffset":108,"componentType":5126,"type":"SCALAR","count":2},
                 {"bufferView":0,"byteOffset":116,"componentType":5126,"type":"SCALAR","count":%d}],
                 "animations":[{"name":"blend","samplers":[{"input":3,"output":4}],"channels":[{"sampler":0,"target":{"node":0,"path":"weights"}}]}]}
                """.formatted(targets, Base64.getEncoder().encodeToString(bytes.array()), vec.formatted(0), vec.formatted(36), vec.formatted(72), weights);
        ModelData model = new GltfImporter().load("s", json.getBytes(java.nio.charset.StandardCharsets.UTF_8), path -> null);
        model.validate();
        return model;
    }

    @Test
    void shapeKeysMoveTheVertices() {
        ModelData model = shaped("[{\"POSITION\":1},{\"POSITION\":2}]", 4);
        assertTrue(model.warnings.isEmpty(), model.warnings.toString());
        BakedMesh mesh = new BakedMesh(model);
        assertEquals(1, mesh.rest[1], 1e-5, "half of the first shape, from the file");
        ModelInstance playing = ModelInstance.playing(mesh, "Blend");
        assertNull(ModelInstance.playing(mesh, "other"));
        playing.animator.update(0.5f);
        float[] out = new float[mesh.rest.length];
        mesh.deform(playing.animator.world(), playing.animator.shapes(), out);
        assertEquals(1, out[0], 1e-5, "a quarter of 4");
        assertEquals(1, out[1], 1e-5, "half of 2");
        assertEquals(1, mesh.rest[1], 1e-5, "the mesh itself stays");
        Pose a = new Pose(model), b = new Pose(model);
        a.sample(model.clips.getFirst(), 0);
        b.sample(model.clips.getFirst(), 1);
        a.blend(b, 0.25f);
        assertEquals(0.25f, a.shapes()[0][0], 1e-5);
        assertEquals(0.125f, a.shapes()[0][1], 1e-5);
        assertEquals(1, b.shapes()[0][0], 1e-5);
    }

    @Test
    void brokenShapeKeysAreRejected() {
        assertThrows(AssetException.class, () -> shaped("[{\"POSITION\":3}]", 4), "a shape with other vertices");
        assertThrows(AssetException.class, () -> shaped("[{\"POSITION\":1}]", 1), "fewer weights than keys");
        // More weights than shapes are harmless.
        new BakedMesh(shaped("[{\"POSITION\":1}]", 4));
    }

    @Test
    void theShadowOfALampFadesBeforeAnotherTakesItsPlace() {
        var rig = new dev.deritu.blockgine.render.LightRig();
        for (int i = 0; i < 6; i++) rig.points.add(new dev.deritu.blockgine.render.LightRig.Point(i * 4, 0, 0, 8, 1, 1, 1));
        float[] before = null;
        var known = new HashMap<Float, Float>();
        for (float x = 0; x <= 20; x += 0.05f) {
            Vector3f at = new Vector3f(x, 0, 0);
            var nearest = rig.nearest(at);
            float[] shadows = rig.shadows(nearest, at);
            var now = new HashMap<Float, Float>();
            for (var point : rig.points) now.put(point.x(), 0f);
            for (int i = 0; i < shadows.length; i++) now.put(nearest.get(i).x(), shadows[i]);
            for (float lamp : now.keySet()) if (!known.isEmpty()) assertEquals(known.get(lamp), now.get(lamp), 0.1f, "lamp " + lamp + " at " + x);
            known = now;
        }
        rig.points.subList(2, 6).clear();
        assertArrayEquals(new float[] {1, 1, 0, 0}, rig.shadows(rig.nearest(new Vector3f()), new Vector3f()));
    }
}
