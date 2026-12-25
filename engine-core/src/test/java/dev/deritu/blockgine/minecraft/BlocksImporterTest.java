package dev.deritu.blockgine.minecraft;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.asset.AssetException;
import dev.deritu.blockgine.asset.BakedMesh;
import dev.deritu.blockgine.asset.ModelData;
import dev.deritu.blockgine.core.ResourceId;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.stream.Collectors;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/** With files made here, in the format of Minecraft. */
class BlocksImporterTest {
    private static final int RED = 0xFFFF0000, GREEN = 0xFF00FF00, BLUE = 0xFF0000FF;

    private final Map<String, byte[]> files = new HashMap<>();
    private final MinecraftModels minecraft = new MinecraftModels() {
        @Override
        public byte[] read(String path) {
            return files.get(path);
        }

        @Override
        public Part mob(String layer) {
            return null;
        }

        @Override
        public int version() {
            return packs;
        }
    };
    private int packs;
    private final BlocksImporter importer = new BlocksImporter(() -> minecraft);

    BlocksImporterTest() {
        cube("red", RED);
        cube("green", GREEN);
        block("red", "{\"variants\":{\"\":{\"model\":\"block/red\"}}}");
        block("green", "{\"variants\":{\"\":{\"model\":\"block/green\"}}}");
    }

    private void text(String path, String json) {
        files.put(path, json.getBytes(StandardCharsets.UTF_8));
    }

    private void block(String id, String states) {
        text("blockstates/" + id + ".json", states);
    }

    private void box(String name, String from, String to, String faces) {
        text("models/block/" + name + ".json", "{\"textures\":{\"all\":\"block/" + name + "\"},\"elements\":[{\"from\":" + from + ",\"to\":" + to + ",\"faces\":{" + faces + "}}]}");
    }

    private void cube(String name, int color) {
        box(name, "[0,0,0]", "[16,16,16]", List.of("down", "up", "north", "south", "west", "east").stream().map(s -> "\"" + s + "\":{\"texture\":\"#all\",\"cullface\":\"" + s + "\"}").collect(Collectors.joining(",")));
        files.put("textures/block/" + name + ".png", Sprite.encode(1, 1, new int[] {color}));
    }

    private ModelData load(String json) {
        ModelData model = importer.load("test", json.getBytes(StandardCharsets.UTF_8), null);
        model.validate();
        return model;
    }

    private ModelData blocks(String blocks) {
        return load("{\"blocks\":[" + blocks + "]}");
    }

    @Test
    void otherResourcePacksMakeOtherModels() {
        AssetDatabase assets = new AssetDatabase();
        assets.extensions().minecraft = minecraft;
        assets.mount("test", path -> "{\"blocks\":[{\"id\":\"red\",\"at\":[0,0,0]}]}".getBytes(StandardCharsets.UTF_8));
        ResourceId id = ResourceId.parse("test:wall.blocks");
        ModelData before = assets.model(id);
        assertSame(before, assets.model(id));
        cube("red", BLUE);
        packs++;
        ModelData after = assets.model(id);
        assertFalse(Arrays.equals(before.textures.getFirst().bytes(), after.textures.getFirst().bytes()));
        assertSame(after, assets.model(id));
    }

    private void refuses(String json) {
        assertThrows(AssetException.class, () -> load(json), json);
    }

    private static void bounds(ModelData model, float x0, float y0, float z0, float x1, float y1, float z1) {
        BakedMesh mesh = new BakedMesh(model);
        assertEquals(0, mesh.min.distance(new Vector3f(x0, y0, z0)), 1e-4f, "from " + mesh.min);
        assertEquals(0, mesh.max.distance(new Vector3f(x1, y1, z1)), 1e-4f, "to " + mesh.max);
    }

    @Test
    void facesBetweenFullBlocksAreNotMade() {
        ModelData one = blocks("{\"id\":\"red\",\"at\":[-0.5,0,-0.5]}");
        assertEquals(12, one.triangleCount());
        assertEquals(List.of(), one.warnings);
        bounds(one, -0.5f, 0, -0.5f, 0.5f, 1, 0.5f);
        assertEquals(2 * (2 * 3 + 2 * 4 + 3 * 4) * 2, blocks("{\"id\":\"red\",\"at\":[0,0,0],\"size\":[2,3,4]}").triangleCount());
        assertEquals(20, blocks("{\"id\":\"red\",\"at\":[0,0,0]},{\"id\":\"green\",\"at\":[1,0,0]}").triangleCount(), "also between two entries");
        assertEquals(24, blocks("{\"id\":\"red\",\"at\":[0,0,0]},{\"id\":\"green\",\"at\":[1.5,0,0]}").triangleCount(), "they do not touch");
        assertEquals(24, blocks("{\"id\":\"red\",\"at\":[0,0,0]},{\"id\":\"green\",\"at\":[1,0,0],\"turn\":[0,45,0]}").triangleCount(), "nor one that is turned");
        assertEquals(10, blocks("{\"id\":\"red\",\"at\":[0,0,0],\"hide\":[\"down\"]}").triangleCount());
    }

    @Test
    void aBlockWithHolesHidesNothing() {
        cube("leaves", RED);
        files.put("textures/block/leaves.png", Sprite.encode(2, 1, new int[] {GREEN, 0}));
        block("leaves", "{\"variants\":{\"\":{\"model\":\"block/leaves\"}}}");
        // The side of the red one is seen through the leaves, but not the one of the leaves that touches it.
        assertEquals(22, blocks("{\"id\":\"red\",\"at\":[0,0,0]},{\"id\":\"leaves\",\"at\":[1,0,0]}").triangleCount());
    }

    @Test
    void theStateChoosesTheModelAndItsTurn() {
        box("slab", "[0,0,0]", "[16,8,16]", "\"up\":{\"texture\":\"#all\"},\"north\":{\"texture\":\"#all\"}");
        box("side", "[0,0,0]", "[16,16,4]", "\"north\":{\"texture\":\"#all\"},\"south\":{\"texture\":\"#all\"},\"up\":{\"texture\":\"#all\"}");
        for (String name : List.of("slab", "side")) files.put("textures/block/" + name + ".png", Sprite.encode(1, 1, new int[] {BLUE}));
        block("thing", "{\"variants\":{\"type=low\":{\"model\":\"block/slab\"},\"type=high\":{\"model\":\"block/slab\",\"x\":180},\"facing=north,type=side\":{\"model\":\"block/side\"},\"facing=east,type=side\":{\"model\":\"block/side\",\"y\":90}}}");
        bounds(blocks("{\"id\":\"thing\",\"state\":\"type=low\",\"at\":[0,0,0]}"), 0, 0, 0, 1, 0.5f, 1);
        bounds(blocks("{\"id\":\"thing\",\"state\":\"type=high\",\"at\":[0,0,0]}"), 0, 0.5f, 0, 1, 1, 1);
        bounds(blocks("{\"id\":\"thing\",\"state\":\"type=side, facing=north\",\"at\":[0,0,0]}"), 0, 0, 0, 1, 1, 0.25f);
        bounds(blocks("{\"id\":\"minecraft:thing\",\"state\":\"facing=east,type=side\",\"at\":[0,0,0]}"), 0.75f, 0, 0, 1, 1, 1);
    }

    @Test
    void aBlockIsMadeOfTheCasesThatFit() {
        box("post", "[6,0,6]", "[10,16,10]", "\"up\":{\"texture\":\"#all\"},\"north\":{\"texture\":\"#all\"},\"west\":{\"texture\":\"#all\"},\"east\":{\"texture\":\"#all\"},\"south\":{\"texture\":\"#all\"}");
        box("arm", "[6,0,0]", "[10,16,6]", "\"up\":{\"texture\":\"#all\"},\"west\":{\"texture\":\"#all\"}");
        for (String name : List.of("post", "arm")) files.put("textures/block/" + name + ".png", Sprite.encode(1, 1, new int[] {BLUE}));
        block("fence", """
                {"multipart":[{"apply":{"model":"block/post"}},{"when":{"north":"true"},"apply":{"model":"block/arm"}},
                {"when":{"OR":[{"east":"low|tall"},{"AND":[{"north":"false"},{"south":"true"}]}]},"apply":{"model":"block/arm","y":90}}]}""");
        bounds(blocks("{\"id\":\"fence\",\"at\":[0,0,0]}"), 0.375f, 0, 0.375f, 0.625f, 1, 0.625f);
        bounds(blocks("{\"id\":\"fence\",\"state\":\"north=true\",\"at\":[0,0,0]}"), 0.375f, 0, 0, 0.625f, 1, 0.625f);
        bounds(blocks("{\"id\":\"fence\",\"state\":\"north=true,east=tall\",\"at\":[0,0,0]}"), 0.375f, 0, 0, 1, 1, 0.625f);
        bounds(blocks("{\"id\":\"fence\",\"state\":\"north=false,south=true\",\"at\":[0,0,0]}"), 0.375f, 0, 0.375f, 1, 1, 0.625f);
    }

    @Test
    void theTextureStaysStillWithUvlock() {
        cube("face", RED);
        block("free", "{\"variants\":{\"\":{\"model\":\"block/face\",\"y\":90}}}");
        block("locked", "{\"variants\":{\"\":{\"model\":\"block/face\",\"y\":90,\"uvlock\":true}}}");
        block("plain", "{\"variants\":{\"\":{\"model\":\"block/face\"}}}");
        assertEquals(top("plain"), top("locked"));
        assertNotEquals(top("plain"), top("free"));
    }

    /** What texture each corner of the upper side has. */
    private Map<String, String> top(String id) {
        BakedMesh mesh = new BakedMesh(blocks("{\"id\":\"" + id + "\",\"at\":[0,0,0]}"));
        Map<String, String> corners = new HashMap<>();
        for (int i = 0; i < mesh.vertexCount * BakedMesh.STRIDE; i += BakedMesh.STRIDE) {
            float[] v = mesh.rest;
            if (v[i + 4] > 0.9f) corners.put(Math.round(v[i]) + " " + Math.round(v[i + 2]), Math.round(v[i + 6]) + " " + Math.round(v[i + 7]));
        }
        assertEquals(4, corners.size());
        return corners;
    }

    @Test
    void aMixIsSpreadByPlaceAndAlwaysTheSame() {
        String wall = "{\"mix\":[{\"id\":\"red\",\"weight\":3},{\"id\":\"green\"}],\"at\":[-8,0,0],\"size\":[16,16,1]}";
        ModelData model = blocks(wall);
        assertEquals(2, model.textures.size());
        int[] triangles = new int[2];
        model.primitives.forEach(p -> triangles[model.materials.get(p.material()).texture()] += p.indices().length / 3);
        Arrays.sort(triangles);
        float part = triangles[0] / (float) model.triangleCount();
        assertTrue(part > 0.15f && part < 0.35f, "one of four: " + part);
        assertArrayEquals(new BakedMesh(model).rest, new BakedMesh(blocks(wall)).rest);
    }

    @Test
    void partsTurnAroundTheirPivotAndClipsMoveThem() {
        ModelData model = load("""
                {"parts":[{"name":"base","blocks":[{"id":"red","at":[0,0,0]}]},{"name":"lid","parent":"base","pivot":[0,1,0],"blocks":[{"id":"green","at":[0,1,0],"scale":0.5}]}],
                "clips":[{"name":"spin","part":"lid","seconds":2,"turn":360,"rise":0.5}]}""");
        assertEquals(new Vector3f(0, 1, 0), model.nodes.get(model.nodeIndex("lid")).translation());
        bounds(model, 0, 0, 0, 1, 1.5f, 1);
        assertEquals(2, model.clip("spin").duration());
    }

    @Test
    void whatIsUnknownIsSeenAndSaid() {
        ModelData model = blocks("{\"id\":\"nothing\",\"at\":[0,0,0]}");
        assertEquals(12, model.triangleCount());
        assertFalse(model.warnings.isEmpty());
        block("loop", "{\"variants\":{\"\":{\"model\":\"block/loop\"}}}");
        text("models/block/loop.json", "{\"parent\":\"block/loop\"}");
        block("odd", "{\"variants\":[1,2],\"multipart\":{\"when\":7}}");
        for (String id : List.of("loop", "odd", "../../secret")) {
            try {
                assertFalse(blocks("{\"id\":\"" + id + "\",\"at\":[0,0,0]}").warnings.isEmpty(), id);
            } catch (AssetException e) {
                // It may also say that it is no name.
            }
        }
    }

    @Test
    void hostileFilesAreRefused() {
        for (String wrong : List.of("", "[]", "{}", "{\"blocks\":7}", "{\"parts\":[]}", "{\"parts\":[{\"name\":\"a\",\"parent\":\"b\",\"blocks\":[]}]}", "{\"parts\":[{\"name\":\"a\"},{\"name\":\"a\"}]}",
                "{\"parts\":[{\"name\":\"a\",\"pivot\":[1e30,0,0]}]}", "{\"parts\":[{\"name\":\"a\"}],\"clips\":[{\"part\":\"b\",\"seconds\":1}]}", "{\"parts\":[{\"name\":\"a\"}],\"clips\":[{\"part\":\"a\",\"seconds\":0}]}")) refuses(wrong);
        for (String wrong : List.of("\"size\":[100,100,100]", "\"size\":[0,1,1]", "\"size\":[1,1]", "\"size\":[1e9,1e9,1e9]", "\"scale\":0", "\"scale\":1e9", "\"at\":[1000,0,0]", "\"at\":[\"a\",0,0]",
                "\"turn\":[1e40,0,0]", "\"tint\":\"red\"", "\"hide\":[\"inside\"]", "\"state\":\"open\"", "\"mix\":[]")) refuses("{\"blocks\":[{\"id\":\"red\"," + wrong + "}]}");
        String box = "{\"id\":\"red\",\"at\":[0,0,0],\"size\":[16,16,16]}";
        refuses("{\"blocks\":[" + box + "," + box + "," + box + "]}");
        refuses("{\"parts\":[" + "{},".repeat(64) + "{}]}");
        refuses("[".repeat(100_000));
        refuses("{\"blocks\":[]}" + " ".repeat(1 << 20));
    }

    @Test
    void damagedFilesNeverBreakAnything() {
        byte[] good = "{\"parts\":[{\"name\":\"a\",\"pivot\":[0,1,0],\"blocks\":[{\"id\":\"red\",\"state\":\"a=b\",\"at\":[0,0,0],\"size\":[2,1,1],\"turn\":[0,45,0]}]}],\"clips\":[{\"part\":\"a\",\"seconds\":1,\"turn\":90}]}".getBytes(StandardCharsets.UTF_8);
        Random random = new Random(7);
        for (int i = 0; i < 4000; i++) {
            byte[] bad = good.clone();
            for (int k = 0; k < 3; k++) bad[random.nextInt(bad.length)] = (byte) (32 + random.nextInt(95));
            try {
                importer.load("bad", bad, null).validate();
            } catch (AssetException e) {
                assertTrue(e.getMessage().startsWith("bad"), e.getMessage());
            }
        }
    }

    @Test
    void withoutMinecraftThereAreBoxesOfTheSameSize() {
        AssetDatabase assets = new AssetDatabase();
        ModelData one = assets.model(ResourceId.parse("minecraft:block/stone.blocks"));
        bounds(one, -0.5f, 0, -0.5f, 0.5f, 1, 0.5f);
        assertEquals(List.of(), one.warnings);
        assertTrue(one.textures.isEmpty());
        assertEquals(2, new BakedMesh(assets.model(ResourceId.parse("minecraft:block/oak_door.blocks"))).max.y, 1e-4f, "both halves");
        for (String no : List.of("block/stone.png", "stone.blocks", "block/a/b.blocks", "block/\"},{.blocks", "block/.blocks")) assertNull(BlocksImporter.file(no), no);
    }

    @Test
    void anotherMinecraftIsReadAgain() {
        MinecraftModels[] now = {MinecraftModels.NONE};
        BlocksImporter changing = new BlocksImporter(() -> now[0]);
        byte[] file = "{\"blocks\":[{\"id\":\"red\",\"at\":[0,0,0]}]}".getBytes(StandardCharsets.UTF_8);
        assertTrue(changing.load("a", file, null).textures.isEmpty());
        now[0] = minecraft;
        assertEquals(1, changing.load("a", file, null).textures.size());
    }

    /** How high the faces that look up are, one per face. */
    private static List<Integer> tops(ModelData model) {
        java.util.ArrayList<Integer> tops = new java.util.ArrayList<>();
        for (ModelData.Primitive p : model.primitives) for (int i = 0; i < p.positions().length; i += 12) if (p.normals()[i + 1] > 0.9f) tops.add(Math.round(p.positions()[i + 1] * 10_000));
        java.util.Collections.sort(tops);
        return tops;
    }

    @Test
    void facesThatCoverAPartOfAnotherAreOverIt() {
        ModelData half = importer.load("half", "{\"blocks\":[{\"id\":\"red\",\"at\":[0,0,0]},{\"id\":\"green\",\"at\":[0.5,0,0]},{\"id\":\"red\",\"at\":[3,0,0]},{\"id\":\"green\",\"at\":[4,0,0]}]}".getBytes(StandardCharsets.UTF_8), null);
        assertEquals(List.of(10_000, 10_000, 10_000, 10_004), tops(half), "only the one that covers another");
    }
}
