package dev.deritu.blockgine.physics;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

/** Liquids, wind, pads, ladders, boxes that are pushed and platforms that lean. */
class VolumeTest {
    private static final float TICK = 1 / 30f;

    private final PhysicsWorld world = new PhysicsWorld();

    private Body hero(float x, float y, float z) {
        Body body = new Body(0.8f, 1.8f);
        body.manual = body.climbs = body.pushes = true;
        body.solid = false;
        body.position.set(x, y, z);
        world.crowd.add(body);
        return body;
    }

    private void walk(Body body, float x, float z, float seconds) {
        for (float t = 0; t < seconds; t += TICK) {
            body.velocity.x = x;
            body.velocity.z = z;
            world.move(body, TICK);
            world.step(TICK);
        }
    }

    /** A pool from 0 to 10, three deep, with its water up to 14/16 of the last metre and the floor around at 0. */
    private Volume pool(Volume.Kind kind) {
        world.addStatic(new Box(-10, -4, -10, 20, -3, 20));
        world.addStatic(new Box(-10, -3, -10, 0, 0, 20));
        world.addStatic(new Box(10, -3, -10, 20, 0, 20));
        Volume water = new Volume(kind, new Box(0, -3, -10, 10, -0.125f, 20));
        world.add(water);
        return water;
    }

    @Test
    void whoFallsInFloatsAndSwimsOut() {
        pool(Volume.Kind.WATER);
        Body body = hero(-2, 0, 0);
        walk(body, 5.5f, 0, 1.2f);
        walk(body, 0, 0, 2);
        assertTrue(body.swims && body.wet && !body.burning);
        assertEquals(-0.125f - 0.9f, body.position.y, 0.05f);
        float x = body.position.x;
        walk(body, 5.5f, 0, 0.5f);
        assertEquals(5.5f * 0.6f * 0.5f, body.position.x - x, 0.3f, "slower than on land");
        walk(body, 5.5f, 0, 2.2f);
        assertTrue(body.position.x > 11 && body.position.y > -0.01f, "out at the other side: " + body.position);
        assertFalse(body.wet);
    }

    @Test
    void whoDivesReachesTheFloorAndComesBack() {
        pool(Volume.Kind.WATER);
        Body body = hero(5, -1, 0);
        body.dives = true;
        walk(body, 0, 0, 2);
        assertEquals(-3, body.position.y, 0.02f);
        body.dives = false;
        walk(body, 0, 0, 3);
        assertEquals(-1.025f, body.position.y, 0.05f);
    }

    @Test
    void whatIsHeavySinksAndTheRestFloatsAndFollowsTheCurrent() {
        Volume water = pool(Volume.Kind.WATER);
        water.push.set(0, 0, 1);
        Body wood = new Body(0.5f, 0.5f), stone = new Body(0.5f, 0.5f);
        stone.draught = 2;
        wood.position.set(3, 1, 0);
        stone.position.set(6, 1, 0);
        world.add(wood);
        world.add(stone);
        for (int i = 0; i < 120; i++) world.step(TICK);
        assertEquals(-0.375f, wood.position.y, 0.05f);
        assertEquals(-3, stone.position.y, 0.02f);
        assertTrue(wood.position.z > 2.5f, "" + wood.position);
        water.enabled = false;
        for (int i = 0; i < 60; i++) world.step(TICK);
        assertEquals(-3, wood.position.y, 0.02f);
    }

    @Test
    void aTallEdgeKeepsTheSwimmerIn() {
        pool(Volume.Kind.WATER);
        world.addStatic(new Box(10, 0, -10, 12, 1.2f, 20));
        Body body = hero(8, -1, 0);
        walk(body, 5.5f, 0, 3);
        assertTrue(body.position.x < 10 && body.position.y < -0.5f, "" + body.position);
    }

    @Test
    void padsThrowAndTheThrowEndsOnTheFloor() {
        world.addStatic(new Box(-10, -1, -10, 60, 0, 10));
        Volume pad = new Volume(Volume.Kind.PAD, new Box(0, 0, -1, 2, 0.2f, 1));
        pad.push.set(8, 10, 0);
        world.add(pad);
        Body body = hero(1, 0, 0);
        float top = 0;
        for (int i = 0; i < 90; i++) {
            walk(body, 0, 0, TICK / 2);
            top = Math.max(top, body.position.y);
        }
        assertEquals(10 * 10 / 50f, top, 0.25f);
        assertEquals(1 + 8 * 0.8f, body.position.x, 1.2f);
        assertEquals(0, body.flung.length(), 0);
        assertTrue(body.onGround);
        // What the client gets: the place, the fall and the throw, and from there both do the same.
        Body copy = hero(0, 0, 0);
        body.position.set(1, 0, 0);
        body.velocity.y = 0;
        for (int i = 0; i < 40; i++) {
            copy.position.set(body.position);
            copy.velocity.set(0, body.velocity.y, 0);
            copy.flung.set(body.flung);
            for (Body b : List.of(body, copy)) {
                b.velocity.x = 2;
                b.velocity.z = 1;
                world.move(b, TICK);
            }
            assertEquals(body.position, copy.position);
        }
    }

    @Test
    void windTakesAlongAndLifts() {
        world.addStatic(new Box(-50, -1, -50, 50, 0, 50));
        Volume wind = new Volume(Volume.Kind.WIND, new Box(-5, 0, -5, 5, 6, 5));
        wind.push.set(3, 0, 0);
        world.add(wind);
        Body body = hero(0, 0, 0);
        walk(body, 0, 0, 1);
        assertEquals(3, body.position.x, 0.2f);
        wind.push.set(0, 4, 0);
        walk(body, 0, 0, 3);
        assertEquals(6, body.position.y, 1, "up to its end");
    }

    @Test
    void laddersAreClimbedByGoingAgainstThem() {
        world.addStatic(new Box(-10, -1, -10, 10, 0, 10));
        world.addStatic(new Box(2, 0, -10, 10, 5, 10));
        world.add(new Volume(Volume.Kind.LADDER, new Box(1.5f, 0, -1, 2, 5, 1)));
        Body body = hero(1, 0, 0);
        walk(body, 5.5f, 0, 1);
        float up = body.position.y;
        assertEquals(2.2f, up, 0.3f);
        walk(body, 0, 0, 0.5f);
        assertEquals(-3.2f, body.velocity.y, 0.01f, "nobody falls from it: they slide");
        assertTrue(body.position.y > 0.5f && body.position.y < up - 0.8f);
        walk(body, 5.5f, 0, 2.5f);
        assertTrue(body.position.x > 2.5f && body.position.y > 4.99f, "" + body.position);
        // Beside it, nothing.
        Body beside = hero(1, 0, 4);
        walk(beside, 5.5f, 0, 1);
        assertEquals(0, beside.position.y, 0.01f);
    }

    @Test
    void aLadderUnderWaterHoldsNobodyDown() {
        pool(Volume.Kind.WATER);
        world.add(new Volume(Volume.Kind.LADDER, new Box(9.5f, -3, -1, 10, 0, 1)));
        Body body = hero(9.5f, -3, 0);
        walk(body, 0, 0, 3);
        assertEquals(-1.025f, body.position.y, 0.05f, "it floats up to breathe");
        body.dives = true;
        walk(body, 0, 0, 2);
        assertEquals(-3, body.position.y, 0.02f);
        body.dives = false;
        walk(body, 5.5f, 0, 2);
        assertTrue(body.position.x > 10.3f && body.position.y > -0.01f, "and it is climbed as any: " + body.position);
    }

    // ---- Boxes ----

    private Crate crate(float x, float y, float z) {
        return world.addCrate(x, y, z, 1, 1, 2);
    }

    private void floor() {
        world.addStatic(new Box(-20, -1, -20, 20, 0, 20));
    }

    @Test
    void aBoxGoesAsFastAsItLetsAndStopsAtAWall() {
        floor();
        world.addStatic(new Box(6, 0, -20, 7, 3, 20));
        Crate crate = crate(1, 0, 0);
        Body body = hero(0, 0, 0);
        walk(body, 5.5f, 0, 1);
        assertEquals(3, crate.body.position.x, 0.15f);
        walk(body, 5.5f, 0, 5);
        assertEquals(5.5f, crate.body.position.x, 0.02f);
        assertEquals(4.6f, body.position.x, 0.02f);
        assertFalse(crate.collider.box.overlaps(body.box()));
    }

    @Test
    void whoDoesNotPushIsStopped() {
        floor();
        Crate crate = crate(1, 0, 0);
        Body body = hero(0, 0, 0);
        body.pushes = false;
        walk(body, 5.5f, 0, 1);
        assertEquals(1, crate.body.position.x, 0);
    }

    @Test
    void aBoxBetweenTwoStaysWhereItIs() {
        floor();
        Crate crate = crate(0, 0, 0);
        Body left = hero(-0.95f, 0, 0), right = hero(0.95f, 0, 0);
        for (int i = 0; i < 60; i++) {
            left.velocity.x = 5.5f;
            right.velocity.x = -5.5f;
            world.move(left, TICK);
            world.move(right, TICK);
            world.step(TICK);
            assertFalse(crate.collider.box.overlaps(left.box()) || crate.collider.box.overlaps(right.box()));
        }
        assertEquals(0, crate.body.position.x, 0.1f);
    }

    @Test
    void aBoxFallsAndCarriesAndFloats() {
        pool(Volume.Kind.WATER);
        Crate crate = crate(-2, 0, 0);
        crate.body.draught = 0.7f;
        Crate top = crate(-2, 1, 0);
        Body body = hero(-3, 0, 0);
        walk(body, 5.5f, 0, 0.5f);
        assertEquals(crate.body.position.x, top.body.position.x, 0.001f, "what is on it goes with it");
        walk(body, 5.5f, 0, 1);
        walk(body, 0, 0, 3);
        assertTrue(crate.body.position.x > 0.4f);
        assertEquals(-0.125f - 0.7f, crate.body.position.y, 0.08f);
    }

    @Test
    void aBoxThatFloatsUpTakesWhoStandsOnIt() {
        Volume water = pool(Volume.Kind.WATER);
        water.box = new Box(0, -3, -10, 10, -2.5f, 20);
        Crate crate = crate(5, -3, 0);
        crate.body.draught = 0.7f;
        Body body = hero(5, -2, 0);
        for (int i = 0; i <= 90; i++) {
            water.box = new Box(0, -3, -10, 10, Math.min(-0.5f, -2.5f + i * 0.03f), 20);
            walk(body, 0, 0, TICK);
        }
        walk(body, 0, 0, 1);
        assertEquals(-1.2f, crate.body.position.y, 0.08f);
        assertEquals(crate.body.position.y + 1, body.position.y, 0.02f);
    }

    @Test
    void aBoxWaitsOverSomebodyAndDoesNotCrushThem() {
        floor();
        Body body = hero(0, 0, 0);
        Crate crate = crate(0, 4, 0);
        walk(body, 0, 0, 2);
        assertEquals(1.8f, crate.body.position.y, 0.05f);
        assertEquals(0, body.position.y, 0.01f);
        walk(body, 0, 5.5f, 1);
        assertEquals(0, crate.body.position.y, 0.01f);
    }

    @Test
    void aBoxOnARampIsPushedUpAndStays() {
        floor();
        Matrix4f turned = new Matrix4f().translate(6, 0, 0).rotateZ((float) Math.toRadians(20));
        world.addStatic(Box.turned(turned, 0, -1, 0, 8, 1, 6));
        Crate crate = crate(1, 0, 0);
        Body body = hero(0, 0, 0);
        walk(body, 5.5f, 0, 3.7f);
        assertTrue(crate.body.position.y > 0.4f, "" + crate.body.position);
        float x = crate.body.position.x, y = crate.body.position.y;
        walk(body, 0, 0, 2);
        assertEquals(x, crate.body.position.x, 0.02f);
        assertEquals(y, crate.body.position.y, 0.05f);
    }

    @Test
    void aPlatformCarriesABoxAndOneThatWouldCrushItStops() {
        floor();
        PhysicsWorld.Collider lift = world.addStatic(new Box(-1, 0, -1, 1, 0.5f, 1));
        Crate crate = crate(0, 0.5f, 0), over = crate(0, 1.5f, 0);
        Body rider = hero(0, 2.5f, 0);
        for (int i = 1; i <= 20; i++) assertTrue(world.push(List.of(lift), List.of(new Box(-1 + i * 0.1f, i * 0.1f, -1, 1 + i * 0.1f, 0.5f + i * 0.1f, 1)), List.of(rider)));
        assertEquals(2, crate.body.position.x, 0.01f);
        assertEquals(2.5f, crate.body.position.y, 0.01f);
        assertEquals(3.5f, over.body.position.y, 0.01f);
        assertEquals(4.5f, rider.position.y, 0.01f);

        world.addStatic(new Box(8, 0, -5, 9, 3, 5));
        Crate beside = crate(7.4f, 0, 3);
        PhysicsWorld.Collider wall = world.addStatic(new Box(5, 0, 2, 6, 2, 4));
        boolean moved = true;
        for (int i = 1; i <= 20 && moved; i++) moved = world.push(List.of(wall), List.of(new Box(5 + i * 0.1f, 0, 2, 6 + i * 0.1f, 2, 4)), List.of());
        assertFalse(moved);
        assertEquals(7.45f, beside.body.position.x, 0.06f);
        assertFalse(wall.box.overlaps(beside.collider.box));
    }

    @Test
    void twoBoxesSideBySideAndAPlayerRideATurningPlatform() {
        PhysicsWorld.Collider plate = world.addStatic(new Box(-3, 0, -3, 3, 0.5f, 3));
        Crate a = crate(1, 0.5f, 0), b = crate(2.5f, 0.5f, 0);
        Body rider = hero(-1.5f, 0.5f, 0);
        Box home = plate.box;
        for (int i = 1; i <= 90; i++) {
            Box to = home.turn((float) Math.toRadians(i), 0, 0).move(i * 0.05f, i * 0.02f, 0);
            assertTrue(world.push(List.of(plate), List.of(to), List.of(rider)), "step " + i);
        }
        assertEquals(1.8f + 0.5f, a.body.position.y, 0.01f);
        assertEquals(4.5f, a.body.position.x, 0.15f);
        assertEquals(-1, a.body.position.z, 0.25f);
        assertFalse(a.collider.box.overlaps(b.collider.box));
        assertEquals(1.5f, rider.position.z, 0.05f);
    }

    @Test
    void aLongTickKeepsTheBoxOut() {
        floor();
        world.addStatic(new Box(4, 0, -20, 4.5f, 3, 20));
        Crate crate = crate(1, 0, 0);
        Body body = hero(0, 0, 0);
        body.velocity.x = 13;
        world.move(body, 1.5f);
        assertEquals(3.5f, crate.body.position.x, 0.03f);
        assertTrue(body.position.x < 2.7f);
    }

    // ---- Platforms that lean ----

    @Test
    void aLeaningPlatformCarriesAndTurns() {
        Matrix4f turned = new Matrix4f().rotateZ((float) Math.toRadians(15));
        Box home = Box.turned(turned, 0, 0, 0, 6, 0.5f, 6);
        PhysicsWorld.Collider plate = world.addStatic(home);
        Body body = hero(1.5f, 3, 0);
        walk(body, 0, 0, 1);
        float over = body.position.y;
        assertEquals(home.top(1.5f, 0, 0.4f), over, 0.02f);
        for (int i = 1; i <= 45; i++) {
            Box to = home.turn((float) Math.toRadians(2 * i), 0, 0).move(0, i * 0.05f, 0);
            assertTrue(world.push(List.of(plate), List.of(to), List.of(body)));
            assertEquals(to.top(body.position.x, body.position.z, 0.4f), body.position.y, 0.03f);
        }
        assertEquals(0, body.position.x, 0.05f);
        assertEquals(-1.5f, body.position.z, 0.05f);
        assertEquals(over + 2.25f, body.position.y, 0.1f);
        walk(body, 0, 0, 1);
        assertEquals(over + 2.25f, body.position.y, 0.1f);
        assertFalse(plate.box.overlaps(body.box()));
    }
}
