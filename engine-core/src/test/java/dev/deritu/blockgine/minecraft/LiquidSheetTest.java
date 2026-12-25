package dev.deritu.blockgine.minecraft;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.blocks.GridSolids;
import dev.deritu.blockgine.core.LongMap;
import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.physics.Volume;
import dev.deritu.blockgine.render.Camera;
import dev.deritu.blockgine.render.RenderQueue;
import dev.deritu.blockgine.render.VertexBatch;
import dev.deritu.blockgine.scene.BlockGrid;
import dev.deritu.blockgine.scene.Scene;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class LiquidSheetTest {
    private final Map<String, byte[]> files = new HashMap<>();
    private final Camera camera = new Camera();

    LiquidSheetTest() {
        camera.target.set(0, 0, 0);
        camera.distance = 12;
    }

    /** A picture with one colour for each frame: its number in the red. */
    private void strip(String name, int side, int frames, String meta) {
        int[] pixels = new int[side * side * frames];
        for (int i = 0; i < pixels.length; i++) pixels[i] = 0xFF000000 | i / (side * side) + 1 << 16;
        files.put("textures/block/" + name + ".png", Sprite.encode(side, side * frames, pixels));
        if (meta != null) files.put("textures/block/" + name + ".png.mcmeta", meta.getBytes(StandardCharsets.UTF_8));
    }

    private static Volume water(float x0, float y0, float z0, float x1, float y1, float z1) {
        return new Volume(Volume.Kind.WATER, new Box(x0, y0, z0, x1, y1, z1));
    }

    /** Each face as x, y, z of its middle, and u, v. */
    private List<float[]> faces(LiquidSheet sheet, float time, Volume... volumes) {
        return faces(sheet, time, 40, volumes);
    }

    private List<float[]> faces(LiquidSheet sheet, float time, float reach, Volume... volumes) {
        RenderQueue queue = new RenderQueue();
        sheet.draw(queue, List.of(volumes), camera, time, reach);
        List<float[]> out = new ArrayList<>();
        for (Map.Entry<String, VertexBatch> batch : queue.batches().entrySet()) {
            assertTrue(RenderQueue.liquid(batch.getKey()));
            ByteBuffer data = batch.getValue().vertices();
            for (int face = 0; face < batch.getValue().vertexCount() / 4; face++) {
                float[] middle = new float[5];
                for (int corner = 0; corner < 4; corner++) for (int i = 0; i < 5; i++) middle[i] += data.getFloat((face * 4 + corner) * VertexBatch.VERTEX_SIZE + i * 4) / 4;
                out.add(middle);
            }
        }
        return out;
    }

    private int frame(LiquidSheet sheet, float time) {
        Sprite all = Sprite.read("sheet", sheet.texture.bytes());
        float[] top = faces(sheet, time, water(-0.5f, -1, -0.5f, 0.5f, 0, 0.5f)).stream().filter(f -> f[1] > -0.2f).findFirst().orElseThrow();
        return (all.at(top[3], top[4]) >> 16 & 255) - 1;
    }

    @Test
    void theFramesGoAsMinecraftSays() {
        strip("water_still", 16, 4, "{\"animation\":{\"frametime\":2}}");
        LiquidSheet sheet = LiquidSheet.read(files::get);
        assertEquals(List.of(0, 1, 3, 0), List.of(frame(sheet, 0.05f), frame(sheet, 0.15f), frame(sheet, 0.35f), frame(sheet, 0.45f)));
        strip("water_still", 16, 4, "{\"animation\":{\"frames\":[2,{\"index\":1,\"time\":4},99,-1]}}");
        sheet = LiquidSheet.read(files::get);
        assertEquals(List.of(2, 1, 1, 2), List.of(frame(sheet, 0.02f), frame(sheet, 0.1f), frame(sheet, 0.2f), frame(sheet, 0.27f)));
    }

    @Test
    void aPackMayBringAnything() {
        strip("water_still", 256, 2, "{");
        strip("lava_still", 16, 3, "{\"animation\":{\"frametime\":-5,\"frames\":[]}}");
        files.put("textures/block/water_flow.png", new byte[] {1, 2, 3});
        LiquidSheet sheet = LiquidSheet.read(files::get);
        assertFalse(faces(sheet, 1e6f, water(0, 0, 0, 1, 1, 1)).isEmpty());
        assertTrue(Sprite.read("sheet", sheet.texture.bytes()).width <= 4 * 64);
        assertFalse(faces(LiquidSheet.read(path -> null), 3, water(0, 0, 0, 1, 1, 1)).isEmpty(), "without Minecraft");
    }

    @Test
    void onlyWhatFacesTheCameraAndNothingBetweenTwoBoxes() {
        LiquidSheet sheet = LiquidSheet.read(path -> null);
        camera.yaw = 0.7f;
        assertEquals(3, faces(sheet, 0, water(0, -1, 0, 1, 0, 1)).size());
        // Two that touch: nothing is drawn in the plane between them.
        List<float[]> two = faces(sheet, 0, water(-1, -1, -1, 0, 0, 1), water(0, -1, -1, 1, 0, 1));
        assertTrue(two.stream().noneMatch(f -> Math.abs(f[0]) < 0.01f), "a wall in the middle of the water");
        assertTrue(faces(sheet, 0, new Volume(Volume.Kind.WIND, new Box(0, 0, 0, 1, 1, 1))).isEmpty());
        Volume off = water(0, 0, 0, 1, 1, 1);
        off.enabled = false;
        assertTrue(faces(sheet, 0, off).isEmpty());
        assertTrue(faces(sheet, 0, water(100, 0, 0, 101, 1, 1)).isEmpty(), "too far");
        // As large as somebody writes it.
        assertTrue(faces(sheet, 0, water(-1e6f, -1, -1e6f, 1e6f, 0, 1e6f)).size() <= 7000);
    }

    @Test
    void theFurthestGoesFirst() {
        LiquidSheet sheet = LiquidSheet.read(path -> null);
        var eye = camera.position();
        Volume[] boxes = {water(-1, -1, 3, 1, 0, 5), water(-1, -1, -5, 1, 0, -3), water(-1, -1, -1, 1, 0, 1)};
        List<float[]> faces = faces(sheet, 0, boxes).stream().filter(f -> f[1] > -0.2f).toList();
        List<Float> order = faces.stream().map(f -> (float) Math.round(f[2] / 4)).distinct().toList();
        assertEquals(eye.z > 0 ? List.of(-1f, 0f, 1f) : List.of(1f, 0f, -1f), order);
    }

    /** Its waves stay under the edge of a pool that is full. */
    @Test
    void theSurfaceMoves() {
        LiquidSheet sheet = LiquidSheet.read(path -> null);
        float low = 1, high = -1;
        for (float time = 0; time < 20; time += 0.1f) for (float[] face : faces(sheet, time, water(-3, -1, -3, 3, 0, 3))) if (face[1] > -0.2f) {
            low = Math.min(low, face[1]);
            high = Math.max(high, face[1]);
        }
        assertTrue(high <= 0 && low < high - 0.04f, low + " " + high);
    }

    /** What is seen of a grid is where its players swim, and old grids draw it as they did. */
    @Test
    void theBlocksOfAGridBecomeBoxes() {
        Scene scene = new Scene();
        BlockGrid grid = scene.create("pool").add(new BlockGrid());
        for (int x = 10; x < 22; x++) for (int z = 0; z < 5; z++) for (int y = -2; y < 1; y++) grid.set(x, y, z, x == 21 ? "minecraft:stone" : z == 4 ? "minecraft:lava" : "minecraft:water");
        for (Boolean works : new Boolean[] {true, null}) {
            grid.swimAndClimb = works;
            GridView view = new GridView(new GridMesher(() -> MinecraftModels.NONE));
            for (int i = 0; i < 500 && (i == 0 || !view.ready()); i++) {
                view.update(scene, camera.position(), 60);
                try {
                    Thread.sleep(5);
                } catch (InterruptedException e) {
                    throw new IllegalStateException(e);
                }
            }
            view.update(scene, camera.position(), 60);
            assertTrue(view.ready());
            for (Volume.Kind kind : List.of(Volume.Kind.WATER, Volume.Kind.LAVA)) {
                assertEquals(room(GridSolids.volumes(grid), kind), room(view.liquids(), kind), 0.01f, kind + " " + works);
                if (works != null) assertTrue(room(view.liquids(), kind) > 20);
            }
        }
    }

    private static float room(List<Volume> volumes, Volume.Kind kind) {
        float room = 0;
        for (Volume v : volumes) if (v.kind == kind) room += (v.box.maxX() - v.box.minX()) * (v.box.maxY() - v.box.minY()) * (v.box.maxZ() - v.box.minZ());
        return room;
    }

    /** A lake made of blocks is many boxes, and the last ones are the closest. */
    @Test
    void aLargeLakeHasNoHoleAroundTheHero() {
        LiquidSheet sheet = LiquidSheet.read(path -> null);
        List<Volume> lake = new ArrayList<>();
        for (int x = -96; x < 96; x += 16) for (int z = -96; z < 96; z += 16) lake.add(water(x, -3, z, x + 16, 0, z + 16));
        Set<Long> seen = new HashSet<>();
        for (float[] face : faces(sheet, 0, 44, lake.toArray(Volume[]::new))) if (face[1] > -0.2f) seen.add(LongMap.key((int) Math.floor(face[0]), (int) Math.floor(face[2])));
        for (int x = -30; x < 30; x++) for (int z = -30; z < 30; z++) assertTrue(seen.contains(LongMap.key(x, z)), "no water at " + x + " " + z);
        Set<Long> one = new HashSet<>();
        for (float[] face : faces(sheet, 0, 44, water(-96, -3, -96, 96, 0, 96))) if (face[1] > -0.2f) one.add(LongMap.key((int) Math.floor(face[0]), (int) Math.floor(face[2])));
        for (int x = -30; x < 30; x++) for (int z = -30; z < 30; z++) assertTrue(one.contains(LongMap.key(x, z)), "no water in one box at " + x + " " + z);
    }

    /** The file of a level comes from somebody else. */
    @Test
    void waterWithoutEndDoesNotStopTheGame() {
        LiquidSheet sheet = LiquidSheet.read(path -> null);
        for (float size : new float[] {1e6f, 1e9f, Float.POSITIVE_INFINITY}) {
            assertTimeoutPreemptively(Duration.ofSeconds(5), () -> {
                for (int frame = 0; frame < 20; frame++) faces(sheet, frame, water(2, -size, 2, 5, size, 5));
            }, "" + size);
        }
        camera.target.set(3e7f, 0, 3e7f);
        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> faces(sheet, 0, water(2.9e7f, -1, 2.9e7f, 3.1e7f, 0, 3.1e7f)));
    }
}
