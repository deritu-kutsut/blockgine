package dev.deritu.blockgine.asset;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.deritu.blockgine.fabric.Exhibits;
import dev.deritu.blockgine.render.RenderQueue;
import dev.deritu.blockgine.render.VertexBatch;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import javax.imageio.ImageIO;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/** The images of a material that say more than its colour. */
class MaterialsTest {
    private static ModelData changed(java.util.function.Consumer<JsonObject> change) {
        JsonObject file = JsonParser.parseString(new String(Exhibits.materials(), StandardCharsets.UTF_8)).getAsJsonObject();
        change.accept(file);
        return Exhibits.read(file.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static JsonObject material(JsonObject file, int index) {
        return file.getAsJsonArray("materials").get(index).getAsJsonObject();
    }

    private static String png(int width, int height, int type, int... pixels) {
        try {
            var image = new BufferedImage(width, height, type);
            for (int i = 0; i < width * height; i++) image.setRGB(i % width, i / width, pixels[i % pixels.length]);
            var out = new ByteArrayOutputStream();
            ImageIO.write(image, "png", out);
            return "data:image/png;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    @Test
    void gltfKeepsItsImages() {
        ModelData model = Exhibits.read(Exhibits.materials());
        assertEquals(List.of(), model.warnings);
        assertEquals(new ModelData.Maps(0, 1, -1, -1, 0, 0, 0), model.materials.get(0).maps());
        assertEquals(new ModelData.Maps(-1, 1, 1, -1, 0, 0, 0), model.materials.get(1).maps());
        assertEquals(new ModelData.Maps(-1, 1, -1, 2, 1, 1, 1), model.materials.get(2).maps());
        assertEquals(new ModelData.Maps(0, 1, 1, 2, 1, 1, 1), model.materials.get(3).maps());
        assertNull(model.materials.get(4).maps());
        assertEquals(1, model.materials.get(1).metallic(), "the image multiplies it");
        assertEquals(0, model.materials.get(2).emissive(), "only its image shines");
        for (ModelData.Primitive p : model.primitives) assertEquals(p.material() == 0 || p.material() == 3, p.tangents() != null);
    }

    /** The right of the image and its top, as they come out of the tangents, against how the image really lies. */
    private static void checkTangents(ModelData.Primitive p) {
        int checked = 0;
        for (int i = 0; i < p.indices().length; i += 3) {
            int[] v = {p.indices()[i], p.indices()[i + 1], p.indices()[i + 2]};
            Vector3f[] at = new Vector3f[3];
            for (int k = 0; k < 3; k++) at[k] = new Vector3f(p.positions()[v[k] * 3], p.positions()[v[k] * 3 + 1], p.positions()[v[k] * 3 + 2]);
            float u1 = p.uvs()[v[1] * 2] - p.uvs()[v[0] * 2], v1 = p.uvs()[v[1] * 2 + 1] - p.uvs()[v[0] * 2 + 1], u2 = p.uvs()[v[2] * 2] - p.uvs()[v[0] * 2], v2 = p.uvs()[v[2] * 2 + 1] - p.uvs()[v[0] * 2 + 1], area = u1 * v2 - u2 * v1;
            Vector3f a = at[1].sub(at[0]), b = at[2].sub(at[0]);
            if (a.cross(b, new Vector3f()).length() < 1e-5f) continue;
            Vector3f right = new Vector3f(a).mul(v2).sub(new Vector3f(b).mul(v1)).div(area).normalize(), top = new Vector3f(b).mul(u1).sub(new Vector3f(a).mul(u2)).div(-area).normalize();
            for (int each : v) {
                Vector3f tangent = new Vector3f(p.tangents()[each * 4], p.tangents()[each * 4 + 1], p.tangents()[each * 4 + 2]), normal = new Vector3f(p.normals()[each * 3], p.normals()[each * 3 + 1], p.normals()[each * 3 + 2]);
                // At the poles of a ball the image turns around.
                if (Math.abs(normal.y) > 0.95f) continue;
                assertTrue(tangent.dot(right) > 0.9f, "right " + tangent + " and not " + right);
                assertTrue(normal.cross(tangent, new Vector3f()).mul(p.tangents()[each * 4 + 3]).dot(top) > 0.9f, "the top of the image");
                checked++;
            }
        }
        assertTrue(checked >= 6, "checked " + checked);
    }

    @Test
    void tangentsFollowTheImage() {
        ModelData model = Exhibits.read(Exhibits.materials());
        for (ModelData.Primitive p : model.primitives) if (p.tangents() != null) checkTangents(p);
        ModelData.Primitive wall = model.primitives.getLast();
        assertEquals(8, wall.vertexCount(), "the line where the image turns back is there twice");
        int mirrored = 0;
        for (int v = 0; v < 8; v++) if (wall.tangents()[v * 4 + 3] < 0) mirrored++;
        assertEquals(4, mirrored);
        assertEquals(6, Tangents.with(new ModelData.Primitive(0, -1, 0, new float[18], new float[18], new float[12], new int[] {0, 1, 2}, null, null, null), false).vertexCount(), "without a size nothing breaks");
    }

    @Test
    void theOnesOfTheFileWin() {
        ModelData model = changed(file -> {
            JsonObject attributes = file.getAsJsonArray("meshes").get(0).getAsJsonObject().getAsJsonArray("primitives").get(5).getAsJsonObject().getAsJsonObject("attributes");
            // Any four numbers for each of its six vertices. The positions of a ball are more than enough.
            JsonObject accessor = JsonParser.parseString("{\"bufferView\":0,\"componentType\":5126,\"type\":\"VEC4\",\"count\":6}").getAsJsonObject();
            file.getAsJsonArray("accessors").add(accessor);
            attributes.addProperty("TANGENT", file.getAsJsonArray("accessors").size() - 1);
        });
        ModelData.Primitive wall = model.primitives.getLast(), ball = model.primitives.getFirst();
        assertEquals(6, wall.vertexCount());
        for (int i = 0; i < 24; i++) assertEquals(ball.positions()[i], wall.tangents()[i]);
    }

    @Test
    void imagesThatCannotBeUsedChangeNothingElse() {
        ByteBuffer huge = ByteBuffer.wrap(Base64.getDecoder().decode(png(2, 2, BufferedImage.TYPE_INT_RGB, 0xFFFFFF).split(",")[1]));
        huge.putInt(16, 5000);
        String large = "data:image/png;base64," + Base64.getEncoder().encodeToString(huge.array());
        String gif = "data:image/gif;base64," + Base64.getEncoder().encodeToString("GIF89a, or something like it, that nobody reads".getBytes(StandardCharsets.UTF_8));
        for (String bad : List.of(large, gif, "data:image/png;base64,AAAA")) {
            ModelData model = changed(file -> file.getAsJsonArray("images").get(0).getAsJsonObject().addProperty("uri", bad));
            assertNull(model.materials.get(0).maps(), bad);
            assertEquals(new ModelData.Maps(-1, 1, 1, 2, 1, 1, 1), model.materials.get(3).maps());
            assertFalse(model.warnings.isEmpty());
        }
        // Without the image of roughness and metal, not all of it is metal.
        ModelData model = changed(file -> file.getAsJsonArray("images").get(1).getAsJsonObject().addProperty("uri", gif));
        assertEquals(0, model.materials.get(1).metallic());
        for (String number : List.of("-1", "99", "\"x\"")) {
            model = changed(file -> material(file, 0).getAsJsonObject("normalTexture").add("index", JsonParser.parseString(number)));
            assertNull(model.materials.get(0).maps(), number);
        }
        model = changed(file -> material(file, 0).getAsJsonObject("normalTexture").addProperty("texCoord", 1));
        assertNull(model.materials.get(0).maps());
        model = changed(file -> material(file, 0).getAsJsonObject("normalTexture").addProperty("scale", 0));
        assertNull(model.materials.get(0).maps());
    }

    @Test
    void anImageThatDoesNotFitIsRefusedEachTime() {
        // Only the size is read here, so the beginning of the file is enough.
        java.nio.ByteBuffer png = java.nio.ByteBuffer.allocate(33).put(new byte[] {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10}).putInt(13).put("IHDR".getBytes(StandardCharsets.US_ASCII)).putInt(4096).putInt(4096).put(new byte[] {8, 2, 0, 0, 0});
        String large = "data:image/png;base64," + java.util.Base64.getEncoder().encodeToString(png.array());
        ModelData model = changed(file -> {
            var images = file.getAsJsonArray("images");
            var textures = file.getAsJsonArray("textures");
            var materials = file.getAsJsonArray("materials");
            int first = textures.size();
            for (int i = 0; i < 6; i++) {
                textures.add(JsonParser.parseString("{\"source\":" + images.size() + "}"));
                images.add(JsonParser.parseString("{\"uri\":\"" + large + "\"}"));
            }
            for (int texture : new int[] {0, 1, 2, 3, 4, 4, 5, 4, 0}) materials.add(JsonParser.parseString("{\"name\":\"large\",\"normalTexture\":{\"index\":" + (first + texture) + "}}"));
        });
        List<ModelData.Material> added = model.materials.stream().filter(m -> m.name().equals("large")).toList();
        long used = added.stream().limit(5).filter(m -> m.maps() != null).count();
        assertTrue(used >= 3 && used < 5, used + " fit");
        for (int i = 4; i < 8; i++) assertNull(added.get(i).maps(), "number " + i);
        assertNotNull(added.get(8).maps(), "the ones that are in go on");
    }

    @Test
    void theStrengthOfTheLightCountsWithoutAnImageToo() {
        ModelData model = changed(file -> file.getAsJsonArray("materials").add(JsonParser.parseString(
                "{\"name\":\"dim\",\"emissiveFactor\":[1,1,1],\"extensions\":{\"KHR_materials_emissive_strength\":{\"emissiveStrength\":0.25}}}")));
        assertEquals(0.25f, model.materials.getLast().emissive());
    }

    private static byte[] detail(RenderQueue queue, String key, int vertex) {
        byte[] out = new byte[8];
        queue.batches().get(key).details().get(vertex * VertexBatch.DETAIL_SIZE, out);
        return out;
    }

    @Test
    void theRendererGetsImagesAndWhatEachVertexNeeds() {
        ModelData model = changed(file -> {
            material(file, 0).getAsJsonObject("normalTexture").addProperty("scale", 0.5);
            material(file, 2).add("emissiveFactor", JsonParser.parseString("[1,0.5,0]"));
        });
        BakedMesh mesh = new BakedMesh(model);
        RenderQueue queue = new RenderQueue();
        queue.add(mesh, mesh.rest, new Matrix4f().scaling(2), -1, 0);
        List<String> keys = List.copyOf(queue.batches().keySet());
        assertEquals(5, keys.size());
        String studs = keys.get(0), gold = keys.get(1), light = keys.get(2);
        assertTrue(queue.images(studs)[1].endsWith(RenderQueue.NORMALS) && queue.images(studs)[2] == null && queue.images(studs)[3] == null);
        assertTrue(queue.images(gold)[1] == null && queue.images(gold)[2].endsWith(RenderQueue.SURFACE));
        assertTrue(queue.images(light)[3].endsWith(RenderQueue.LIGHT));
        for (String key : keys.subList(0, 4)) for (String image : queue.images(key)) if (image != null && !image.isEmpty()) assertNotNull(queue.texture(image));
        assertEquals(RenderQueue.PLAIN, keys.get(4));
        assertNull(queue.images(keys.get(4)));
        assertNull(queue.batches().get(keys.get(4)).details(), "without images nothing changes");
        byte[] bump = detail(queue, studs, 400);
        assertEquals(127, Math.sqrt(bump[0] * bump[0] + bump[1] * bump[1] + bump[2] * bump[2]), 2);
        assertEquals(16, bump[3], "half as strong");
        assertEquals(3, detail(queue, gold, 0)[7]);
        assertArrayEquals(new byte[] {0, 0, 0, 0, (byte) 255, (byte) 128, 0, 0}, detail(queue, light, 0));
        // Seen in a mirror, the top of the image goes to the other side of its right.
        queue.clear();
        queue.add(mesh, mesh.rest, new Matrix4f().scaling(-1, 1, 1), -1, 0, 0.5f, -1);
        assertEquals(-16, detail(queue, studs, 400)[3]);
        assertEquals(2, detail(queue, gold, 0)[7], "the roughness of the scene counts for all of the model");
    }

    @Test
    void whatIsNotDrawnForAWhileIsForgotten() {
        BakedMesh mesh = new BakedMesh(Exhibits.read(Exhibits.materials()));
        RenderQueue queue = new RenderQueue();
        queue.add(mesh, mesh.rest, new Matrix4f(), -1, 0);
        String image = queue.images(queue.batches().keySet().iterator().next())[1];
        for (int i = 0; i < 700; i++) queue.clear();
        assertTrue(queue.batches().isEmpty());
        assertNull(queue.texture(image));
        queue.add(mesh, mesh.rest, new Matrix4f(), -1, 0);
        assertNotNull(queue.texture(image));
        queue = new RenderQueue();
        queue.expect(mesh);
        assertNotNull(queue.texture(image), "a model that may appear has its images ready");
    }

    @Test
    void greyImagesOfNumbersStayAsTheyAre() throws Exception {
        var image = new BufferedImage(2, 1, BufferedImage.TYPE_BYTE_GRAY);
        image.getRaster().setSample(0, 0, 0, 128);
        image.getRaster().setSample(1, 0, 0, 20);
        assertArrayEquals(new int[] {0xFF808080, 0xFF141414}, Images.numbers(image));
    }

    private static ModelData blockbench(String format, String group) {
        String file = """
                {"meta":{"model_format":"%s"},"resolution":{"width":16,"height":16},
                 "texture_groups":[{"uuid":"g","name":"m","is_material":true}],
                 "textures":[{"uuid":"a","name":"color","group":"%s","pbr_channel":"color","source":"%s"},{"uuid":"b","name":"n","group":"g","pbr_channel":"normal","source":"%s"},
                  {"uuid":"c","name":"mer","group":"g","pbr_channel":"mer","source":"%s"}],
                 "elements":[{"uuid":"e","name":"cube","from":[0,0,0],"to":[16,16,16],"origin":[0,0,0],"faces":{"north":{"uv":[0,0,16,16],"texture":0},"up":{"uv":[16,0,0,16],"texture":0}}}],
                 "outliner":["e"]}""".formatted(format, group, png(2, 1, BufferedImage.TYPE_INT_ARGB, 0xFFFF8040), png(1, 1, BufferedImage.TYPE_INT_RGB, 0x8080FF), png(2, 1, BufferedImage.TYPE_INT_RGB, 0xFF0040, 0x00FF80));
        return new BlockbenchImporter().load("m.bbmodel", file.getBytes(StandardCharsets.UTF_8), path -> null);
    }

    @Test
    void blockbenchMaterialsBringThemToo() throws Exception {
        ModelData model = blockbench("free", "g");
        assertEquals(List.of(), model.warnings);
        ModelData.Material material = model.materials.getFirst();
        ModelData.Maps maps = material.maps();
        assertEquals(1, maps.normal());
        assertEquals(1, material.metallic());
        BufferedImage surface = ImageIO.read(new ByteArrayInputStream(model.textures.get(maps.surface()).bytes())), light = ImageIO.read(new ByteArrayInputStream(model.textures.get(maps.emissive()).bytes()));
        assertEquals(0xFF0040FF, surface.getRGB(0, 0), "metal, not very rough");
        assertEquals(0xFF008000, surface.getRGB(1, 0));
        assertEquals(0xFF000000, light.getRGB(0, 0));
        assertEquals(0xFFFF8040, light.getRGB(1, 0), "as bright as its colour");
        for (ModelData.Primitive p : model.primitives) checkTangents(p);
        ModelData.Primitive bedrock = blockbench("bedrock", "g").primitives.getFirst();
        for (int v = 0; v < bedrock.vertexCount(); v++) assertEquals(-model.primitives.getFirst().tangents()[v * 4 + 3], bedrock.tangents()[v * 4 + 3]);
        assertNull(blockbench("free", "").materials.getFirst().maps(), "a texture alone is as before");
        assertEquals(0.5f, blockbench("free", "").materials.getFirst().roughness());
    }

    private static int uses(ModelData model, int material) {
        RenderQueue queue = new RenderQueue();
        queue.add(new BakedMesh(model), new Matrix4f(), -1, -1, 0);
        int found = 0;
        for (var entry : queue.batches().entrySet()) {
            String[] images = queue.images(entry.getKey());
            ModelData.Maps maps = model.materials.get(material).maps();
            if (images != null && images[2] != null && maps != null) found = entry.getValue().details().get(7) & 255;
        }
        return found;
    }

    @Test
    void occlusionSharesTheImageOfRoughness() {
        ModelData model = Exhibits.read(Exhibits.occluded());
        assertEquals(List.of(), model.warnings);
        ModelData.Maps none = model.materials.get(0).maps(), half = model.materials.get(1).maps(), whole = model.materials.get(2).maps(), own = model.materials.get(3).maps();
        assertEquals(0, none.occlusion());
        assertEquals(0.5f, half.occlusion());
        assertEquals(1, whole.occlusion());
        assertEquals(none.surface(), whole.surface(), "one image for both");
        assertNotEquals(none.surface(), own.surface());
        // Two images become one: the grooves in red and the roughness of the other one in green.
        int[] made = pixels(model.textures.get(own.surface()));
        assertEquals(128 * 128, made.length);
        assertEquals(0x20B000, made[0] & 0xFFFFFF);
        assertEquals(0xFFB000, made[16 * 128 + 16] & 0xFFFFFF);
        assertTrue(own.shines());
    }

    private static int[] pixels(ModelData.Texture texture) {
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(texture.bytes()));
            return image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth());
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    @Test
    void occlusionAloneDoesNotMakeMetal() {
        // The marks of the vertices: its roughness and metal are those of the material, and the other six bits are how strong the image is.
        ModelData model = changed(file -> {
            for (var each : file.getAsJsonArray("materials")) for (String name : List.of("normalTexture", "emissiveTexture")) each.getAsJsonObject().remove(name);
            for (var each : file.getAsJsonArray("materials")) if (each.getAsJsonObject().has("pbrMetallicRoughness")) each.getAsJsonObject().getAsJsonObject("pbrMetallicRoughness").remove("metallicRoughnessTexture");
            material(file, 0).add("occlusionTexture", JsonParser.parseString("{\"index\":1,\"strength\":0.5}"));
        });
        assertFalse(model.materials.get(0).maps().shines());
        assertEquals(32 << 2, uses(model, 0));
        for (String strength : List.of("0", "-3", "1e99")) {
            ModelData other = changed(file -> material(file, 4).add("occlusionTexture", JsonParser.parseString("{\"index\":1,\"strength\":" + strength + "}")));
            assertNull(other.materials.get(4).maps(), strength);
        }
        ModelData strong = changed(file -> material(file, 4).add("occlusionTexture", JsonParser.parseString("{\"index\":1,\"strength\":40}")));
        assertEquals(1, strong.materials.get(4).maps().occlusion());
    }

    @Test
    void occlusionThatCannotBeReadLeavesTheRest() {
        ModelData model = changed(file -> {
            JsonObject bad = new JsonObject();
            bad.addProperty("uri", "data:image/png;base64,AAAA");
            file.getAsJsonArray("images").add(bad);
            file.getAsJsonArray("textures").add(JsonParser.parseString("{\"source\":" + (file.getAsJsonArray("images").size() - 1) + "}"));
            material(file, 1).add("occlusionTexture", JsonParser.parseString("{\"index\":" + (file.getAsJsonArray("textures").size() - 1) + "}"));
        });
        assertEquals(new ModelData.Maps(-1, 1, 1, -1, 0, 0, 0), model.materials.get(1).maps());
        assertFalse(model.warnings.isEmpty());
    }
}
