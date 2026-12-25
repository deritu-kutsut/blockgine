package dev.deritu.blockgine;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.blocks.Block;
import dev.deritu.blockgine.blocks.GridSolids;
import dev.deritu.blockgine.physics.Body;
import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.physics.PhysicsWorld;
import dev.deritu.blockgine.scene.BlockGrid;
import dev.deritu.blockgine.scene.Scene;
import java.util.List;
import java.util.Random;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

class GridSolidsTest {
    private static BlockGrid grid(float x, float y, float z) {
        BlockGrid grid = new BlockGrid();
        var entity = new Scene().create("grid");
        entity.transform.position.set(x, y, z);
        entity.add(grid);
        return grid;
    }

    private static PhysicsWorld world(BlockGrid grid) {
        PhysicsWorld world = new PhysicsWorld();
        GridSolids.add(world, grid);
        return world;
    }

    @Test
    void aFloorIsASingleBox() {
        BlockGrid grid = grid(10, 2, -3);
        for (int x = -50; x < 70; x++) for (int z = -20; z < 33; z++) for (int y = -2; y < 0; y++) grid.set(x, y, z, x % 2 == 0 ? "minecraft:stone" : "minecraft:oak_planks");
        grid.set(5, 0, 5, "minecraft:poppy");
        assertEquals(List.of(new Box(-40, 0, -23, 80, 2, 30)), GridSolids.of(grid));
        for (int i = 0; i < 9; i++) grid.set(i, 0, 0, "minecraft:stone_slab");
        assertEquals(new Box(10, 2, -3, 19, 2.5f, -2), GridSolids.of(grid).get(1));
    }

    /** Boxes never overlap for full blocks, and together they are exactly the solid places. */
    @Test
    void anyShapeIsCoveredOnce() {
        BlockGrid grid = grid(0, 0, 0);
        Random random = new Random(7);
        for (int i = 0; i < 9000; i++) grid.set(random.nextInt(-20, 20), random.nextInt(-9, 9), random.nextInt(-20, 20), "minecraft:stone");
        List<Box> boxes = GridSolids.of(grid);
        int blocks = 0;
        for (int x = -21; x < 21; x++) for (int y = -10; y < 10; y++) for (int z = -21; z < 21; z++) {
            float px = x + 0.5f, py = y + 0.5f, pz = z + 0.5f;
            long in = boxes.stream().filter(b -> px > b.minX() && px < b.maxX() && py > b.minY() && py < b.maxY() && pz > b.minZ() && pz < b.maxZ()).count();
            assertEquals(grid.get(x, y, z) == null ? 0 : 1, in);
            blocks += (int) in;
        }
        assertTrue(boxes.size() < blocks * 0.7f, boxes.size() + " boxes for " + blocks);
        assertEquals(boxes, GridSolids.of(grid));
    }

    private static Body walk(PhysicsWorld world, float x, float y, float z, float vx, float vz, int ticks) {
        Body body = new Body(0.8f, 1.8f);
        body.position.set(x, y, z);
        for (int i = 0; i < ticks; i++) {
            body.velocity.x = vx;
            body.velocity.z = vz;
            world.move(body, 1 / 30f);
        }
        return body;
    }

    @Test
    void slabsAndStairsAreClimbedAndWholeBlocksAreNot() {
        BlockGrid grid = grid(0, 0, 0);
        for (int x = 0; x < 20; x++) for (int z = 0; z < 5; z++) grid.set(x, 0, z, "minecraft:stone");
        // Five stairs up to a floor.
        for (int i = 0; i < 5; i++) for (int z = 0; z < 5; z++) grid.set(5 + i, 1 + i, z, "minecraft:stone_stairs[facing=east]");
        for (int x = 10; x < 14; x++) for (int z = 0; z < 5; z++) grid.set(x, 5, z, "minecraft:oak_slab[type=top]");
        for (float speed : new float[] {5.5f, 13}) {
            Body up = walk(world(grid), 1, 1, 2.5f, speed, 0, Math.round(11 / speed * 30));
            assertEquals(6, up.position.y, 0.01f, "at " + speed);
            assertEquals(12, up.position.x, 0.5f, "nothing stops it at " + speed);
        }
        BlockGrid wall = grid(0, 0, 0);
        for (int x = 0; x < 20; x++) for (int z = 0; z < 5; z++) wall.set(x, 0, z, "minecraft:stone");
        wall.set(6, 1, 2, "minecraft:stone");
        assertEquals(5.6f, walk(world(wall), 1, 1, 2.5f, 5.5f, 0, 60).position.x, 0.01f);
        wall.set(5, 1, 2, "minecraft:stone_slab");
        for (int z = 0; z < 5; z++) wall.set(6, 1, z, "minecraft:oak_fence");
        // Not even from a slab.
        Body fence = walk(world(wall), 1, 1, 2.5f, 5.5f, 0, 60);
        assertTrue(fence.position.x < 6.1f && fence.position.y == 1.5f, fence.position.toString());
        // The fence is a wall without holes.
        assertTrue(walk(world(wall), 1, 1, 1.5f, 5.5f, 0.9f, 90).position.x < 6.1f);
    }

    /** Whoever walks, falls and looks finds the same in a world with an index as in one without it. */
    @Test
    void theIndexChangesNothing() {
        Random random = new Random(3);
        PhysicsWorld slow = new PhysicsWorld(), fast = new PhysicsWorld();
        for (int i = 0; i < 700; i++) {
            float x = random.nextFloat(-40, 40), y = random.nextInt(8) * 0.25f, z = random.nextFloat(-40, 40), w = random.nextFloat(0.2f, i % 50 == 0 ? 60 : 5), d = random.nextFloat(0.2f, 5);
            if (i % 3 == 0) {
                x = Math.round(x);
                z = Math.round(z);
            }
            Box box = new Box(x, y - 1, z, x + w, y, z + d, i % 4 == 0 ? random.nextFloat(-3, 3) : 0);
            PhysicsWorld.Collider a = slow.addStatic(box), b = i % 7 == 0 ? fast.addStatic(box) : fast.addFixed(box, PhysicsWorld.STEP_HEIGHT);
            if (i % 11 == 0) a.enabled = b.enabled = false;
            if (i % 13 == 0) {
                slow.removeStatic(a);
                fast.removeStatic(b);
            }
        }
        for (int i = 0; i < 300; i++) {
            Body a = new Body(0.8f, 1.8f), b = new Body(0.8f, 1.8f);
            a.position.set(random.nextFloat(-42, 42), random.nextFloat(-1, 5), random.nextFloat(-42, 42));
            b.position.set(a.position);
            for (int step = 0; step < 60; step++) {
                if (step % 10 == 0) a.velocity.set(random.nextFloat(-9, 9), a.velocity.y, random.nextFloat(-9, 9));
                b.velocity.set(a.velocity);
                slow.move(a, 1 / 30f);
                fast.move(b, 1 / 30f);
                assertEquals(a.position, b.position);
                assertEquals(a.velocity, b.velocity);
                assertEquals(a.onGround, b.onGround);
            }
            Vector3f from = new Vector3f(random.nextFloat(-50, 50), random.nextFloat(-2, 6), random.nextFloat(-50, 50));
            Vector3f way = i % 10 == 0 ? new Vector3f(0, -1, 0) : i % 10 == 1 ? new Vector3f(1, 0, 0) : new Vector3f(random.nextFloat(-1, 1), random.nextFloat(-0.3f, 0.3f), random.nextFloat(-1, 1));
            PhysicsWorld.Hit c = slow.raycast(from, way, 60), d = fast.raycast(from, way, 60);
            assertEquals(c == null, d == null);
            if (c == null) continue;
            assertEquals(c.distance(), d.distance());
            assertEquals(c.normal(), d.normal());
            assertEquals(c.collider().box, d.collider().box);
        }
    }

    static String terrain(int x, int y, int z) {
        double height = 16 + 6 * Math.sin(x * 0.09) + 5 * Math.cos(z * 0.11 + x * 0.03) + 2 * Math.sin(x * 0.4 + z * 0.3);
        return y >= height ? null : y >= height - 1 ? "minecraft:grass_block" : y >= height - 4 ? "minecraft:dirt" : "minecraft:stone";
    }

    @Test
    void aMountainCostsLittle() {
        BlockGrid grid = grid(0, 0, 0);
        for (int x = 0; x < 128; x++) for (int y = 0; y < 32; y++) for (int z = 0; z < 128; z++) grid.set(x, y, z, terrain(x, y, z));
        long began = System.nanoTime();
        List<Box> boxes = GridSolids.of(grid);
        double millis = (System.nanoTime() - began) / 1e6;
        PhysicsWorld world = world(grid);
        Random random = new Random(1);
        began = System.nanoTime();
        int moves = 100_000;
        Body body = new Body(0.8f, 1.8f);
        body.position.set(64, 32, 64);
        for (int i = 0; i < moves; i++) {
            if (i % 30 == 0) body.velocity.set(random.nextFloat(-6, 6), body.velocity.y, random.nextFloat(-6, 6));
            world.move(body, 1 / 30f);
        }
        double micros = (System.nanoTime() - began) / 1e3 / moves;
        System.out.printf(java.util.Locale.ROOT, "Terrain of 128x32x128: %d blocks, %d boxes in %.0f ms, %.2f us for each move%n", grid.freeze().blocks(), boxes.size(), millis, micros);
        assertTrue(boxes.size() < 6000, boxes.size() + " boxes");
        assertTrue(micros < 200, micros + " us");
    }

    @Test
    void namesSayWhatTheyAre() {
        assertEquals("minecraft:oak_log[axis=x,b=1]", Block.of("minecraft:oak_log[b=1,axis=x]").name());
        assertEquals("create:shaft", Block.of("create:shaft").name());
        assertTrue(Block.of("create:shaft").full());
        assertTrue(Block.of("minecraft:cave_air").air());
    }
}
