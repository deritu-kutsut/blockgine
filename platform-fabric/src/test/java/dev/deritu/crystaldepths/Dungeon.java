package dev.deritu.crystaldepths;

import com.google.gson.Gson;
import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.logic.Cutscene;
import dev.deritu.blockgine.logic.Liquid;
import dev.deritu.blockgine.logic.Push;
import dev.deritu.blockgine.logic.Pushable;
import dev.deritu.blockgine.logic.Sky;
import dev.deritu.blockgine.minecraft.LiquidSheet;
import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.physics.Volume;
import dev.deritu.blockgine.plugin.Extensions;
import dev.deritu.blockgine.render.Camera;
import dev.deritu.blockgine.render.LightRig;
import dev.deritu.blockgine.render.RenderQueue;
import dev.deritu.blockgine.render.RenderView;
import dev.deritu.blockgine.scene.BlockGrid;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.ModelRenderer;
import dev.deritu.blockgine.scene.PointLight;
import dev.deritu.blockgine.scene.Scene;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.joml.Vector3f;

/** A real level of Crystal Depths without Minecraft around it, for whoever wants to draw it. */
public final class Dungeon implements AutoCloseable {
    private final DepthsApp app;

    public Dungeon(Path home, int depth) throws Exception {
        GarbageTest.start();
        Progress progress = new Progress();
        progress.depth = depth;
        progress.seed = 5L;
        Files.createDirectories(home.resolve("saves"));
        Files.writeString(home.resolve("saves/progress.json"), new Gson().toJson(progress));
        app = new DepthsApp(GarbageTest.assets, (name, volume, pitch, pan) -> { }, home, "Ana", "en_us", () -> { }, new Things(GarbageTest.MINECRAFT));
        app.action("continue");
        ready();
    }

    /** A pool with a ladder and a bridge over it, lava beside it, a box to push, a pad and a wind, and a hero who swims or dives. */
    public static Dungeon pool(Path home, boolean diving) throws Exception {
        Scene level = Level.free();
        Entity water = level.create("water"), lava = level.create("lava"), box = level.create("box"), pad = level.create("pad"), wind = level.create("wind"), blocks = level.create("blocks");
        water.transform.position.set(4, 0, 7);
        Liquid liquid = water.add(new Liquid());
        liquid.width = 6;
        liquid.depth = 8;
        liquid.height = 3;
        lava.transform.position.set(9.5f, 0, 5);
        Liquid hot = lava.add(new Liquid());
        hot.lava = true;
        hot.width = hot.depth = 3;
        hot.height = 1;
        box.transform.position.set(2.5f, 3, 6);
        box.add(new ModelRenderer()).model = DepthsAssets.NAMESPACE + ":models/box.blocks";
        box.add(new Pushable());
        pad.transform.position.set(9.5f, 0, 9);
        pad.add(new ModelRenderer()).model = DepthsAssets.NAMESPACE + ":models/jump_pad.blocks";
        Push push = pad.add(new Push());
        push.pad = true;
        push.pushY = 13;
        wind.transform.position.set(9.5f, 1, 5);
        wind.add(new Push()).pushY = 4;
        BlockGrid grid = blocks.add(new BlockGrid());
        grid.swimAndClimb = true;
        for (int y = 0; y < 5; y++) {
            grid.set(7, y, 7, "minecraft:stone_bricks");
            grid.set(6, y, 7, "minecraft:ladder[facing=west]");
        }
        for (int x = 1; x < 7; x++) grid.set(x, 3, 4, "minecraft:oak_planks");
        return new Dungeon(home, level, diving, null);
    }

    /** A garden under the sky: grass, flowers, wheat, trees, a pond, a hut with a roof and a lantern that is lit at night. */
    public static Dungeon garden(Path home, float hour, String weather) throws Exception {
        return new Dungeon(home, garden(hour, weather), false, null);
    }

    static Scene garden(float hour, String weather) {
        Scene level = Level.free();
        BlockGrid grid = level.create("garden").add(new BlockGrid());
        grid.swimAndClimb = true;
        String[] plants = {"short_grass", "short_grass", "tall_grass[half=lower]", "poppy", "dandelion", "fern", "cornflower"};
        for (int x = -14; x < 30; x++) for (int z = -10; z < 26; z++) {
            boolean pond = x >= 9 && x < 15 && z >= 4 && z < 11;
            grid.set(x, 0, z, pond ? "minecraft:sand" : "minecraft:grass_block");
            if (pond) continue;
            grid.set(x, 1, z, "minecraft:grass_block");
            int lot = Math.floorMod(x * 7349 + z * 9151 + x * z * 31, 23);
            if (x >= 15 && x < 20 && z >= 4 && z < 10) {
                grid.set(x, 1, z, "minecraft:farmland[moisture=7]");
                grid.set(x, 2, z, "minecraft:wheat[age=7]");
            } else if (lot < plants.length && Math.hypot(x - 5, z - 12) > 2) {
                grid.set(x, 2, z, "minecraft:" + plants[lot]);
                if (plants[lot].startsWith("tall")) grid.set(x, 3, z, "minecraft:tall_grass[half=upper]");
            }
        }
        for (int x = 9; x < 15; x++) for (int z = 4; z < 11; z++) grid.set(x, 1, z, "minecraft:water");
        for (int[] tree : new int[][] {{0, 3}, {17, 14}, {6, 1}}) {
            for (int y = 2; y < 7; y++) grid.set(tree[0], y, tree[1], "minecraft:oak_log");
            for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) for (int y = 5; y < 9; y++) {
                if (Math.abs(x) + Math.abs(z) + Math.max(0, y - 6) * 2 < 5 && grid.get(tree[0] + x, y, tree[1] + z) == null) grid.set(tree[0] + x, y, tree[1] + z, "minecraft:oak_leaves[persistent=true]");
            }
        }
        for (int x = -3; x < 3; x++) for (int z = 8; z < 14; z++) {
            grid.set(x, 5, z, "minecraft:spruce_planks");
            if ((x == -3 || x == 2) && (z == 8 || z == 13)) for (int y = 2; y < 5; y++) grid.set(x, y, z, "minecraft:spruce_log");
        }
        Entity lantern = level.create("lantern");
        lantern.transform.position.set(8.5f, 3, 12.5f);
        grid.set(8, 2, 12, "minecraft:lantern");
        PointLight light = lantern.add(new PointLight(1, 0.75f, 0.4f, 9, 0, 0));
        light.atNight = true;
        for (Spawner spawner : level.all(Spawner.class)) if (spawner.kind.equals("start")) spawner.entity().transform.position.set(5.5f, 2, 12.5f);
        Sky sky = level.create("sky").add(new Sky());
        sky.hour = hour;
        sky.weather = weather;
        return level;
    }

    /** One of the examples that the editor gives to start from. */
    public static Dungeon example(Path home, String title) throws Exception {
        for (Samples sample : Samples.values()) if (sample.title.equals(title)) return new Dungeon(home, sample.make(), false, null);
        throw new IllegalArgumentException(title);
    }

    /** A level of the story that comes with the game, from its number, with the hero somewhere in it. */
    public static Dungeon story(Path home, int number, float x, float y, float z) throws Exception {
        String name = DrownedBell.LEVELS.get(number - 1);
        Path files = Path.of("../demo-crystal-depths/src/main/resources/crystal-depths/story/bell").toAbsolutePath().normalize();
        Scene level = DepthsAssets.level(DepthsAssets.open(files, () -> name, new Extensions()));
        for (Cutscene scene : level.all(Cutscene.class)) scene.on = "never";
        // Whoever begins does it in the first room.
        List<Area> areas = level.all(Area.class);
        Area first = areas.stream().filter(area -> area.order == 0).findFirst().orElseThrow();
        for (Area area : areas) {
            Vector3f at = area.entity().transform.position;
            if (Math.abs(x - at.x) > area.width / 2 || Math.abs(z - at.z) > area.depth / 2) continue;
            first.order = area.order;
            area.order = 0;
            break;
        }
        for (Spawner spawner : level.all(Spawner.class)) if (spawner.kind.equals("start")) spawner.entity().transform.position.set(x, y, z);
        return new Dungeon(home, level, false, files);
    }

    /** {@code files} are those of the game that the level is of, or null. */
    private Dungeon(Path home, Scene level, boolean diving, Path files) throws Exception {
        GarbageTest.start();
        if (files != null) GarbageTest.assets.mount(DepthsAssets.PROJECT, AssetDatabase.folder(files));
        byte[] file = Level.serializer().write(level).getBytes(StandardCharsets.UTF_8);
        var original = AssetDatabase.classpath(DepthsAssets.class, "/crystal-depths");
        GarbageTest.assets.mount(DepthsAssets.NAMESPACE, path -> DepthsAssets.id(path).toString().equals(Level.SCENE) ? file : original.read(path));
        app = new DepthsApp(GarbageTest.assets, (name, volume, pitch, pan) -> { }, home, "Ana", "en_us", () -> { }, new Things(GarbageTest.MINECRAFT));
        app.host(new Progress(), InetAddress.getLoopbackAddress(), 0);
        ready();
        if (diving) app.input().press("key.b");
    }

    private void ready() throws InterruptedException {
        for (int i = 0; i < 3000 && (app.view() == null || !app.view().ready()); i++) {
            app.frame(1 / 60f, 1280, 720);
            if (app.view() != null) app.view().still();
            Thread.sleep(3);
        }
    }

    public DepthsView view() {
        return app.view();
    }

    public void frame() {
        app.frame(1 / 60f, 1280, 720);
    }

    /** The polished balls of the exhibits, up to the middle in water. */
    public static RenderView wet(RenderView balls) {
        GarbageTest.start();
        LiquidSheet sheet = LiquidSheet.read(MinecraftPainter.FILES);
        Volume pool = new Volume(Volume.Kind.WATER, new Box(-4, 0, -2, 1, 1.9f, 3)), other = new Volume(Volume.Kind.LAVA, new Box(1.5f, 0, -2, 4, 0.9f, 3));
        pool.enabled = other.enabled = true;
        return new RenderView() {
            public Camera camera() {
                return balls.camera();
            }

            public LightRig lights() {
                return balls.lights();
            }

            public float time() {
                return balls.time();
            }

            public List<RenderQueue> still() {
                return balls.still();
            }

            public RenderQueue draw() {
                RenderQueue queue = balls.draw();
                sheet.draw(queue, List.of(pool, other), balls.camera(), balls.time(), 40);
                return queue;
            }
        };
    }

    @Override
    public void close() {
        app.close();
    }
}
