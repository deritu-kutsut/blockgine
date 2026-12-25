package dev.deritu.blockgine.physics;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

class LeanTest {
    private static final Box FLOOR = new Box(-200, -1, -200, 200, 0, 200);

    /** A plank that begins at the floor in x, z and goes up {@code degrees} toward {@code yaw}, with its upper face on the way. */
    private static Box ramp(float x, float y, float z, float yaw, float degrees, float length, float width) {
        Matrix4f world = new Matrix4f().translation(x, y, z).rotateY(yaw).rotateX((float) -Math.toRadians(degrees));
        return Box.turned(world, 0, -0.5f, length / 2, width, 0.5f, length);
    }

    private static Box any(Random random, float spread) {
        Matrix4f world = new Matrix4f().translation(random.nextFloat(-spread, spread), random.nextFloat(-spread / 3, spread / 3), random.nextFloat(-spread, spread))
                .rotateXYZ(random.nextFloat(-3, 3), random.nextFloat(-3, 3), random.nextFloat(-3, 3));
        return Box.turned(world, 0, 0, 0, random.nextFloat(0.2f, 4), random.nextFloat(0.2f, 4), random.nextFloat(0.2f, 4));
    }

    private static boolean inside(Box box, double x, double y, double z) {
        Vector3f at = box.lean().local(new Vector3f((float) x, (float) y, (float) z), true);
        return Math.abs(at.x) <= box.lean().half(0) && Math.abs(at.y) <= box.lean().half(1) && Math.abs(at.z) <= box.lean().half(2);
    }

    /** Against thousands of points: whoever shares one is inside, and whoever is told the way out is then out. */
    @Test
    void knowsWhatIsInsideOfIt() {
        Random random = new Random(3);
        int inside = 0, apart = 0;
        for (int round = 0; round < 3000; round++) {
            Box box = any(random, 2), body = Box.centered(random.nextFloat(-3, 3), random.nextFloat(-3, 3), random.nextFloat(-3, 3), 0.8f, 1.8f, 0.8f);
            boolean shared = false;
            for (int i = 0; i <= 10 && !shared; i++) for (int j = 0; j <= 20 && !shared; j++) for (int k = 0; k <= 10 && !shared; k++)
                shared = inside(box, body.minX() + 0.08 * i, body.minY() + 0.09 * j, body.minZ() + 0.08 * k);
            if (shared) assertTrue(box.overlaps(body.move(0, 0, 0)) || shallow(box, body), "round " + round);
            if (!box.overlaps(body)) {
                apart++;
                assertNull(box.exit(body));
                continue;
            }
            inside++;
            assertTrue(body.overlaps(box) && box.over(body) && body.over(box));
            float[] exit = box.exit(body);
            assertFalse(box.overlaps(body.move(exit[0] * 1.001f, 0, exit[1] * 1.001f)), "round " + round);
            assertTrue(box.overlaps(body.move(exit[0] * 0.9f, 0, exit[1] * 0.9f)) || Math.hypot(exit[0], exit[1]) < 0.01, "round " + round);
        }
        assertTrue(inside > 300 && apart > 300);
    }

    private static boolean shallow(Box box, Box body) {
        float[] exit = box.exit(new Box(body.minX() - 0.001f, body.minY() - 0.001f, body.minZ() - 0.001f, body.maxX() + 0.001f, body.maxY() + 0.001f, body.maxZ() + 0.001f));
        return exit != null && Math.hypot(exit[0], exit[1]) < 0.01;
    }

    @Test
    void knowsHowHighItGetsOverAPieceOfTheFloor() {
        Random random = new Random(5);
        int seen = 0;
        for (int round = 0; round < 500; round++) {
            Box box = any(random, 1);
            float x = random.nextFloat(-2, 2), z = random.nextFloat(-2, 2), half = 0.4f, highest = Float.NEGATIVE_INFINITY, lowest = Float.POSITIVE_INFINITY;
            for (int i = 0; i <= 16; i++) for (int k = 0; k <= 16; k++) for (int j = 0; j <= 400; j++) {
                float y = -4 + j * 0.02f;
                if (!inside(box, x - half + i * 0.05, y, z - half + k * 0.05)) continue;
                highest = Math.max(highest, y);
                lowest = Math.min(lowest, y);
            }
            if (highest == Float.NEGATIVE_INFINITY) continue;
            seen++;
            // The points only touch what is between them.
            assertTrue(box.top(x, z, half) >= highest - 1e-3f && box.top(x, z, half) <= box.maxY() + 1e-3f);
            assertTrue(box.bottom(x, z, half) <= lowest + 1e-3f && box.bottom(x, z, half) >= box.minY() - 1e-3f);
            assertFalse(box.overlaps(Box.centered(x, box.top(x, z, half), z, 0.8f, 1.8f, 0.8f)));
            assertTrue(box.overlaps(Box.centered(x, box.top(x, z, half) - 0.05f, z, 0.8f, 1.8f, 0.8f)) || highest < box.top(x, z, half) - 0.02f);
        }
        assertTrue(seen > 200);
    }

    @Test
    void raysMeetItsFaces() {
        Random random = new Random(7);
        int hits = 0;
        for (int round = 0; round < 500; round++) {
            Box box = any(random, 2);
            PhysicsWorld world = new PhysicsWorld();
            world.addFixed(box, 0.35f);
            Vector3f from = new Vector3f(random.nextFloat(-6, 6), random.nextFloat(-6, 6), random.nextFloat(-6, 6)), way = new Vector3f(box.centerX(), (box.minY() + box.maxY()) / 2, box.centerZ()).add(random.nextFloat(-1, 1), random.nextFloat(-1, 1), random.nextFloat(-1, 1)).sub(from).normalize();
            if (inside(box, from.x, from.y, from.z)) continue;
            PhysicsWorld.Hit hit = world.raycast(from, way, 12);
            float first = Float.POSITIVE_INFINITY;
            for (int i = 0; i < 6000 && first == Float.POSITIVE_INFINITY; i++) if (inside(box, from.x + way.x * i * 0.002, from.y + way.y * i * 0.002, from.z + way.z * i * 0.002)) first = i * 0.002f;
            if (first == Float.POSITIVE_INFINITY) continue;
            hits++;
            assertNotNull(hit);
            assertEquals(first, hit.distance(), 0.005f);
            assertTrue(hit.normal().dot(way) < 0);
            assertEquals(1, hit.normal().length(), 1e-3f);
        }
        assertTrue(hits > 40, "" + hits);
    }

    private static Body body(float x, float y, float z) {
        Body body = new Body(0.8f, 1.8f);
        body.manual = true;
        body.position.set(x, y, z);
        return body;
    }

    /** Up a ramp, over the platform where it ends and down again, at any speed, with ticks of any length and toward any side. */
    @Test
    void walksUpAndDownRamps() {
        for (float degrees : new float[] {4, 15, 26.565f, 36.87f, 45}) for (float yaw : new float[] {0, (float) Math.PI / 2, 0.7f, 2.4f, -2}) for (float speed : new float[] {0.5f, 5.5f, 13}) for (float tick : new float[] {0.004f, 1 / 60f, 1 / 30f, 0.1f}) {
            String told = degrees + " degrees, yaw " + yaw + ", " + speed + " m/s, " + tick + " s";
            float length = 6, along = length * (float) Math.cos(Math.toRadians(degrees)), high = length * (float) Math.sin(Math.toRadians(degrees)), sin = (float) Math.sin(yaw), cos = (float) Math.cos(yaw);
            PhysicsWorld world = new PhysicsWorld();
            world.addFixed(FLOOR, PhysicsWorld.STEP_HEIGHT);
            Box ramp = ramp(0, 0, 0, yaw, degrees, length, 3);
            world.addFixed(ramp, PhysicsWorld.STEP_HEIGHT);
            float middle = along + 2;
            world.addFixed(Box.centered(sin * middle, high - 0.5f, cos * middle, 4, 0.5f, 4).turn(yaw, sin * middle, cos * middle), PhysicsWorld.STEP_HEIGHT);
            Body body = body(-sin * 2, 0, -cos * 2);
            for (int way = 1; way >= -1; way -= 2) {
                float before = body.position.y;
                int ticks = (int) Math.ceil((along + 4) / speed / tick);
                for (int i = 0; i < ticks; i++) {
                    body.velocity.x = sin * speed * way;
                    body.velocity.z = cos * speed * way;
                    world.move(body, tick);
                    assertTrue(body.onGround, told + " in the air at " + body.position);
                    assertFalse(body.blocked, told + " stopped at " + body.position);
                    assertTrue(world.free(body.box()), told);
                    // Neither jumps nor holes on the way.
                    assertTrue((body.position.y - before) * way > -0.002f && Math.abs(body.position.y - before) <= speed * tick * Math.tan(Math.toRadians(degrees)) * 1.42 + 0.36, told + " from " + before + " to " + body.position.y);
                    before = body.position.y;
                }
                assertEquals(way > 0 ? high : 0, body.position.y, 0.002f, told);
            }
        }
    }

    /** Standing on a ramp nobody moves, not even a hair, and what falls on it stays where it falls. */
    @Test
    void standsStillOnRamps() {
        for (float degrees : new float[] {3, 20, 45}) for (float tick : new float[] {0.001f, 1 / 60f, 0.05f, 0.2f}) {
            PhysicsWorld world = new PhysicsWorld();
            world.addFixed(FLOOR, PhysicsWorld.STEP_HEIGHT);
            world.addFixed(ramp(0, 0, 0, 0.4f, degrees, 8, 4), PhysicsWorld.STEP_HEIGHT);
            Body body = body(1, 6, 2.5f);
            for (float time = 0; time < 2; time += tick) world.move(body, tick);
            Vector3f at = new Vector3f(body.position);
            assertTrue(at.y > 0.05f && at.x == 1 && at.z == 2.5f, "" + at);
            for (int i = 0; i < 500; i++) {
                world.move(body, tick);
                assertTrue(body.onGround);
                assertEquals(at, body.position);
                assertEquals(0, body.velocity.y);
            }
        }
    }

    @Test
    void slidesDownWhatIsTooSteep() {
        for (float degrees : new float[] {47, 60, 75, 80}) for (float tick : new float[] {1 / 60f, 1 / 30f, 0.1f}) for (float yaw : new float[] {0, 1}) {
            String told = degrees + " degrees, " + tick + " s";
            PhysicsWorld world = new PhysicsWorld();
            world.addFixed(FLOOR, PhysicsWorld.STEP_HEIGHT);
            world.addFixed(ramp(0, 0, 0, yaw, degrees, 10, 40), PhysicsWorld.STEP_HEIGHT);
            float sin = (float) Math.sin(yaw), cos = (float) Math.cos(yaw);
            Body body = body(-sin * 2, 0, -cos * 2);
            for (int i = 0; i < 200; i++) {
                body.velocity.x = sin * 5.5f;
                body.velocity.z = cos * 5.5f;
                world.move(body, tick);
                assertTrue(body.position.y < 0.36f, told + " climbed to " + body.position);
            }
            float down = (float) Math.cos(Math.toRadians(degrees)) * 5;
            body = body(sin * down, 12, cos * down);
            for (float time = 0; time < 5; time += tick) {
                world.move(body, tick);
                assertTrue(world.free(body.box()));
            }
            assertEquals(0, body.position.y, 0.003f, told + " stays at " + body.position);
        }
    }

    /** The client that corrects itself only knows the place and the speed of the fall. From there it must go on like the server. */
    @Test
    void goesOnTheSameFromWhatTheServerSays() {
        Random random = new Random(11);
        for (int round = 0; round < 40; round++) {
            PhysicsWorld world = new PhysicsWorld(), other = new PhysicsWorld();
            for (PhysicsWorld each : List.of(world, other)) {
                Random same = new Random(round);
                each.addFixed(FLOOR, PhysicsWorld.STEP_HEIGHT);
                for (int i = 0; i < 25; i++) each.addFixed(i % 3 == 0 ? any(same, 8) : i % 3 == 1 ? ramp(same.nextFloat(-8, 8), same.nextFloat(0, 2), same.nextFloat(-8, 8), same.nextFloat(-3, 3), same.nextFloat(5, 70), 5, 3)
                        : Box.centered(same.nextFloat(-8, 8), same.nextFloat(0, 3), same.nextFloat(-8, 8), 2, 0.3f, 2), PhysicsWorld.STEP_HEIGHT);
            }
            Body body = body(0, 9, 0);
            float angle = 0;
            for (int i = 0; i < 1500; i++) {
                if (i % 40 == 0) angle = random.nextFloat(-3, 3);
                float speed = i % 200 < 20 ? 13 : 5.5f, tick = random.nextFloat(0.005f, 0.05f);
                body.velocity.x = (float) Math.sin(angle) * speed;
                body.velocity.z = (float) Math.cos(angle) * speed;
                Body again = body(body.position.x, body.position.y, body.position.z);
                again.velocity.set(body.velocity);
                world.move(body, tick);
                other.move(again, tick);
                assertEquals(body.position, again.position);
                assertEquals(body.velocity, again.velocity);
                assertTrue(body.position.isFinite() && body.position.y > -0.01f, "round " + round + " fell through at " + body.position);
                if (Math.abs(body.position.x) > 12 || Math.abs(body.position.z) > 12) angle = (float) Math.atan2(-body.position.x, -body.position.z);
            }
        }
    }

    /** Whoever was in a free place is in one after each move, whatever leans around. */
    @Test
    void neverEndsInsideOfAnything() {
        Random random = new Random(13);
        for (int round = 0; round < 60; round++) {
            PhysicsWorld world = new PhysicsWorld();
            List<Box> all = new ArrayList<>(List.of(FLOOR));
            for (int i = 0; i < 40; i++) all.add(any(random, 7));
            all.forEach(box -> world.addFixed(box, PhysicsWorld.STEP_HEIGHT));
            Body body = body(0, 14, 0);
            float angle = 0;
            for (int i = 0; i < 1000; i++) {
                if (i % 30 == 0) angle = random.nextFloat(-3, 3);
                body.velocity.x = (float) Math.sin(angle) * 8;
                body.velocity.z = (float) Math.cos(angle) * 8;
                Vector3f before = new Vector3f(body.position);
                world.move(body, 1 / 30f);
                for (Box box : all) assertFalse(box.overlaps(body.box()), "round " + round + ", move " + i + " from " + before + " to " + body.position);
                assertTrue(body.position.distance(before) < 2, "it jumped from " + before + " to " + body.position);
                if (Math.abs(body.position.x) > 10 || Math.abs(body.position.z) > 10) angle = (float) Math.atan2(-body.position.x, -body.position.z);
            }
        }
    }

    /** The size of a ramp comes from its solid box, but what it leans is the same with any scale, as its model does. */
    @Test
    void theScaleOfWhatLeansDoesNotTurnIt() {
        Matrix4f plain = new Matrix4f().translation(1, 2, 3).rotateY(0.7f).rotateX(-0.6435f);
        Box right = Box.turned(plain, 0, -0.5f, 2.5f, 3, 0.5f, 5);
        for (float[] scale : new float[][] {{2, 2, 2}, {1, 3, 1}, {4, 0.5f, 0.1f}, {-1, 1, 1}}) {
            Box box = Box.turned(new Matrix4f(plain).scale(scale[0], scale[1], scale[2]), 0, -0.5f, 2.5f, 3, 0.5f, 5);
            String told = java.util.Arrays.toString(scale) + ": " + box + " and not " + right;
            assertEquals(right.minX(), box.minX(), 1e-4f, told);
            assertEquals(right.minY(), box.minY(), 1e-4f, told);
            assertEquals(right.maxY(), box.maxY(), 1e-4f, told);
            assertEquals(right.maxZ(), box.maxZ(), 1e-4f, told);
            assertEquals(right.top(2, 4.5f, 0.4f), box.top(2, 4.5f, 0.4f), 1e-4f, told);
        }
        // Mirrored, it goes up toward the other side, like its model.
        Vector3f end = Box.turned(new Matrix4f(plain).scale(1, 1, -1), 0, 0, 2.5f, 3, 0, 5).lean().corner(4), seen = new Matrix4f(plain).scale(1, 1, -1).transformPosition(new Vector3f(-1.5f, 0, 5));
        assertEquals(0, end.distance(seen), 1e-4f);
        for (float[] flat : new float[][] {{0, 1, 1}, {1, 0, 1}, {1, 1, 0}, {0, 0, 0}}) assertNotNull(Box.turned(new Matrix4f(plain).scale(flat[0], flat[1], flat[2]), 0, 0, 0, 1, 1, 1));
    }

    /** Up a ramp that rises toward a wall, in the way that the wall goes on. Which of both was added first says nothing. */
    @Test
    void aWallBesideARampIsTheSameWhicheverWasFirst() {
        for (float yaw : new float[] {0.3f, 0.785f, 1.2f}) for (float turned : new float[] {0, 0.01f}) for (float tick : new float[] {1 / 60f, 1 / 30f, 0.1f}) {
            Box ramp = ramp(0, 0, 0, yaw, 30, 20, 30), wall = new Box(3, -1, -50, 4, 30, 50, turned);
            float[] far = new float[2];
            for (int first = 0; first < 2; first++) {
                PhysicsWorld world = new PhysicsWorld();
                for (Box box : first == 0 ? List.of(FLOOR, wall, ramp) : List.of(FLOOR, ramp, wall)) world.addFixed(box, PhysicsWorld.STEP_HEIGHT);
                Body body = body(2, 6, 1);
                for (float time = 0; time < 2; time += tick) world.move(body, tick);
                for (float time = 0; time < 2; time += tick) {
                    body.velocity.x = body.velocity.z = 3.9f;
                    world.move(body, tick);
                    assertTrue(world.free(body.box()));
                }
                far[first] = body.position.z;
            }
            String told = "yaw " + yaw + ", wall " + turned + ", " + tick + " s: " + far[0] + " and " + far[1];
            assertTrue(far[1] > 7.5f, told);
            assertEquals(far[0], far[1], 1, told);
        }
    }

    /** Whoever goes on walking against what ends a ramp stays there, and does not slide back little by little. */
    @Test
    void pressingAgainstAWallOrACeilingOnARampStaysThere() {
        for (Box end : new Box[] {new Box(-50, -1, 6, 50, 30, 7), new Box(-50, 4, -9, 50, 5, 60)}) for (boolean first : new boolean[] {true, false}) {
            Box ramp = ramp(0, 0, 0, 0, 30, 20, 30);
            PhysicsWorld world = new PhysicsWorld();
            for (Box box : first ? List.of(FLOOR, end, ramp) : List.of(FLOOR, ramp, end)) world.addFixed(box, PhysicsWorld.STEP_HEIGHT);
            Body body = body(0, 0, -1);
            Vector3f at = null;
            for (int i = 0; i < 600; i++) {
                body.velocity.z = 5.5f;
                world.move(body, 1 / 30f);
                if (i == 100) at = new Vector3f(body.position);
                if (i > 100) assertEquals(0, at.distance(body.position), 0.002f, end + " from " + at + " to " + body.position);
            }
            assertTrue(at.z > 3);
        }
    }

    /** Stairs of small steps go on as they were next to a ramp, and a wall is still a wall. */
    @Test
    void stepsAndWallsAreTheSameNextToARamp() {
        for (boolean leaning : new boolean[] {false, true}) {
            PhysicsWorld world = new PhysicsWorld();
            world.addFixed(FLOOR, PhysicsWorld.STEP_HEIGHT);
            if (leaning) world.addFixed(ramp(30, 0, 0, 0, 30, 4, 3), PhysicsWorld.STEP_HEIGHT);
            for (int i = 0; i < 6; i++) world.addFixed(new Box(1 + i, 0, -2, 20, 0.3f * (i + 1), 2), PhysicsWorld.STEP_HEIGHT);
            world.addFixed(new Box(10, 0, -2, 11, 5, 2), PhysicsWorld.STEP_HEIGHT);
            Body body = body(-1, 0, 0);
            for (int i = 0; i < 120; i++) {
                body.velocity.x = 5.5f;
                world.move(body, 1 / 30f);
            }
            assertEquals(1.8f, body.position.y, 1e-5f);
            assertEquals(10 - 0.4f, body.position.x, 0.002f);
            assertTrue(body.blocked);
        }
    }

    @Test
    void theCoordinatesOfAnUprightBoxStayTheOnesOfAlways() {
        Matrix4f world = new Matrix4f().translation(3, 1, -2).rotateY(0.5f);
        Box box = Box.turned(world, 0, 0, 0, 2, 1, 4);
        assertEquals(1, box.minY(), 1e-5f);
        assertEquals(2, box.maxY(), 1e-5f);
        assertNull(new Box(0, 0, 0, 1, 1, 1, 0.5f).lean());
        assertEquals(new Box(0, 0, 0, 1, 1, 1), new Box(0, 0, 0, 1, 1, 1, 0));
        assertEquals(box, Box.turned(world, 0, 0, 0, 2, 1, 4));
    }
}
