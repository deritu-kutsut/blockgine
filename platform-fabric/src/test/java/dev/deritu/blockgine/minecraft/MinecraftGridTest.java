package dev.deritu.blockgine.minecraft;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.asset.BakedMesh;
import dev.deritu.blockgine.asset.ModelData;
import dev.deritu.blockgine.blocks.BlockPiece;
import dev.deritu.blockgine.blocks.StructureFile;
import dev.deritu.blockgine.render.RenderQueue;
import dev.deritu.blockgine.render.VertexBatch;
import dev.deritu.blockgine.scene.BlockGrid;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/** Grids of blocks drawn with the files of the real Minecraft. With {@code -Dblockgine.sheets=folder} it leaves pictures there. */
class MinecraftGridTest {
    private static final String SHEETS = System.getProperty("blockgine.sheets");
    private static final MinecraftModels MINECRAFT = new MinecraftModels() {
        @Override
        public byte[] read(String path) {
            try (InputStream in = MinecraftGridTest.class.getResourceAsStream("/assets/minecraft/" + path)) {
                return in == null ? null : in.readAllBytes();
            } catch (IOException e) {
                return null;
            }
        }

        @Override
        public Part mob(String layer) {
            return null;
        }
    };

    private final Scene scene = new Scene();
    private final BlockGrid grid = new BlockGrid();
    private final GridView view = new GridView(new GridMesher(() -> MINECRAFT));

    MinecraftGridTest() {
        scene.create("grid").add(grid);
    }

    /** Frames until everything is made. */
    private int finish(Vector3f eye) throws InterruptedException {
        long end = System.nanoTime() + 60_000_000_000L;
        int frames = 0;
        do {
            view.update(scene, eye, 400);
            frames++;
            assertTrue(System.nanoTime() < end, "it never ends");
            Thread.sleep(1);
        } while (!view.ready());
        view.update(scene, eye, 400);
        return frames;
    }

    private static int triangles(List<RenderQueue> queues) {
        return queues.stream().flatMap(queue -> queue.batches().values().stream()).mapToInt(batch -> batch.indexCount() / 3).sum();
    }

    /** What the card would get, as a model. */
    private static BakedMesh baked(List<RenderQueue> queues) {
        ModelData model = new ModelData("grid");
        model.nodes.add(new ModelData.Node("root", -1, new Vector3f(), new Quaternionf(), new Vector3f(1)));
        for (RenderQueue queue : queues) queue.batches().forEach((key, batch) -> {
            ByteBuffer vertices = batch.vertices();
            IntBuffer indices = batch.indices().asIntBuffer();
            Map<Integer, Integer> materials = new HashMap<>();
            Map<Integer, java.util.ArrayList<Integer>> byColor = new HashMap<>();
            for (int i = 0; i < indices.remaining(); i++) byColor.computeIfAbsent(vertices.getInt(indices.get(i) * VertexBatch.VERTEX_SIZE + 20), c -> new java.util.ArrayList<>()).add(indices.get(i));
            int texture = model.textures.size();
            model.add(queue.texture(key));
            byColor.forEach((color, all) -> {
                float[] positions = new float[all.size() * 3], normals = new float[all.size() * 3], uvs = new float[all.size() * 2];
                int[] order = new int[all.size()];
                for (int i = 0; i < order.length; i++) {
                    int at = all.get(i) * VertexBatch.VERTEX_SIZE;
                    order[i] = i;
                    for (int k = 0; k < 3; k++) {
                        positions[i * 3 + k] = vertices.getFloat(at + k * 4);
                        normals[i * 3 + k] = vertices.get(at + 24 + k) / 127f;
                    }
                    uvs[i * 2] = vertices.getFloat(at + 12);
                    uvs[i * 2 + 1] = vertices.getFloat(at + 16);
                }
                model.primitives.add(new ModelData.Primitive(0, -1, model.materials.size(), positions, normals, uvs, order, null, null));
                model.materials.add(new ModelData.Material("m" + model.materials.size(), (color & 255) / 255f, (color >> 8 & 255) / 255f, (color >> 16 & 255) / 255f, 1, texture, 0, false, 1, 0));
            });
        });
        return new BakedMesh(model);
    }

    /** A square picture of the cube of {@code size} metres around a place. */
    private void sheet(String name, Vector3f middle, float size, float yaw, float pitch) throws IOException {
        sheet(name, view.queues(), middle, size, yaw, pitch);
    }

    private static void sheet(String name, List<RenderQueue> queues, Vector3f middle, float size, float yaw, float pitch) throws IOException {
        if (SHEETS == null) return;
        Raster raster = new Raster(900, 2);
        BakedMesh mesh = baked(queues);
        raster.draw(mesh, mesh.rest, new Matrix4f().scale(1 / size).rotateX(pitch).rotateY(yaw).translate(-middle.x, -middle.y, -middle.z), false, Map.of());
        int[] pixels = raster.pixels();
        for (int i = 0; i < pixels.length; i++) pixels[i] = Raster.over(pixels[i], 0xFFFFFF, 1, 0xFF7090B0);
        Files.createDirectories(Path.of(SHEETS));
        Files.write(Path.of(SHEETS, name + ".png"), Sprite.encode(900, 900, pixels));
    }

    /** Water and lava that are more than a picture, with the pictures of Minecraft in motion. */
    @Test
    void aPoolToSwimIn() throws Exception {
        fill(0, 0, 0, 11, 4, 9, "stone_bricks");
        fill(1, 1, 1, 6, 4, 8, "water");
        fill(8, 2, 1, 10, 4, 8, "lava");
        fill(5, 1, 3, 6, 3, 5, "sandstone");
        for (int y = 1; y < 6; y++) grid.set(1, y, 4, "minecraft:ladder[facing=east]");
        fill(-3, 0, 0, -1, 0, 9, "water");
        grid.swimAndClimb = true;
        finish(new Vector3f());
        LiquidSheet sheet = LiquidSheet.read(MINECRAFT);
        Sprite all = Sprite.read("all", sheet.texture.bytes());
        assertTrue(all.width == 16 + 32 + 16 + 32 && all.height >= 20 * 16, all.width + " x " + all.height);
        dev.deritu.blockgine.render.Camera camera = new dev.deritu.blockgine.render.Camera();
        camera.target.set(5, 3, 4);
        camera.yaw = 0.6f;
        camera.pitch = 0.8f;
        camera.distance = 20;
        RenderQueue moving = new RenderQueue();
        sheet.draw(moving, view.liquids(), camera, 0, 40);
        int still = triangles(List.of(moving));
        assertTrue(still > 2 * (6 * 8 + 3 * 8) - 20 && still < 600, still + " triangles");
        java.util.List<RenderQueue> seen = new java.util.ArrayList<>(view.queues());
        seen.add(moving);
        if (SHEETS != null) sheet("pool", seen, new Vector3f(4, 2, 4), 18, -0.6f, 0.8f);
        // The same place with other frames.
        RenderQueue later = new RenderQueue();
        sheet.draw(later, view.liquids(), camera, 0.5f, 40);
        assertNotEquals(moving.batches().values().iterator().next().vertices(), later.batches().values().iterator().next().vertices());
    }

    private void fill(int x0, int y0, int z0, int x1, int y1, int z1, String name) {
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) grid.set(x, y, z, name == null ? null : "minecraft:" + name);
    }

    @Test
    void facesBetweenBlocksAreLeftOutAlsoAcrossSections() throws Exception {
        fill(-20, 0, -20, 19, 3, 19, "stone");
        finish(new Vector3f());
        assertEquals(2 * (2 * 40 * 40 + 4 * 40 * 4), triangles(view.queues()));
        for (RenderQueue queue : view.queues()) assertEquals(1, queue.batches().size(), "a single picture for all the stones");
        // A hole in the corner where four sections meet shows the walls that three of them have.
        List<RenderQueue> before = view.queues();
        grid.set(0, 3, 0, null);
        finish(new Vector3f());
        assertEquals(2 * (2 * 40 * 40 + 4 * 40 * 4 + 4), triangles(view.queues()));
        Set<RenderQueue> kept = new HashSet<>(before);
        kept.retainAll(new HashSet<>(view.queues()));
        assertEquals(before.size() - 4, kept.size(), "only the sections around the hole are made again");
        grid.set(8, 3, 8, null);
        List<RenderQueue> now = view.queues();
        finish(new Vector3f());
        kept = new HashSet<>(now);
        kept.retainAll(new HashSet<>(view.queues()));
        assertEquals(now.size() - 1, kept.size());
        assertFalse(view.update(scene, new Vector3f(1, 0, 0), 400), "nothing changed");
        fill(-20, 0, -20, 19, 3, 19, null);
        view.update(scene, new Vector3f(), 400);
        assertEquals(List.of(), view.queues());
    }

    /** Files of Minecraft as somebody would bring them: as they are, turned and in a mirror. */
    @Test
    void broughtBuildings() throws Exception {
        fill(-1, -1, -1, 36, -1, 20, "grass_block");
        int x = 0;
        for (String name : List.of("plains_small_house_1", "plains_library_1", "plains_library_1")) {
            BlockPiece piece;
            try (InputStream in = MinecraftGridTest.class.getResourceAsStream("/data/minecraft/structure/village/plains/houses/" + name + ".nbt")) {
                piece = StructureFile.read(in.readAllBytes()).piece();
            }
            if (x > 20) piece = piece.mirror();
            else if (x > 0) piece = piece.quarter();
            piece.put(grid, x, 0, 2);
            x += piece.width() + 2;
        }
        finish(new Vector3f());
        sheet("brought-south", new Vector3f(17, 4, 9), 40, 0, 0.6f);
        sheet("brought-side", new Vector3f(17, 4, 9), 40, 0.7f, 0.6f);
        assertTrue(triangles(view.queues()) > 3000);
    }

    @Test
    void connectedBlocks() throws Exception {
        fill(0, 0, 0, 15, 0, 15, "grass_block");
        // A house with the corners of its roof, a pen, a wall that goes up, panes, water and a tree.
        fill(1, 1, 1, 6, 3, 6, "cobblestone");
        fill(2, 1, 2, 5, 3, 5, null);
        fill(3, 2, 6, 4, 2, 6, "glass_pane");
        fill(6, 2, 3, 6, 2, 4, "glass_pane");
        grid.set(2, 1, 6, "minecraft:oak_door[facing=north]");
        grid.set(2, 2, 6, "minecraft:oak_door");
        for (int i = 0; i < 4; i++) {
            fill(i, 4 + i, i, 7 - i, 4 + i, i, "oak_stairs[facing=south]");
            fill(i, 4 + i, 7 - i, 7 - i, 4 + i, 7 - i, "oak_stairs[facing=north]");
            fill(i, 4 + i, i + 1, i, 4 + i, 6 - i, "oak_stairs[facing=east]");
            fill(7 - i, 4 + i, i + 1, 7 - i, 4 + i, 6 - i, "oak_stairs[facing=west]");
        }
        fill(9, 1, 1, 14, 1, 1, "oak_fence");
        fill(9, 1, 5, 14, 1, 5, "oak_fence");
        fill(9, 1, 1, 9, 1, 5, "oak_fence");
        fill(14, 1, 1, 14, 1, 5, "oak_fence");
        grid.set(11, 1, 5, "minecraft:oak_fence_gate");
        fill(9, 1, 8, 9, 1, 14, "cobblestone_wall");
        fill(9, 1, 8, 14, 1, 8, "cobblestone_wall");
        fill(9, 2, 8, 9, 2, 10, "cobblestone_wall");
        fill(11, 0, 10, 14, 0, 13, "water");
        grid.set(12, 0, 11, "minecraft:lily_pad");
        fill(2, 1, 11, 2, 5, 11, "oak_log");
        fill(0, 4, 9, 4, 6, 13, "oak_leaves");
        fill(2, 4, 11, 2, 5, 11, "oak_log");
        grid.set(5, 1, 9, "minecraft:rose_bush");
        grid.set(5, 2, 9, "minecraft:rose_bush");
        grid.set(6, 1, 9, "minecraft:poppy");
        grid.set(7, 1, 9, "minecraft:short_grass");
        fill(5, 1, 13, 7, 1, 15, "snow");
        fill(5, 1, 11, 7, 1, 11, "rail");
        grid.set(8, 1, 11, "minecraft:rail");
        fill(8, 1, 12, 8, 1, 14, "rail");
        grid.set(12, 1, 3, "minecraft:lantern");
        grid.set(10, 1, 3, "minecraft:chest[facing=south]");
        grid.set(6, 1, 13, "minecraft:not_a_block");
        grid.set(11, 1, 7, "minecraft:stone_slab");
        fill(12, 1, 7, 14, 1, 7, "stone_stairs[facing=east]");
        finish(new Vector3f(8, 8, 8));
        sheet("village-south", new Vector3f(8, 3, 8), 24, -0.5f, 0.6f);
        sheet("village-north", new Vector3f(8, 3, 8), 24, 2.4f, 0.6f);
        sheet("village-top", new Vector3f(8, 3, 8), 17, 0, 1.5f);
        // The holes of what is not a whole cube are cut, and only one picture is used.
        for (RenderQueue queue : view.queues()) for (String key : queue.batches().keySet()) assertTrue(RenderQueue.crisp(key) && !RenderQueue.cut(key), queue.texture(key).name());
        for (RenderQueue queue : view.queues()) assertTrue(queue.batches().size() <= 2, queue.batches().keySet().stream().map(key -> queue.texture(key).name()).toList().toString());
    }

    private static String terrain(int x, int y, int z) {
        double height = 16 + 6 * Math.sin(x * 0.09) + 5 * Math.cos(z * 0.11 + x * 0.03) + 2 * Math.sin(x * 0.4 + z * 0.3);
        return y >= height ? y < 12 ? "minecraft:water" : null : y >= height - 1 ? y < 12 ? "minecraft:sand" : "minecraft:grass_block" : y >= height - 4 ? "minecraft:dirt" : "minecraft:stone";
    }

    @Test
    void aWholeTerrain() throws Exception {
        for (int x = 0; x < 128; x++) for (int z = 0; z < 128; z++) for (int y = 0; y < 32; y++) {
            String name = terrain(x, y, z);
            if (name != null) grid.set(x, y, z, name);
            else if (terrain(x, y - 1, z) == "minecraft:grass_block" && (x * 7 + z * 13) % 11 == 0) grid.set(x, y, z, "minecraft:short_grass");
        }
        Vector3f eye = new Vector3f(64, 40, 64);
        long began = System.nanoTime();
        int frames = finish(eye);
        double all = (System.nanoTime() - began) / 1e6;
        sheet("terrain", new Vector3f(64, 14, 64), 150, 0.7f, 0.5f);
        sheet("terrain-near", new Vector3f(64, 18, 64), 24, 0.7f, 0.5f);
        long memory = view.queues().stream().flatMap(queue -> queue.batches().values().stream()).mapToLong(batch -> batch.vertices().remaining() + batch.indices().remaining()).sum();
        long draws = view.queues().stream().mapToLong(queue -> queue.batches().size()).sum();
        began = System.nanoTime();
        for (int i = 0; i < 100; i++) {
            grid.set(60 + i % 8, 25, 64, i % 2 == 0 ? "minecraft:bricks" : "minecraft:stone");
            finish(eye);
        }
        double one = (System.nanoTime() - began) / 1e8;
        System.out.printf(Locale.ROOT, "Terrain of 128x32x128: %d blocks, %d sections, %d draws, %d triangles, %.1f MB, all in %.0f ms (%d frames), one block in %.1f ms%n",
                grid.freeze().blocks(), view.queues().size(), draws, triangles(view.queues()), memory / 1e6, all, frames, one);
        assertTrue(draws <= view.queues().size() * 2L);
        assertTrue(triangles(view.queues()) < 500_000, triangles(view.queues()) + " triangles");
    }
}
