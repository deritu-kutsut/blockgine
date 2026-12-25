package dev.deritu.blockgine.minecraft;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.animation.AnimationClip;
import dev.deritu.blockgine.animation.Pose;
import dev.deritu.blockgine.asset.BakedMesh;
import dev.deritu.blockgine.asset.ModelData;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

/** Every item of the real Minecraft. Its files are read from its jar and nothing of them is kept here. */
class MinecraftItemsTest {
    private static final String SHEETS = System.getProperty("blockgine.sheets");

    private static byte[] read(String path) {
        try (InputStream in = MinecraftItemsTest.class.getResourceAsStream("/assets/minecraft/" + path)) {
            return in == null ? null : in.readAllBytes();
        } catch (IOException e) {
            return null;
        }
    }

    private static List<String> items() throws Exception {
        URI place = MinecraftItemsTest.class.getResource("/assets/minecraft/items/stone.json").toURI();
        try (var jar = FileSystems.newFileSystem(place, Map.of()); var list = Files.list(jar.getPath("/assets/minecraft/items"))) {
            return list.map(p -> p.getFileName().toString()).filter(n -> n.endsWith(".json")).map(n -> "minecraft:" + n.replace(".json", "")).sorted().toList();
        }
    }

    @Test
    void everyItemHasAModelAndAnIcon() throws Exception {
        List<String> ids = items();
        assertTrue(ids.size() > 1600, "only " + ids.size());
        // The time to take the files out of the jar is not of the models.
        long[] reading = {0};
        ItemModels models = new ItemModels(path -> {
            long start = System.nanoTime();
            byte[] file = read(path);
            reading[0] += System.nanoTime() - start;
            return file;
        });
        List<String> failed = new ArrayList<>();
        List<int[]> pictures = new ArrayList<>();
        long[] modelTimes = new long[ids.size()], iconTimes = new long[ids.size()];
        int most = 0;
        String largest = "";
        for (int i = 0; i < ids.size(); i++) {
            String id = ids.get(i);
            reading[0] = 0;
            long start = System.nanoTime();
            ModelData model = models.model(id);
            modelTimes[i] = System.nanoTime() - start - reading[0];
            model.validate();
            if (!model.warnings.isEmpty()) failed.add(id + " " + model.warnings);
            for (ItemModels.Place place : ItemModels.Place.values()) assertTrue(models.placed(id, place).isFinite(), id + " " + place);
            reading[0] = 0;
            start = System.nanoTime();
            byte[] icon = models.icon(id, 48);
            iconTimes[i] = System.nanoTime() - start - reading[0];
            Sprite picture = Sprite.read(id, icon);
            pictures.add(picture.pixels);
            // Air is the only one that is nothing.
            if (!id.equals("minecraft:air")) {
                assertTrue(model.triangleCount() > 0, id);
                assertTrue(Arrays.stream(picture.pixels).filter(Sprite::seen).count() > 30, id + " has an empty icon");
            }
            if (model.triangleCount() > most) {
                most = model.triangleCount();
                largest = id;
            }
        }
        assertEquals(List.of(), failed);
        String report = "models " + times(modelTimes, ids) + ", icons " + times(iconTimes, ids) + ", most triangles " + most + " " + largest;
        System.out.println(report);
        // The computer that runs the tests may be busy, so only the usual one is checked.
        Arrays.sort(modelTimes);
        Arrays.sort(iconTimes);
        assertTrue(modelTimes[modelTimes.length / 2] < 5_000_000 && iconTimes[iconTimes.length / 2] < 5_000_000, report);
        if (SHEETS != null) {
            for (int from = 0; from < ids.size(); from += 300) sheet("icons" + from / 300, 25, 48, pictures.subList(from, Math.min(ids.size(), from + 300)));
            String[] special = {"shield", "red_banner", "chest", "ender_chest", "decorated_pot", "copper_golem_statue", "conduit", "white_shulker_box", "player_head", "zombie_head", "skeleton_skull",
                    "creeper_head", "piglin_head", "dragon_head", "grass_block", "oak_stairs", "red_bed", "oak_leaves", "lime_stained_glass", "glass", "potion", "leather_chestplate", "beacon", "anvil"};
            List<int[]> large = new ArrayList<>();
            for (String id : special) large.add(Sprite.read(id, models.icon(id, 160)).pixels);
            sheet("large", 6, 160, large);
            Files.writeString(Path.of(SHEETS, "times.txt"), report);
        }
    }

    private static String times(long[] times, List<String> ids) {
        long total = 0;
        int slowest = 0;
        for (int i = 0; i < times.length; i++) {
            total += times[i];
            if (times[i] > times[slowest]) slowest = i;
        }
        long[] sorted = times.clone();
        Arrays.sort(sorted);
        return String.format("%.2f ms on average, %.2f half of them, %.2f all but 1%%, %.1f %s", total / 1e6 / times.length, sorted[times.length / 2] / 1e6,
                sorted[times.length * 99 / 100] / 1e6, times[slowest] / 1e6, ids.get(slowest));
    }

    private static void sheet(String name, int columns, int size, List<int[]> pictures) throws IOException {
        int rows = (pictures.size() + columns - 1) / columns, width = columns * size;
        int[] out = new int[width * rows * size];
        Arrays.fill(out, 0xFF8B8B8B);
        for (int i = 0; i < pictures.size(); i++) {
            for (int k = 0; k < size * size; k++) {
                int at = (i / columns * size + k / size) * width + i % columns * size + k % size;
                out[at] = Raster.over(pictures.get(i)[k], 0xFFFFFF, 1, out[at]);
            }
        }
        Files.createDirectories(Path.of(SHEETS));
        Files.write(Path.of(SHEETS, name + ".png"), Sprite.encode(width, rows * size, out));
    }

    @Test
    void everyDefaultSkinAndArmourMakesAnAvatar() throws Exception {
        for (int i = 0; i < 18; i++) {
            ModelData avatar = Avatar.model(MinecraftItemsTest::read, Avatar.defaultSkin(MinecraftItemsTest::read, i), Avatar.defaultSlim(i), null, null, null, null);
            assertEquals(List.of(), avatar.warnings);
            BakedMesh mesh = new BakedMesh(avatar);
            assertEquals(1.8f, mesh.max.y, 0.05f);
            assertEquals(0, mesh.min.y, 0.02f);
        }
        ModelData walker = dressed(15, null, null, null, null);
        for (AnimationClip clip : walker.clips) {
            for (int i = 0; i <= 20; i++) {
                float low = lowest(walker, clip, clip.duration() * i / 20);
                assertTrue(low > -0.12f, clip.name() + " goes under the floor at " + i + ": " + low);
            }
        }
        String[] looks = {"leather", "chainmail", "iron", "gold", "diamond", "netherite", "copper"};
        for (String look : looks) assertEquals(List.of(), dressed(1, look, look, look, look).warnings, look);
        assertEquals(List.of(), dressed(15, "turtle_scute", "elytra", null, null).warnings);
        long start = System.nanoTime();
        for (int i = 0; i < 20; i++) dressed(15, "leather", "elytra", "diamond", "iron");
        System.out.printf("avatar %.1f ms with its files%n", (System.nanoTime() - start) / 20e6);
        if (SHEETS == null) return;
        ItemModels items = new ItemModels(MinecraftItemsTest::read);
        List<int[]> pictures = new ArrayList<>();
        for (int i = 0; i < 18; i++) pictures.add(view(Avatar.model(MinecraftItemsTest::read, Avatar.defaultSkin(MinecraftItemsTest::read, i), Avatar.defaultSlim(i), null, null, null, null), "idle", 0, 0.5f, items, null, null, null));
        for (String look : looks) for (float yaw : new float[] {0.5f, 3.6f}) pictures.add(view(dressed(15, look, look, look, look), "idle", 0, yaw, items, null, null, null));
        for (float yaw : new float[] {0, 0.5f, 1.57f, 3.14f, 3.8f}) pictures.add(view(dressed(0, "turtle_scute", "elytra", "gold", "iron"), "idle", 0, yaw, items, null, null, null));
        String[] held = {"diamond_sword", "netherite_axe", "bow", "crossbow", "trident", "shield", "stone", "apple", "torch", "iron_spear", "mace", "fishing_rod", "chest", "potion", "spyglass", "red_banner", "oak_sapling", "lantern"};
        for (String item : held) for (float yaw : new float[] {0.6f, -1.2f}) pictures.add(view(dressed(15, null, null, null, null), "idle", 0, yaw, items, item, item, null));
        for (String item : new String[] {"player_head", "dragon_head", "piglin_head", "carved_pumpkin", "stone", "creeper_head", "white_banner"}) pictures.add(view(dressed(15, null, null, null, null), "idle", 0, 0.6f, items, null, null, item));
        sheet("avatars", 12, 160, pictures);
        pictures.clear();
        ModelData hero = dressed(15, null, "iron", "diamond", "leather");
        for (AnimationClip clip : hero.clips) for (int i = 0; i < 10; i++) pictures.add(view(hero, clip.name(), clip.duration() * i / 9, clip.name().equals("death") ? 0.3f : 0.7f, items, "diamond_sword", "shield", null));
        sheet("clips", 10, 160, pictures);
    }

    private static float lowest(ModelData avatar, AnimationClip clip, float time) {
        BakedMesh mesh = new BakedMesh(avatar);
        Pose pose = new Pose(avatar);
        pose.sample(clip, time);
        float[] vertices = mesh.rest.clone();
        mesh.deform(pose.world(), pose.shapes(), vertices);
        float low = 0;
        for (int i = 1; i < vertices.length; i += BakedMesh.STRIDE) low = Math.min(low, vertices[i]);
        return low;
    }

    @Test
    void potionsHaveTheColorOfWhatIsInside() {
        ItemModels models = new ItemModels(MinecraftItemsTest::read);
        for (String id : List.of("minecraft:potion", "minecraft:splash_potion", "minecraft:lingering_potion", "minecraft:tipped_arrow")) {
            int[] plain = Sprite.read(id, models.icon(id, 16)).pixels, green = Sprite.read(id, models.icon(id, 16, 0xFF00FF00)).pixels, red = Sprite.read(id, models.icon(id, 16, 0xFFFF0000)).pixels;
            int inside = 0;
            for (int i = 0; i < 256; i++) {
                assertEquals(plain[i] >>> 24, green[i] >>> 24, id);
                if (green[i] == red[i]) continue;
                inside++;
                assertTrue((green[i] >> 8 & 255) > (green[i] >> 16 & 255) && (red[i] >> 16 & 255) > (red[i] >> 8 & 255), id);
            }
            assertTrue(inside > 8 && inside < 200, id + " " + inside);
            assertArrayEquals(plain, Sprite.read(id, models.icon(id, 16)).pixels, "the plain one stays as it was");
            assertFalse(Arrays.equals(models.model(id, 0xFF00FF00).textures.getFirst().bytes(), models.model(id, 0xFFFF0000).textures.getFirst().bytes()), id);
        }
        assertArrayEquals(models.icon("minecraft:stone", 16), models.icon("minecraft:stone", 16, 0xFFFF0000));
    }

    @Test
    void eachEnchantedPieceShinesAlone() {
        ModelData hero = Avatar.model(MinecraftItemsTest::read, null, false, "minecraft:diamond", "minecraft:iron", "minecraft:iron", "minecraft:gold", 9);
        for (ModelData.Material m : hero.materials) {
            boolean shines = m.name().contains("diamond") || m.name().contains("gold");
            assertEquals(shines ? Glint.ARMOUR : 0, m.glint(), m.name());
        }
        assertTrue(hero.materials.stream().anyMatch(m -> m.glint() > 0));
        // Leggings and a chestplate of the same material are different pictures, but a helmet and a chestplate share theirs.
        ModelData same = Avatar.model(MinecraftItemsTest::read, null, false, "minecraft:iron", "minecraft:iron", null, null, 1);
        assertEquals(List.of(0, Glint.ARMOUR), same.materials.stream().filter(m -> m.name().contains("iron")).map(ModelData.Material::glint).sorted().toList());
        ItemModels models = new ItemModels(MinecraftItemsTest::read);
        assertTrue(Glint.on(models.model("minecraft:trident")).materials.stream().allMatch(m -> m.glint() == Glint.ENTITY));
        assertTrue(Glint.on(models.model("minecraft:diamond_sword")).materials.stream().allMatch(m -> m.glint() == Glint.ITEM));
    }

    @Test
    void theGlintOnlyBrightensAndMoves() {
        int[] icon = Sprite.read("sword", new ItemModels(MinecraftItemsTest::read).icon("minecraft:iron_sword", 32)).pixels;
        Glint glint = new Glint(MinecraftItemsTest::read);
        long brighter = 0;
        for (long time : new long[] {0, 7_000, 1_700_000_000_000L}) {
            int[] now = glint.over(icon, 32, time, 0.5, 0.75);
            for (int i = 0; i < icon.length; i++) {
                assertEquals(icon[i] >>> 24, now[i] >>> 24);
                if (icon[i] >>> 24 == 0) assertEquals(icon[i], now[i]);
                for (int shift = 0; shift < 24; shift += 8) {
                    assertTrue((now[i] >> shift & 255) >= (icon[i] >> shift & 255));
                    brighter += (now[i] >> shift & 255) - (icon[i] >> shift & 255);
                }
            }
        }
        assertTrue(brighter > 1000, "" + brighter);
        assertFalse(Arrays.equals(glint.over(icon, 32, 0, 0.5, 0.75), glint.over(icon, 32, 1000, 0.5, 0.75)), "it moves");
        assertArrayEquals(glint.over(icon, 32, 0, 0.5, 0.75), glint.over(icon, 32, 9000, 0, 0.75), "not with the speed at nothing");
        assertArrayEquals(icon, glint.over(icon, 32, 500, 0.5, 0), "nor without strength");
        assertArrayEquals(icon, new Glint(path -> null).over(icon, 32, 500, 0.5, 0.75));
        assertArrayEquals(icon, new Glint(path -> new byte[] {1, 2, 3}).over(icon, 32, 500, 0.5, 0.75));
    }

    private static ModelData dressed(int skin, String head, String chest, String legs, String feet) {
        return Avatar.model(MinecraftItemsTest::read, Avatar.defaultSkin(MinecraftItemsTest::read, skin), Avatar.defaultSlim(skin), head, chest, legs, feet);
    }

    /** The avatar in a moment of a clip, with things in its hands and on its head, turned to one side. */
    private static int[] view(ModelData avatar, String clip, float time, float yaw, ItemModels items, String right, String left, String hat) {
        BakedMesh mesh = new BakedMesh(avatar);
        Pose pose = new Pose(avatar);
        pose.sample(avatar.clip(clip), time);
        Matrix4f[] world = pose.world();
        float[] vertices = mesh.rest.clone();
        mesh.deform(world, pose.shapes(), vertices);
        Matrix4f camera = new Matrix4f().scale(0.38f).rotateX(0.35f).rotateY(yaw).translate(0, -0.95f, 0);
        Raster raster = new Raster(160, 2);
        raster.draw(mesh, vertices, camera, false, Map.of());
        String[] things = {right, left, hat}, nodes = {"right_hand", "left_hand", "head"};
        ItemModels.Place[] places = {ItemModels.Place.RIGHT_HAND, ItemModels.Place.LEFT_HAND, ItemModels.Place.HEAD};
        for (int i = 0; i < 3; i++) {
            if (things[i] == null) continue;
            BakedMesh item = new BakedMesh(items.model(things[i]));
            raster.draw(item, item.rest, new Matrix4f(camera).mul(world[avatar.nodeIndex(nodes[i])]).mul(items.placed(things[i], places[i])), false, Map.of());
        }
        return raster.pixels();
    }
}
