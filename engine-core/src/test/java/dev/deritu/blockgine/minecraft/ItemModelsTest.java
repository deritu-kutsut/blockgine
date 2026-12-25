package dev.deritu.blockgine.minecraft;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.asset.AssetException;
import dev.deritu.blockgine.asset.BakedMesh;
import dev.deritu.blockgine.asset.ModelData;
import dev.deritu.blockgine.minecraft.ItemModels.Place;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.zip.DeflaterOutputStream;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/** With files made here, in the format of Minecraft. */
class ItemModelsTest {
    private static final int RED = 0xFFFF0000, GREEN = 0xFF00FF00, BLUE = 0xFF0000FF, WHITE = 0xFFFFFFFF;
    private static final String CUBE = """
            "elements":[{"from":[0,0,0],"to":[16,16,16],"faces":{"up":{"texture":"#top"},"down":{"texture":"#side"},"north":{"texture":"#side"},
            "south":{"texture":"#side"},"west":{"texture":"#side"},"east":{"texture":"#side"}}}]""";

    private final Map<String, byte[]> files = new HashMap<>();
    private final ItemModels models = new ItemModels(files::get);

    private void text(String path, String json) {
        files.put(path, json.getBytes(StandardCharsets.UTF_8));
    }

    private void item(String name, String definition) {
        text("items/" + name + ".json", "{\"model\":" + definition + "}");
    }

    /** An item that is one model. */
    private void model(String name, String model) {
        item(name, "{\"type\":\"minecraft:model\",\"model\":\"minecraft:item/" + name + "\"}");
        text("models/item/" + name + ".json", model);
    }

    private void image(String name, int width, int... pixels) {
        files.put("textures/" + name + ".png", Sprite.encode(width, pixels.length / width, pixels));
    }

    private static boolean isMissing(ModelData model) {
        return model.textures.size() == 1 && model.textures.getFirst() == Sprite.MISSING.texture && !model.warnings.isEmpty();
    }

    @Test
    void takesFromItsParentsWhatItDoesNotSay() {
        text("models/block/base.json", "{\"display\":{\"ground\":{\"scale\":[0.25,0.25,0.25]},\"gui\":{\"scale\":[1,1,1]}},\"textures\":{\"top\":\"block/wrong\"}," + CUBE + "}");
        text("models/block/middle.json", "{\"parent\":\"minecraft:block/base\",\"textures\":{\"top\":\"#lid\",\"side\":\"block/red\"}}");
        model("box", "{\"parent\":\"block/middle\",\"textures\":{\"lid\":{\"sprite\":\"block/green\"}},\"display\":{\"gui\":{\"scale\":[0.5,0.5,0.5]}}}");
        image("block/red", 1, RED);
        image("block/green", 1, GREEN);
        ModelData model = models.model("minecraft:box");
        assertEquals(List.of(), model.warnings);
        assertEquals(12, model.triangleCount());
        assertEquals(Set.of("minecraft:textures/block/red.png", "minecraft:textures/block/green.png"), new HashSet<>(model.textures.stream().map(ModelData.Texture::name).toList()));
        BakedMesh mesh = new BakedMesh(model);
        assertTrue(mesh.min.equals(new Vector3f(-0.5f), 1e-5f) && mesh.max.equals(new Vector3f(0.5f), 1e-5f), "one block around the origin");
        assertEquals(new Matrix4f().scale(0.25f), models.placed("minecraft:box", Place.GROUND));
        assertEquals(new Matrix4f().scale(0.5f), models.placed("box", Place.GUI));
        assertSame(model, models.model("minecraft:box"));
        assertSame(models.icon("box", 16), models.icon("box", 16));
        // From the front only the red side is seen, half as large as the picture.
        int[] icon = Sprite.read("icon", models.icon("box", 16)).pixels;
        assertEquals(0, icon[0]);
        assertEquals(64, Arrays.stream(icon).filter(c -> c != 0).count());
        assertEquals(0xFF, icon[8 * 16 + 8] >>> 24);
        assertEquals(0, icon[8 * 16 + 8] & 0xFFFF);
    }

    @Test
    void turnsBoxesAndImages() {
        model("turned", """
                {"textures":{"t":"block/four"},"elements":[{"from":[7,0,0],"to":[9,16,16],"rotation":{"origin":[8,8,8],"axis":"y","angle":90},
                "faces":{"west":{"texture":"#t","rotation":90,"uv":[0,0,16,16]}}}]}""");
        image("block/four", 2, RED, GREEN, BLUE, WHITE);
        ModelData model = models.model("turned");
        ModelData.Primitive p = model.primitives.getFirst();
        BakedMesh mesh = new BakedMesh(model);
        // The side that looked to -X looks to +Z.
        assertEquals(1, p.normals()[2], 1e-5f);
        assertEquals(1 / 16f, mesh.min.z, 1e-5f);
        // Turned a quarter clockwise, the top left corner of the image is at the top right.
        for (int i = 0; i < 4; i++) {
            if (p.uvs()[i * 2] == 0 && p.uvs()[i * 2 + 1] == 0) assertTrue(p.positions()[i * 3] > 0.4f && p.positions()[i * 3 + 1] > 0.4f);
        }
        model("wide", """
                {"textures":{"t":"block/four"},"elements":[{"from":[0,0,8],"to":[16,16,8],"rotation":{"origin":[8,8,8],"axis":"y","angle":45,"rescale":true},
                "faces":{"north":{"texture":"#t"},"south":{"texture":"#t"}}}]}""");
        BakedMesh wide = new BakedMesh(models.model("wide"));
        assertEquals(0.5f, wide.max.x, 0.002f);
        assertEquals(0.5f, wide.max.z, 0.002f);
    }

    @Test
    void cutsWhatIsClearAndGivesThicknessToFlatItems() {
        text("models/item/generated.json", "{\"parent\":\"builtin/generated\",\"display\":{\"thirdperson_righthand\":{\"translation\":[1,3,1],\"rotation\":[0,-90,55]}}}");
        model("flat", "{\"parent\":\"item/generated\",\"textures\":{\"layer0\":\"item/three\"}}");
        image("item/three", 2, RED, GREEN, BLUE, 0);
        ModelData model = models.model("flat");
        BakedMesh mesh = new BakedMesh(model);
        assertEquals(1 / 16f, mesh.max.z - mesh.min.z, 1e-5f);
        // Two rectangles on each face, and eight edges of a pixel of which four join in pairs.
        assertEquals(2 * (4 + 6), model.triangleCount());
        int[] icon = Sprite.read("icon", models.icon("flat", 16)).pixels;
        assertEquals(RED, icon[0]);
        assertEquals(GREEN, icon[15]);
        assertEquals(BLUE, icon[15 * 16]);
        assertEquals(0, icon[15 * 16 + 15]);
        Matrix4f right = models.placed("flat", Place.RIGHT_HAND), left = models.placed("flat", Place.LEFT_HAND);
        assertEquals(1 / 16f, right.m30(), 1e-5f);
        assertEquals(-1 / 16f, left.m30(), 1e-5f);
        assertTrue(left.equals(new Matrix4f().scale(-1, 1, 1).mul(right).scale(-1, 1, 1), 1e-5f), "the left hand is the mirror of the right one");
        // What would be in the same place is apart.
        model("grass", "{\"textures\":{\"a\":\"block/solid\",\"b\":\"item/three\"},\"elements\":[{\"from\":[0,0,0],\"to\":[16,16,16],\"faces\":{\"up\":{\"texture\":\"#a\"}}},"
                + "{\"from\":[0,0,0],\"to\":[16,16,16],\"faces\":{\"up\":{\"texture\":\"#b\"}}}]}");
        image("block/solid", 1, WHITE);
        ModelData grass = models.model("grass");
        assertTrue(grass.primitives.get(1).positions()[1] > grass.primitives.get(0).positions()[1]);
    }

    @Test
    void tintsAsAnItemWithoutDataOfItsOwn() {
        String layers = "{\"parent\":\"builtin/generated\",\"textures\":{\"layer0\":\"item/white\",\"layer1\":\"item/dot\"}}";
        text("models/item/tinted.json", layers);
        item("tinted", "{\"type\":\"model\",\"model\":\"item/tinted\",\"tints\":[{\"type\":\"minecraft:dye\",\"default\":-6265536},{\"type\":\"minecraft:constant\",\"value\":[0,1,0]}]}");
        image("item/white", 2, WHITE, WHITE, WHITE, WHITE);
        image("item/dot", 2, WHITE, 0, 0, 0);
        int[] icon = Sprite.read("icon", models.icon("tinted", 16)).pixels;
        assertEquals(GREEN, icon[0]);
        assertEquals(0xFFA06540, icon[255]);
        text("models/item/leaf.json", "{\"textures\":{\"top\":\"item/white\",\"side\":\"item/white\"}," + CUBE.replace("\"#top\"", "\"#top\",\"tintindex\":0") + "}");
        item("leaf", "{\"type\":\"model\",\"model\":\"item/leaf\",\"tints\":[{\"type\":\"minecraft:grass\",\"temperature\":1,\"downfall\":0}]}");
        int[] map = new int[256 * 256];
        // Warm and dry is the bottom left corner.
        map[255 * 256] = BLUE;
        image("colormap/grass", 256, map);
        assertTrue(models.model("leaf").materials.stream().anyMatch(m -> m.red() == 0 && m.green() == 0 && m.blue() == 1));
        assertTrue(models.model("leaf").materials.stream().anyMatch(m -> m.red() == 1 && m.green() == 1 && m.blue() == 1));
    }

    @Test
    void choosesHowItIsAtRest() {
        for (String name : new String[] {"red", "green"}) {
            text("models/item/" + name + ".json", "{\"parent\":\"builtin/generated\",\"textures\":{\"layer0\":\"item/" + name + "\"}}");
            image("item/" + name, 1, name.equals("red") ? RED : GREEN);
        }
        String red = "{\"type\":\"minecraft:model\",\"model\":\"item/red\"}", green = "{\"type\":\"minecraft:model\",\"model\":\"item/green\"}";
        item("condition", "{\"type\":\"minecraft:condition\",\"property\":\"using_item\",\"on_true\":" + red + ",\"on_false\":" + green + "}");
        item("select", "{\"type\":\"minecraft:select\",\"property\":\"local_time\",\"cases\":[{\"when\":\"a\",\"model\":" + red + "}],\"fallback\":" + green + "}");
        item("range", "{\"type\":\"minecraft:range_dispatch\",\"property\":\"time\",\"entries\":[{\"threshold\":0.5,\"model\":" + red + "},{\"threshold\":0,\"model\":" + green + "}]}");
        item("pull", "{\"type\":\"minecraft:range_dispatch\",\"property\":\"pull\",\"entries\":[{\"threshold\":0.5,\"model\":" + red + "}],\"fallback\":" + green + "}");
        item("bundle", "{\"type\":\"minecraft:composite\",\"models\":[{\"type\":\"minecraft:empty\"},{\"type\":\"minecraft:bundle/selected_item\"}," + green + "]}");
        for (String name : new String[] {"condition", "select", "range", "pull", "bundle"}) assertEquals("minecraft:textures/item/green.png", models.model(name).textures.getFirst().name(), name);
        // One picture for the inventory and another one for the hand.
        item("spyglass", "{\"type\":\"minecraft:select\",\"property\":\"minecraft:display_context\",\"cases\":[{\"when\":[\"gui\",\"ground\"],\"model\":" + red + "}],\"fallback\":" + green + "}");
        assertEquals("minecraft:textures/item/green.png", models.model("spyglass").textures.getFirst().name());
        assertEquals(RED, Sprite.read("icon", models.icon("spyglass", 16)).pixels[100]);
        // A piece may be moved.
        item("moved", "{\"type\":\"minecraft:composite\",\"models\":[" + green + "," + red.replace("}", ",\"transformation\":{\"translation\":[0,0,1],\"scale\":[2,2,2]}}") + "]}");
        BakedMesh moved = new BakedMesh(models.model("moved"));
        assertEquals(1.5f, moved.max.x, 1e-4f);
        assertEquals(0.5f + 2 * 8.5f / 16, moved.max.z, 1e-4f);
    }

    @Test
    void drawsWhatMinecraftDrawsWithItsCode() {
        item("chest", "{\"type\":\"minecraft:special\",\"base\":\"item/chest\",\"model\":{\"type\":\"minecraft:chest\",\"texture\":\"minecraft:normal\"}}");
        text("models/item/chest.json", "{\"display\":{\"ground\":{\"scale\":[0.5,0.5,0.5]}}}");
        int[] pixels = new int[64 * 64];
        Arrays.fill(pixels, WHITE);
        image("entity/chest/normal", 64, pixels);
        BakedMesh chest = new BakedMesh(models.model("chest"));
        assertEquals(36, chest.model.triangleCount());
        // The lid closes over the edge of the box, so its sides are a bit out.
        assertTrue(chest.min.equals(new Vector3f(-7 / 16f, -0.5f, -7 / 16f), 5e-4f) && chest.max.equals(new Vector3f(7 / 16f, 6 / 16f, 0.5f), 5e-4f), chest.min + " " + chest.max);
        item("head", """
                {"type":"minecraft:special","base":"item/chest","model":{"type":"minecraft:head","kind":"creeper"},"transformation":{"left_rotation":[1,0,0,0],"translation":[0.5,0,0.5]}}""");
        image("entity/creeper/creeper", 64, Arrays.copyOf(pixels, 64 * 32));
        BakedMesh head = new BakedMesh(models.model("head"));
        assertEquals(-0.5f, head.min.y, 1e-5f);
        assertEquals(0, head.max.y, 1e-5f);
        // Worn, it covers the head of the player from the neck up.
        assertEquals(0, models.placed("head", Place.HEAD).transformPosition(new Vector3f(0, -0.5f, 0)).y, 1e-5f);
        item("other", "{\"type\":\"minecraft:special\",\"base\":\"item/chest\",\"model\":{\"type\":\"minecraft:future\"}}");
        assertTrue(isMissing(models.model("other")));
    }

    @Test
    void showsTheFirstPictureOfAnAnimation() {
        model("fire", "{\"parent\":\"builtin/generated\",\"textures\":{\"layer0\":\"item/fire\"}}");
        image("item/fire", 1, RED, GREEN, BLUE);
        text("textures/item/fire.png.mcmeta", "{\"animation\":{\"frames\":[{\"index\":2,\"time\":3},0]}}");
        assertEquals(BLUE, Sprite.read("icon", models.icon("fire", 4)).pixels[5]);
    }

    @Test
    void neverFailsWithBrokenFiles() {
        image("item/white", 1, WHITE);
        model("cycle", "{\"parent\":\"item/cycle\"}");
        model("textures", "{\"parent\":\"builtin/generated\",\"textures\":{\"layer0\":\"#a\",\"a\":\"#b\",\"b\":\"#a\"}}");
        model("huge", "{\"textures\":{\"t\":\"item/white\"},\"elements\":[{\"from\":[0,0,0],\"to\":[1e30,1e30,1e39],\"faces\":{\"up\":{\"texture\":\"#t\"}}}]}");
        model("nan", "{\"textures\":{\"t\":\"item/white\"},\"elements\":[{\"from\":[0,0,\"NaN\"],\"to\":[1,1,1],\"faces\":{\"up\":{\"texture\":\"#t\"}}}]}");
        model("many", "{\"elements\":[" + "{},".repeat(5000) + "{}]}");
        model("list", "[1,2,3]");
        model("cut", "{\"parent\":");
        model("deep", "[".repeat(200_000));
        model("escape", "{\"parent\":\"../../secret\"}");
        model("lost", "{\"parent\":\"item/nowhere\"}");
        model("nothing", "{\"parent\":\"builtin/generated\"}");
        item("strange", "{\"type\":\"minecraft:unknown\"}");
        item("nested", "{\"type\":\"condition\",\"on_false\":".repeat(300) + "{}" + "}".repeat(300));
        item("wide", "{\"type\":\"composite\",\"models\":[" + "{\"type\":\"model\",\"model\":\"item/nothing\"},".repeat(500) + "{}]}");
        item("empty", "{}");
        text("items/broken.json", "not json");
        for (String id : new String[] {"cycle", "textures", "huge", "nan", "many", "list", "cut", "deep", "escape", "lost", "nothing", "strange", "nested", "wide", "empty", "broken", "nowhere", "", "../x", "mod:thing",
                "UPPER", "x".repeat(100_000), null}) {
            String name = id == null || id.length() < 50 ? id : "long";
            ModelData model = models.model(id);
            model.validate();
            assertTrue(isMissing(model), name);
            for (Place place : Place.values()) assertTrue(models.placed(id, place).isFinite(), name);
            assertTrue(Arrays.stream(Sprite.read("icon", models.icon(id, 16)).pixels).anyMatch(c -> (c & 0xFFFFFF) != 0), name);
        }
        // A bad display does not take the model away.
        model("shown", "{\"parent\":\"builtin/generated\",\"textures\":{\"layer0\":\"item/white\"},\"display\":{\"gui\":{\"scale\":[1,2]},\"ground\":{\"scale\":[1e5,1,1],\"translation\":[1e5,0,0]}}}");
        assertFalse(isMissing(models.model("shown")));
        assertEquals(new Matrix4f(), models.placed("shown", Place.GUI));
        assertEquals(4, models.placed("shown", Place.GROUND).m00());
        assertEquals(16 * 16, Sprite.read("icon", models.icon("shown", 16)).pixels.length);
        assertEquals(1, Sprite.read("icon", models.icon("shown", -5)).width);
        assertEquals(512, Sprite.read("icon", models.icon("shown", Integer.MAX_VALUE)).width);
        // Without files at all.
        assertTrue(isMissing(new ItemModels(path -> null).model("minecraft:stone")));
        assertTrue(isMissing(new ItemModels(path -> {
            throw new IllegalStateException("closed");
        }).model("minecraft:stone")));
    }

    @Test
    void refusesDamagedImages() {
        byte[] good = Sprite.encode(2, 2, new int[] {RED, GREEN, 0x80123456, 0});
        assertArrayEquals(new int[] {RED, GREEN, 0x80123456, 0}, Sprite.read("good", good).pixels);
        for (int length = 0; length < good.length - 12; length++) {
            byte[] cut = Arrays.copyOf(good, length);
            assertThrows(AssetException.class, () -> Sprite.read("cut", cut));
        }
        byte[] bomb = good.clone();
        ByteBuffer.wrap(bomb).putInt(16, 1 << 30).putInt(20, 1 << 30);
        assertThrows(AssetException.class, () -> Sprite.read("bomb", bomb));
        byte[] negative = good.clone();
        ByteBuffer.wrap(negative).putInt(33, -5);
        assertThrows(AssetException.class, () -> Sprite.read("negative", negative));
        Random random = new Random(7);
        for (int i = 0; i < 3000; i++) {
            byte[] noisy = good.clone();
            for (int k = 0; k < 3; k++) noisy[random.nextInt(noisy.length)] = (byte) random.nextInt();
            try {
                Sprite.read("noisy", noisy);
            } catch (AssetException e) {
                // The only thing that may happen.
            }
        }
    }

    @Test
    void readsEveryKindOfPixel() throws Exception {
        // Two bits of grey, where one grey is clear. Java's reader gets both things wrong.
        assertArrayEquals(new int[] {0xFF000000, 0xFF555555, 0x00AAAAAA, 0xFFFFFFFF}, Sprite.read("grey", png(4, 2, 0, null, new byte[] {0, 2}, 0, 0b00011011)).pixels);
        assertArrayEquals(new int[] {0x80010203, 0xFF040506}, Sprite.read("palette", png(2, 1, 3, new byte[] {1, 2, 3, 4, 5, 6}, new byte[] {(byte) 0x80}, 0, 0b01000000)).pixels);
        assertArrayEquals(new int[] {0x20101010, 0x50303030}, Sprite.read("grey and alpha", png(2, 8, 4, null, null, 1, 0x10, 0x20, 0x20, 0x30)).pixels);
        assertArrayEquals(new int[] {0xFF010203}, Sprite.read("sixteen", png(1, 16, 2, null, null, 0, 1, 0, 2, 0, 3, 0)).pixels);
        assertThrows(AssetException.class, () -> Sprite.read("no palette", png(2, 1, 3, null, null, 0, 0)));
    }

    /** One row of pixels, with the byte of its filter first. */
    private static byte[] png(int width, int depth, int type, byte[] palette, byte[] clear, int... row) throws Exception {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        try (var out = new DeflaterOutputStream(data)) {
            for (int value : row) out.write(value);
        }
        ByteBuffer file = ByteBuffer.allocate(1000).putLong(0x89504E470D0A1A0AL);
        file.putInt(13).putInt(0x49484452).putInt(width).putInt(1).put((byte) depth).put((byte) type).put((byte) 0).put((byte) 0).put((byte) 0).putInt(0);
        if (palette != null) file.putInt(palette.length).putInt(0x504C5445).put(palette).putInt(0);
        if (clear != null) file.putInt(clear.length).putInt(0x74524E53).put(clear).putInt(0);
        file.putInt(data.size()).putInt(0x49444154).put(data.toByteArray()).putInt(0);
        return Arrays.copyOf(file.array(), file.position());
    }
}
