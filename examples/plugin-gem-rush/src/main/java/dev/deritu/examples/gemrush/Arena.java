package dev.deritu.examples.gemrush;

import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.physics.PhysicsWorld;
import java.util.List;

/** The place, equal for the rules, the prediction and the picture. The middle of the floor is 0, 0, 0. */
final class Arena {
    /** From the middle to the walls. */
    static final float HALF_X = 13, HALF_Z = 9;
    /** Where the lines of the boulders are, on both sides of the middle and out of reach of the sweeper. */
    static final float LANE_X = 8, LANE_Z = 6.5f;
    /** How far the base reaches. */
    static final float BASE = 1.9f;
    /** The sweeper has two arms that go around the base, between these distances from the middle. */
    static final float ARM_FROM = 2.5f, ARM_TO = 5.4f, ARM_WIDTH = 0.5f;

    static final List<Box> OBSTACLES = List.of(
            Box.centered(-4.5f, 0, 8.3f, 2.6f, 1, 1.4f), Box.centered(4.5f, 0, 8.3f, 2.6f, 1, 1.4f),
            Box.centered(-4.5f, 0, -8.3f, 2.6f, 1, 1.4f), Box.centered(4.5f, 0, -8.3f, 2.6f, 1, 1.4f),
            Box.centered(-11, 0, 0, 1.4f, 1, 3), Box.centered(11, 0, 0, 1.4f, 1, 3));

    /** A way of the boulders, from one gate to the one in front. */
    record Lane(float x, float z, float dirX, float dirZ, float length) {}

    /** Each two follow the same line in opposite directions. No obstacle is in their way. */
    static final List<Lane> LANES = List.of(
            along(-LANE_Z), back(along(-LANE_Z)), along(LANE_Z), back(along(LANE_Z)),
            across(-LANE_X), back(across(-LANE_X)), across(LANE_X), back(across(LANE_X)));

    private static final float OUTSIDE = 1.5f, WALL = 3, TALL = 6;

    private Arena() {}

    private static Lane along(float z) {
        return new Lane(-HALF_X - OUTSIDE, z, 1, 0, 2 * (HALF_X + OUTSIDE));
    }

    private static Lane across(float x) {
        return new Lane(x, -HALF_Z - OUTSIDE, 0, 1, 2 * (HALF_Z + OUTSIDE));
    }

    private static Lane back(Lane lane) {
        return new Lane(-lane.x * lane.dirX + lane.x * lane.dirZ, -lane.z * lane.dirZ + lane.z * lane.dirX, -lane.dirX, -lane.dirZ, lane.length);
    }

    /** A new world with the floor and everything that stops people and gems. It is taller than it looks, so no gem jumps out. */
    static PhysicsWorld world() {
        PhysicsWorld world = new PhysicsWorld();
        world.addStatic(new Box(-HALF_X - WALL, -1, -HALF_Z - WALL, HALF_X + WALL, 0, HALF_Z + WALL));
        world.addStatic(new Box(-HALF_X - WALL, 0, -HALF_Z - WALL, -HALF_X, TALL, HALF_Z + WALL));
        world.addStatic(new Box(HALF_X, 0, -HALF_Z - WALL, HALF_X + WALL, TALL, HALF_Z + WALL));
        world.addStatic(new Box(-HALF_X, 0, -HALF_Z - WALL, HALF_X, TALL, -HALF_Z));
        world.addStatic(new Box(-HALF_X, 0, HALF_Z, HALF_X, TALL, HALF_Z + WALL));
        for (Box box : OBSTACLES) world.addStatic(new Box(box.minX(), 0, box.minZ(), box.maxX(), TALL, box.maxZ()));
        return world;
    }

    /** One arm of the sweeper. The other one is half a turn away. */
    static Box arm(float angle) {
        return Box.centered((ARM_FROM + ARM_TO) / 2, 0.2f, 0, ARM_TO - ARM_FROM, 0.5f, ARM_WIDTH).turn(angle, 0, 0);
    }
}
