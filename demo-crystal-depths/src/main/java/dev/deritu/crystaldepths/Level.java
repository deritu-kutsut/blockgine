package dev.deritu.crystaldepths;

import dev.deritu.blockgine.blocks.GridSolids;
import dev.deritu.blockgine.logic.Hazard;
import dev.deritu.blockgine.logic.Message;
import dev.deritu.blockgine.logic.Mover;
import dev.deritu.blockgine.logic.MovingPart;
import dev.deritu.blockgine.logic.Pushable;
import dev.deritu.blockgine.logic.ParticleEmitter;
import dev.deritu.blockgine.logic.Relay;
import dev.deritu.blockgine.logic.Trigger;
import dev.deritu.blockgine.physics.PhysicsWorld;
import dev.deritu.blockgine.plugin.Extensions;
import dev.deritu.blockgine.scene.BlockGrid;
import dev.deritu.blockgine.scene.BoxCollider;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.ModelRenderer;
import dev.deritu.blockgine.scene.PointLight;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.scene.SceneSerializer;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.joml.Vector3f;

/** The dungeon: five rooms in a row along X. {@link Rooms} finds them in any level; the sizes here are only those of the levels that this class builds. {@link #main} writes it as the scene file that the game loads. */
public final class Level {
    public static final String SCENE = "crystal-depths:scenes/dungeon.scene.json";
    private static final int ROOMS = 5;
    /** Every doorway is centred here, on the walls between rooms. */
    private static final float DOOR_Z = 6;
    private static final float TILE = 4, WALL = 1;

    private Level() {}

    private static float west(int room) {
        return room * 20;
    }

    /** The last room is larger, for the boss. */
    private static float east(int room, int last) {
        return west(room) + (room == last ? 32 : 20);
    }

    private static float north(int room, int last) {
        return room == last ? -4 : 0;
    }

    private static float south(int room, int last) {
        return room == last ? 20 : 16;
    }

    public static SceneSerializer serializer() {
        return new SceneSerializer().models(OldModels::now).register("spawner", Spawner.class).register("goal", Goal.class).register("game rules", GameRules.class).register("hero", HeroKind.class).register("advancement", Advancement.class).register("area", Area.class).register("enemy", Foe.class).register("game enemy", GameFoe.class).register("game ability", GameAbility.class).register("item", Pickup.class).register("game item", GameItem.class).register("merchant", Merchant.class).register("enchanter", Enchanter.class).register("scenery", Scenery.class).register("wave place", WavePlace.class).register("checkpoint", Checkpoint.class).register("guarded", Guarded.class).register("team place", TeamPlace.class).register("team flag", TeamFlag.class).register("hold place", HoldPlace.class);
    }

    /** The same with the components of the plugins. */
    static SceneSerializer serializer(Extensions extensions) {
        return extensions.register(serializer());
    }

    /** Whether it is an enemy or an item, or hangs from one: a box of it would stay behind as a wall that nobody sees. */
    static boolean goesAway(Entity entity) {
        for (Entity e = entity; e != null; e = e.parent()) if (e.get(Foe.class) != null || e.get(Pickup.class) != null) return true;
        return false;
    }

    public static PhysicsWorld physics(Scene scene) {
        PhysicsWorld world = new PhysicsWorld();
        for (BoxCollider collider : scene.all(BoxCollider.class)) {
            // Moving parts and boxes that can be pushed add their own.
            if (collider.entity().get(Spawner.class) == null && !goesAway(collider.entity()) && MovingPart.carrier(collider.entity()) == null && Pushable.carrier(collider.entity()) == null) world.addFixed(collider.box(), PhysicsWorld.STEP_HEIGHT);
        }
        for (BlockGrid grid : scene.all(BlockGrid.class)) GridSolids.add(world, grid);
        return world;
    }

    static Scene build() {
        Scene scene = new Scene();
        shell(scene, ROOMS - 1);
        furnish(scene);
        doors(scene, ROOMS - 1);
        decorate(scene);
        // The scene of the golem, when somebody goes through the last door.
        BossScenes.add(scene, "iron_golem", new Vector3f(98, 0, 8), (float) -Math.PI / 2, 3, 12, 8, new Vector3f(96.5f, 0, 8), 28, 22);
        return scene;
    }

    /** Rooms with only the doors, the chest and the altar. */
    static Scene blank(int rooms) {
        Scene scene = new Scene();
        int last = rooms - 1;
        shell(scene, last);
        chest(scene, west(Math.max(0, last - 1)) + 10);
        altar(scene, last);
        doors(scene, last);
        return scene;
    }

    /** A room to start and one to finish, further north, with a door in between: the beginning of a level of any shape. */
    static Scene free() {
        Scene scene = new Scene();
        floor(scene, 0, 0, 12, 12, "floor_tile_large");
        floor(scene, -4, -16, 16, 0, "floor_tile_dark");
        for (float z : new float[] {2, 6, 10}) for (float x : new float[] {0, 12}) barrier(scene, "wall", x, z, (float) Math.PI / 2);
        for (float x : new float[] {2, 6, 10}) barrier(scene, "wall", x, 12, 0);
        for (float z : new float[] {-14, -10, -6, -2}) for (float x : new float[] {-4, 16}) barrier(scene, "wall_dark", x, z, (float) Math.PI / 2);
        for (float x : new float[] {-2, 2, 6, 10, 14}) {
            barrier(scene, "wall_dark", x, -16, 0);
            if (x != 6) barrier(scene, "wall_dark", x, 0, 0);
        }
        // The door has two metres to walk through, and its frame one at each side.
        wall(scene, 4.5f, 0, 1, WALL);
        wall(scene, 7.5f, 0, 1, WALL);
        spawn(scene, "door", 6, 0).add(new BoxCollider(2, 4, WALL));
        spawn(scene, "start", 6, 9).transform.yaw((float) Math.PI);
        spawn(scene, "altar", 6, -12).add(new BoxCollider(2, 1.2f, 2));
        area(scene, 0, 6, 0, 6, 12, 12);
        area(scene, 1, 6, 0, -8, 20, 16);
        for (float[] at : new float[][] {{2, -15.5f}, {10, -15.5f}, {2, 0.5f}, {10, 0.5f}}) {
            boolean goal = at[1] < 0;
            Entity torch = model(scene, goal ? "torch_soul" : "torch_mounted", at[0], 2.1f, at[1], 0);
            torch.add(goal ? new PointLight(0.35f, 1.1f, 1.3f, 13, 0.5f, 0.15f) : new PointLight(1.7f, 1.2f, 0.75f, 11, 0.5f, 0.25f));
        }
        return scene;
    }

    /** Where somebody learns to use the editor: a room with the start, an opening in its wall and, behind it, a floor with the altar that is no room yet. It can be played from the beginning. */
    static Scene first() {
        Scene scene = free();
        // The opening is as wide as a gate.
        for (Entity entity : List.copyOf(scene.entities())) {
            Spawner spawner = entity.get(Spawner.class);
            Area area = entity.get(Area.class);
            boolean post = entity.name.equals("Wall");
            if (post || spawner != null && spawner.kind.equals("door") || area != null && area.order == 1) entity.remove();
        }
        return scene;
    }

    static Area area(Scene scene, int order, float x, float y, float z, float width, float depth) {
        Entity entity = scene.create("room " + order);
        entity.transform.position.set(x, y, z);
        Area area = entity.add(new Area());
        area.order = order;
        area.width = width;
        area.depth = depth;
        return area;
    }

    private static void floor(Scene scene, float x0, float z0, float x1, float z1, String tile) {
        Entity ground = scene.create("Floor");
        ground.transform.position.set((x0 + x1) / 2, -1, (z0 + z1) / 2);
        ground.add(new BoxCollider(x1 - x0, 1, z1 - z0));
        for (float x = x0; x < x1; x += TILE) for (float z = z0; z < z1; z += TILE) model(scene, tile, x + 2, -0.05f, z + 2, 0).get(ModelRenderer.class).roughness = 1;
    }

    /** A piece of wall that is seen and solid. */
    private static void barrier(Scene scene, String model, float x, float z, float yaw) {
        model(scene, model, x, 0, z, yaw).add(yaw == 0 ? new BoxCollider(TILE, 5, WALL) : new BoxCollider(WALL, 5, TILE));
    }

    static ParticleEmitter embers(float rate) {
        ParticleEmitter embers = new ParticleEmitter();
        embers.sprite = "flame";
        embers.red = embers.green = embers.blue = 1;
        embers.rate = rate;
        embers.size = 0.1f;
        embers.spread = 0.08f;
        return embers;
    }

    /** Floors, walls and torches. */
    private static void shell(Scene scene, int last) {
        for (int room = 0; room <= last; room++) {
            float x0 = west(room), x1 = east(room, last), z0 = north(room, last), z1 = south(room, last);
            Entity ground = scene.create("Floor " + room);
            ground.transform.position.set((x0 + x1) / 2, -1, (z0 + z1) / 2);
            ground.add(new BoxCollider(x1 - x0, 1, z1 - z0));
            for (float x = x0; x < x1; x += TILE) {
                for (float z = z0; z < z1; z += TILE) {
                    boolean rough = Math.floorMod((int) (x * 7 + z * 13), 5) == 1;
                    // The top of the tile sits 5 cm above its origin. The rough ones lie each in its own way.
                    model(scene, room == last ? "floor_tile_dark" : rough ? "floor_tile_large_rocks" : "floor_tile_large", x + 2, -0.05f, z + 2, rough ? Math.floorMod((int) ((x + z) / TILE), 4) * (float) Math.PI / 2 : 0)
                            .get(ModelRenderer.class).roughness = 1;
                }
                model(scene, north(room, last, Math.round((x - x0) / TILE)), x + 2, 0, z0 - WALL / 2, 0);
            }
            wall(scene, (x0 + x1) / 2, z0 - WALL / 2, x1 - x0, WALL);
            // The south side has no visible wall, so the camera can look in.
            wall(scene, (x0 + x1) / 2, z1 + WALL / 2, x1 - x0, WALL);
        }
        side(scene, west(0), north(0, last), south(0, last), false, false);
        for (int room = 1; room <= last; room++) side(scene, west(room), north(room, last), south(room, last), true, room == last);
        side(scene, east(last, last), north(last, last), south(last, last), false, true);

        for (int room = 0; room <= last; room++) {
            for (float x = west(room) + 4; x < east(room, last); x += 8) {
                Entity torch = model(scene, room == last ? "torch_soul" : "torch_mounted", x + 2, 2.1f, north(room, last), 0);
                torch.add(room == last ? new PointLight(0.35f, 1.1f, 1.3f, 13, 0.5f, 0.15f) : new PointLight(1.7f, 1.2f, 0.75f, 11, 0.5f, 0.25f));
                ParticleEmitter embers = torch.add(embers(3));
                embers.offsetZ = 0.3f;
                embers.offsetY = 0.55f;
                // The one of the crystal has the fire of souls.
                if (room == last) embers.sprite = "soul_fire_flame";
            }
            for (float x = west(room) + 10; x < east(room, last) - 4; x += 12) {
                // Next to the torch, if there is one in its place.
                model(scene, room % 2 == 0 ? "banner_red" : "banner_blue", (x - west(room)) % 8 == 6 ? x + 4 : x, 0.2f, north(room, last) - 0.35f, 0);
            }
        }
    }

    /** What a piece of the north wall is made of. The torches hang from the odd ones and the banners from the third. */
    private static String north(int room, int last, int piece) {
        if (room == last) return "wall_dark";
        if (Math.floorMod((int) west(room) + piece * 4, 12) == 8) return "wall_cracked";
        String[] ends = {"wall_window", "wall_shelves", "wall_crypt", "wall_geode"};
        return piece % 4 == 0 ? ends[(room * 3 + piece / 4) % ends.length] : "wall";
    }

    /** Small things by the walls, that nobody walks into. They come last, so that the numbers of the rest never change. */
    private static void decorate(Scene scene) {
        Object[][] things = {{"cobweb", 1, 0.5f}, {"candles", 8.4f, 0.4f}, {"mushrooms", 13, 0.6f}, {"bones", 1.1f, 14.9f}, {"pot", 19, 10.6f}, {"rug", 17.2f, 6},
                {"cobweb", 39, 0.5f}, {"bones", 31, 0.5f}, {"candles", 20.9f, 9}, {"mushrooms", 38.9f, 9.5f}, {"mushrooms", 24.5f, 0.6f},
                {"cobweb", 59, 0.5f}, {"bones", 52.6f, 0.5f}, {"candles", 48.4f, 0.4f}, {"mushrooms", 58.9f, 9},
                {"rug", 62.8f, 6}, {"rug", 77.2f, 6}, {"candles", 68.4f, 0.4f}, {"candles", 71.6f, 0.4f}, {"pot", 61.1f, 9.4f}, {"pot", 79, 10.4f},
                {"rug", 82.8f, 6}, {"rug", 99, 8}, {"rug", 103, 8}, {"amethysts", 81.4f, 13}, {"amethysts", 111, -3.2f}, {"amethysts", 110.8f, 19}, {"amethysts", 92, -3.4f}, {"amethysts", 100, -3.4f}};
        for (Object[] thing : things) {
            String name = (String) thing[0];
            float x = ((Number) thing[1]).floatValue(), z = ((Number) thing[2]).floatValue();
            model(scene, name, x, name.equals("cobweb") ? 3 : 0, z, name.equals("rug") ? (float) Math.PI / 2 : 0);
        }
    }

    private static void furnish(Scene scene) {
        barrel(scene, 2, 1.6f);
        prop(scene, "crates_stacked", 17.5f, 1.8f, 2, 2.1f);
        barrel(scene, 17.6f, 14);
        prop(scene, "pillar", 10, 11.5f, 1.5f, 4);
        prop(scene, "pillar_decorated", 26, 4, 1.5f, 4);
        prop(scene, "pillar_decorated", 34, 12, 1.5f, 4);
        prop(scene, "crates_stacked", 22.5f, 13.8f, 2, 2.1f);
        barrel(scene, 38, 1.5f);
        prop(scene, "pillar", 46, 11, 1.5f, 4);
        prop(scene, "pillar", 54, 11, 1.5f, 4);
        prop(scene, "pillar", 50, 3, 1.5f, 4);
        barrel(scene, 58, 14);
        prop(scene, "pillar_decorated", 66, 11, 1.5f, 4);
        prop(scene, "pillar_decorated", 74, 11, 1.5f, 4);
        prop(scene, "crates_stacked", 62.4f, 1.8f, 2, 2.1f);
        for (float x : new float[] {88, 104}) for (float z : new float[] {0, 15}) prop(scene, "pillar_decorated", x, z, 1.5f, 4);

        spawn(scene, "minion", 14, 5);
        spawn(scene, "minion", 15, 9);
        spawn(scene, "minion", 30, 4);
        spawn(scene, "minion", 32, 8);
        spawn(scene, "minion", 30, 12);
        spawn(scene, "warrior", 35, 7);
        spawn(scene, "mage", 56, 4);
        spawn(scene, "mage", 56, 13);
        spawn(scene, "minion", 49, 7);
        spawn(scene, "minion", 50, 10);
        spawn(scene, "warrior", 72, 5);
        spawn(scene, "warrior", 72, 9);
        spawn(scene, "mage", 76, 7);
        spawn(scene, "minion", 69, 8);
        spawn(scene, "golem", 98, 8);
        chest(scene, 70);
        altar(scene, ROOMS - 1);
        barrel(scene, 3.8f, 1.6f);
        barrel(scene, 38, 14);
        barrel(scene, 58, 12.2f);
        barrel(scene, 78, 14);
        barrel(scene, 76.2f, 14.3f);
        barrel(scene, 82, -2);
        barrel(scene, 82, 18);

        spikes(scene, 27, 4);
        spikes(scene, 27, 10.5f);
        spikes(scene, 36.5f, 11);
        secret(scene);
        for (int i = 0; i < 3; i++) spawn(scene, CrystalDepthsGame.SHRINES.get(i), 73 + i * 2.2f, 1.3f).add(new BoxCollider(1, 1, 1));
    }

    private static void chest(Scene scene, float x) {
        spawn(scene, "chest", x, 1.6f).add(new BoxCollider(1.6f, 1.1f, 1.3f));
    }

    private static void altar(Scene scene, int last) {
        spawn(scene, "altar", east(last, last) - 5, 8).add(new BoxCollider(2, 1.2f, 2));
    }

    private static void doors(Scene scene, int last) {
        for (int room = 0; room < last; room++) {
            Entity door = spawn(scene, "door", east(room, last), DOOR_Z);
            door.transform.yaw((float) Math.PI / 2);
            door.add(new BoxCollider(WALL, 4, 2));
        }
    }

    private static void barrel(Scene scene, float x, float z) {
        spawn(scene, "barrel", x, z).add(new BoxCollider(1.5f, 2, 1.5f));
    }

    private static void spikes(Scene scene, float x, float z) {
        Entity spikes = model(scene, "spikes", x, 0, z, 0);
        Hazard hazard = spikes.add(new Hazard());
        hazard.height = 0.8f;
        hazard.damage = 10;
        Mover mover = spikes.add(new Mover());
        mover.moveY = -0.9f;
        mover.seconds = 1.2f;
        mover.loop = true;
    }

    /** A cage in the corner of the third room that opens with two buttons. It is made only of pieces that the editor has. */
    private static void secret(Scene scene) {
        float x = west(2);
        Entity bars = model(scene, "wall_gated", x + 2.5f, 0, 3.5f, 0);
        bars.add(new BoxCollider(4, 4, 1));
        Entity gate = model(scene, "wall_gated", x + 5, 0, 1.6f, (float) Math.PI / 2);
        gate.name = "secret gate";
        gate.add(new BoxCollider(1, 4, 4));
        Mover down = gate.add(new Mover());
        down.on = "secret";
        down.moveY = -4.2f;
        down.seconds = 2;
        for (int i = 0; i < 2; i++) {
            Entity button = model(scene, "button", i == 0 ? x + 2.5f : x + 14, 0, i == 0 ? 13.5f : 14, 0);
            button.name = "secret button " + (i + 1);
            Trigger trigger = button.add(new Trigger());
            trigger.signal = button.name;
            trigger.width = trigger.depth = 1.4f;
            Mover press = button.add(new Mover());
            press.on = button.name;
            press.moveY = -0.1f;
            press.seconds = 0.2f;
        }
        Entity lock = scene.create("secret lock");
        lock.transform.position.set(x + 5, 0, 1.6f);
        Relay relay = lock.add(new Relay());
        relay.on = "secret button 1, secret button 2";
        relay.signal = "secret";
        Message message = lock.add(new Message());
        message.on = "secret";
        message.text = "Something opened in the corner";
        spawn(scene, "treasure", x + 2, 1.5f).get(Spawner.class).on = "secret";
    }

    private static void side(Scene scene, float x, float z0, float z1, boolean doorway, boolean dark) {
        for (float z = z0 + 2; z < z1; z += TILE) if (!doorway || z != DOOR_Z) model(scene, dark ? "wall_dark" : "wall", x, 0, z, (float) Math.PI / 2);
        if (!doorway) {
            wall(scene, x, (z0 + z1) / 2, WALL, z1 - z0);
            return;
        }
        wall(scene, x, (z0 + DOOR_Z - 1) / 2, WALL, DOOR_Z - 1 - z0);
        wall(scene, x, (DOOR_Z + 1 + z1) / 2, WALL, z1 - DOOR_Z - 1);
    }

    private static void wall(Scene scene, float x, float z, float width, float depth) {
        Entity wall = scene.create("Wall");
        wall.transform.position.set(x, 0, z);
        wall.add(new BoxCollider(width, 5, depth));
    }

    private static Entity model(Scene scene, String model, float x, float y, float z, float yaw) {
        Entity entity = scene.create(model);
        entity.transform.position.set(x, y, z);
        entity.transform.yaw(yaw);
        entity.add(new ModelRenderer("crystal-depths:models/" + model + ".blocks"));
        return entity;
    }

    private static void prop(Scene scene, String model, float x, float z, float size, float height) {
        model(scene, model, x, 0, z, 0).add(new BoxCollider(size, height, size));
    }

    private static Entity spawn(Scene scene, String kind, float x, float z) {
        Entity entity = scene.create(kind);
        entity.transform.position.set(x, 0, z);
        entity.add(new Spawner(kind));
        return entity;
    }

    public static void main(String[] args) throws IOException {
        Files.writeString(Path.of(args[0]), serializer().write(build()));
    }
}
