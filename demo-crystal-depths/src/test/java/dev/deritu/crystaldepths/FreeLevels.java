package dev.deritu.crystaldepths;

import dev.deritu.blockgine.scene.BoxCollider;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;

/**
 * A level that is not a row, for the tests. From the start (0) a door leads east to a room with the shape of an L (1). It has a door north to an optional room with a
 * hole and a reward (2), and another one south, round its corner, to some stairs (3), which climb to the last room (4), over the first arm of the L.
 */
final class FreeLevels {
    static final float UP = 5;

    private FreeLevels() {}

    static Entity wall(Scene scene, float x0, float y0, float z0, float x1, float y1, float z1) {
        Entity wall = scene.create("wall");
        wall.transform.position.set((x0 + x1) / 2, y0, (z0 + z1) / 2);
        wall.add(new BoxCollider(x1 - x0, y1 - y0, z1 - z0));
        return wall;
    }

    /** Along X, with a hole of two metres, or none when it is NaN. */
    private static void alongX(Scene scene, float x0, float x1, float z, float y, float height, float hole) {
        if (Float.isNaN(hole)) {
            wall(scene, x0, y, z - 0.5f, x1, y + height, z + 0.5f);
            return;
        }
        wall(scene, x0, y, z - 0.5f, hole - 1, y + height, z + 0.5f);
        wall(scene, hole + 1, y, z - 0.5f, x1, y + height, z + 0.5f);
    }

    private static void alongZ(Scene scene, float x, float z0, float z1, float y, float height, float hole) {
        if (Float.isNaN(hole)) {
            wall(scene, x - 0.5f, y, z0, x + 0.5f, y + height, z1);
            return;
        }
        wall(scene, x - 0.5f, y, z0, x + 0.5f, y + height, hole - 1);
        wall(scene, x - 0.5f, y, hole + 1, x + 0.5f, y + height, z1);
    }

    static Entity put(Scene scene, String kind, float x, float y, float z, float yaw) {
        Entity entity = scene.create(kind);
        entity.transform.position.set(x, y, z);
        entity.transform.yaw(yaw);
        entity.add(new Spawner(kind));
        if (!kind.equals("door")) return entity;
        BoxCollider solid = entity.add(new BoxCollider(2, 4, 1));
        solid.followTurn = true;
        return entity;
    }

    static Scene tower() {
        Scene scene = new Scene();
        float none = Float.NaN, quarter = (float) Math.PI / 2;
        // The start.
        wall(scene, 0, -1, 0, 12, 0, 12);
        alongX(scene, 0, 12, 0, 0, 4.4f, none);
        alongX(scene, 0, 12, 12, 0, 4.4f, none);
        alongZ(scene, 0, 0, 12, 0, 4.4f, none);
        alongZ(scene, 12, 0, 12, 0, 4.4f, 6);
        Level.area(scene, 0, 6, 0, 6, 12, 12).height = 4.4f;
        put(scene, "start", 3, 0, 6, quarter);
        put(scene, "door", 12, 0, 6, quarter);
        // The L.
        wall(scene, 12, -1, 0, 28, 0, 20);
        alongX(scene, 12, 28, 0, 0, 4.4f, 18);
        alongX(scene, 12, 20, 8, 0, 4.4f, none);
        alongZ(scene, 20, 8, 20, 0, 4.4f, none);
        alongZ(scene, 28, 0, 20, 0, 4.4f, none);
        alongX(scene, 20, 28, 20, 0, 4.4f, 26);
        Level.area(scene, 1, 20, 0, 4, 16, 8).height = 4.4f;
        Level.area(scene, 1, 24, 0, 14, 8, 12).height = 4.4f;
        put(scene, "minion", 24, 0, 16, 0);
        put(scene, "door", 18, 0, 0, 0);
        put(scene, "door", 26, 0, 20, 0);
        // The optional one. Its floor ends half way.
        wall(scene, 14, -1, -6, 22, 0, 0);
        alongX(scene, 14, 22, -10, 0, 4.4f, none);
        alongZ(scene, 14, -10, 0, 0, 4.4f, none);
        alongZ(scene, 22, -10, 0, 0, 4.4f, none);
        Level.area(scene, 2, 18, 0, -5, 8, 10).height = 4.4f;
        Entity gift = scene.create("gift");
        gift.transform.position.set(20, 0, -4);
        gift.add(new Pickup()).coins = 50;
        gift.add(new dev.deritu.blockgine.scene.ModelRenderer(DepthsAssets.id("models/chest_gold.blocks").toString()));
        put(scene, "minion", 16, 0, -4, 0);
        // The stairs.
        wall(scene, 20, -1, 20, 28, 0, 32);
        alongZ(scene, 20, 20, 32, 0, 10, none);
        alongZ(scene, 28, 20, 32, 0, 10, none);
        alongX(scene, 20, 28, 32, 0, 10, none);
        Level.area(scene, 3, 24, 0, 26, 8, 12).height = 10;
        for (int i = 0; i < 20; i++) wall(scene, 20.5f, 0, 30.5f - i * 0.5f, 23.5f, 0.25f * (i + 1), 31 - i * 0.5f);
        wall(scene, 20.5f, UP - 0.5f, 20, 23.5f, UP, 21);
        put(scene, "door", 22, UP, 20, 0);
        // The last one, on top of the L.
        wall(scene, 12, UP - 0.5f, 0, 28, UP, 20);
        alongX(scene, 12, 28, 0, UP, 4.4f, none);
        alongX(scene, 12, 28, 20, UP, 4.4f, 22);
        alongZ(scene, 12, 0, 20, UP, 4.4f, none);
        alongZ(scene, 28, 0, 20, UP, 4.4f, none);
        Level.area(scene, 4, 20, UP, 10, 16, 20).height = 4.4f;
        put(scene, "warrior", 16, UP, 6, 0);
        put(scene, "altar", 14, UP, 4, 0).add(new BoxCollider(2, 1.2f, 2));
        return scene;
    }
}
