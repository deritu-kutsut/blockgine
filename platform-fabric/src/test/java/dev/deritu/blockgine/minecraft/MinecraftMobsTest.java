package dev.deritu.blockgine.minecraft;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.crystaldepths.DepthsAssets;
import dev.deritu.crystaldepths.DepthsView;
import dev.deritu.blockgine.animation.AnimationClip;
import dev.deritu.blockgine.animation.Pose;
import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.asset.BakedMesh;
import dev.deritu.blockgine.asset.ModelData;
import dev.deritu.blockgine.audio.AudioOutput;
import dev.deritu.blockgine.fabric.MobShapes;
import dev.deritu.blockgine.net.EntityState;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.SharedConstants;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.server.Bootstrap;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Every mob of the real Minecraft: its shapes are in its code and its pictures in its jar, and nothing of them is kept here. */
class MinecraftMobsTest {
    private static final String SHEETS = System.getProperty("blockgine.sheets");
    private static MinecraftModels minecraft;

    @BeforeAll
    static void start() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        EntityModelSet shapes = EntityModelSet.vanilla();
        minecraft = new MinecraftModels() {
            @Override
            public byte[] read(String path) {
                try (InputStream in = MinecraftMobsTest.class.getResourceAsStream("/assets/minecraft/" + path)) {
                    return in == null ? null : in.readAllBytes();
                } catch (IOException e) {
                    return null;
                }
            }

            @Override
            public Part mob(String layer) {
                return MobShapes.read(shapes, layer);
            }
        };
    }

    private static ModelData load(MobImporter importer, Mobs.Mob mob) {
        String holds = mob.holds() == null ? "" : ", \"holds\": \"" + mob.holds() + "\"";
        return importer.load(mob.name(), ("{\"mob\": \"" + mob.name() + "\"" + holds + "}").getBytes(StandardCharsets.UTF_8), null);
    }

    private static float[] pose(BakedMesh mesh, String clip, float time) {
        Pose pose = new Pose(mesh.model);
        pose.sample(mesh.model.clip(clip), time);
        float[] out = new float[mesh.vertexCount * BakedMesh.STRIDE];
        mesh.deform(pose.world(), pose.shapes(), out);
        return out;
    }

    private static Vector3f[] box(float[] vertices) {
        Vector3f low = new Vector3f(Float.MAX_VALUE), high = new Vector3f(-Float.MAX_VALUE);
        for (int i = 0; i < vertices.length; i += BakedMesh.STRIDE) {
            Vector3f p = new Vector3f(vertices[i], vertices[i + 1], vertices[i + 2]);
            low.min(p);
            high.max(p);
        }
        return new Vector3f[] {low, high};
    }

    @Test
    void everyMobHasItsShapeItsPicturesAndItsClips() throws Exception {
        MobImporter importer = new MobImporter(() -> minecraft);
        load(importer, Mobs.get("zombie"));
        List<String> failed = new ArrayList<>();
        List<Long> times = new ArrayList<>();
        StringBuilder report = new StringBuilder();
        for (Mobs.Mob mob : Mobs.all()) {
            long start = System.nanoTime();
            ModelData model = load(importer, mob);
            times.add(System.nanoTime() - start);
            BakedMesh mesh = new BakedMesh(model);
            if (!model.warnings.isEmpty()) failed.add(mob.name() + " " + model.warnings);
            assertTrue(model.textures.stream().allMatch(ModelData.Texture::crisp), mob.name());
            assertEquals(MobClips.NAMES, model.clips.stream().map(AnimationClip::name).toList(), mob.name());
            Vector3f[] rest = box(mesh.rest);
            float tall = rest[1].y - Math.max(0, rest[0].y);
            report.append(String.format("%s %.2f (%.2f) wide %.2f from %.2f, %d triangles, %d joints, %.1f ms%n", mob.name(), tall, mob.height(), rest[1].x - rest[0].x, rest[0].y,
                    model.triangleCount(), model.nodes.size(), times.getLast() / 1e6));
            if (tall < mob.height() * 0.25f || tall > mob.height() * 2.6f || rest[0].y < -0.05f) failed.add(mob.name() + " measures " + tall + " from " + rest[0].y);
            for (AnimationClip clip : model.clips) {
                for (float share : new float[] {0, 0.25f, 0.5f, 0.75f, 1}) {
                    for (float number : pose(mesh, clip.name(), clip.duration() * share)) assertTrue(Float.isFinite(number), mob.name() + " " + clip.name());
                }
            }
            Vector3f[] dead = box(pose(mesh, "death", 9));
            if (Math.abs(dead[0].y) > 0.25f * mob.height()) failed.add(mob.name() + " lies at " + dead[0].y);
        }
        times.sort(null);
        report.append("models ").append(times.size()).append(", usual ").append(times.get(times.size() / 2) / 1e6).append(" ms, worst ").append(times.getLast() / 1e6).append(" ms");
        System.out.println(report.substring(report.lastIndexOf("models")));
        if (SHEETS != null) {
            Files.writeString(Path.of(SHEETS, "report.txt"), report + "\n" + String.join("\n", failed));
            sheets(importer);
        }
        assertEquals(List.of(), failed);
        assertTrue(times.get(times.size() / 2) < 60_000_000, "too slow");
    }

    /** What has a spawn egg is a mob, so a new Minecraft with a mob that is not here fails. */
    @Test
    void noMobIsLeftOut() throws Exception {
        URI place = MinecraftMobsTest.class.getResource("/assets/minecraft/items/stone.json").toURI();
        Set<String> eggs = new HashSet<>();
        try (var jar = FileSystems.newFileSystem(place, Map.of()); var list = Files.list(jar.getPath("/assets/minecraft/items"))) {
            list.map(p -> p.getFileName().toString()).filter(n -> n.endsWith("_spawn_egg.json")).forEach(n -> eggs.add(n.replace("_spawn_egg.json", "")));
        }
        assertTrue(eggs.size() > 75, "only " + eggs.size());
        eggs.removeAll(Mobs.kinds());
        assertEquals(Set.of(), eggs);
    }

    /** The enemies of the dungeon with their real shapes: a golem breaks without changing its bones, and all are about as large as the rules think. */
    @Test
    void theEnemiesOfTheDungeonAreMobs() throws IOException {
        AssetDatabase assets = DepthsAssets.open(minecraft);
        String[] files = {"hero", "minion", "warrior", "mage", "golem", "golem_cracked_low", "golem_cracked_medium", "golem_cracked_high", "bolt"};
        float[] heights = {2.3f, 2.4f, 2.6f, 2.4f, 4, 4, 4, 4, 0.6f};
        Raster raster = new Raster(1100, 2);
        for (int i = 0; i < files.length; i++) {
            ModelData model = assets.model(DepthsAssets.id("models/" + files[i] + ".mob"));
            assertEquals(List.of(), model.warnings, files[i]);
            BakedMesh mesh = new BakedMesh(model);
            Vector3f[] box = box(mesh.rest);
            assertEquals(heights[i], box[1].y - box[0].y, 0.25f, files[i]);
            for (int row = 0; row < 3; row++) {
                String clip = row == 0 ? "idle" : row == 1 ? files[i].equals("mage") ? "shoot" : "attack" : "slam";
                raster.draw(mesh, pose(mesh, clip, model.clip(clip).duration() / 2), new Matrix4f().scale(1 / 25f).rotateX(0.35f).rotateY(-0.4f).translate(i * 2.7f - 11, 6 - row * 7, i * -1.1f + 4), false, Map.of());
            }
        }
        if (SHEETS != null) Files.write(Path.of(SHEETS, "enemies.png"), Sprite.encode(1100, 1100, Arrays.stream(raster.pixels()).map(p -> Raster.over(p, 0xFFFFFF, 1, 0xFF7090A0)).toArray()));

        DepthsView view = new DepthsView(assets, DepthsAssets.level(assets), AudioOutput.SILENT);
        List<Set<String>> seen = new ArrayList<>();
        for (float health : new float[] {1, 0.7f, 0.4f, 0.1f, 0, 1}) {
            view.update(Map.of(1, new EntityState(1, "golem", 5, 0, 5, 0, 0, "attack", 3, health)), 1, 0.05f);
            seen.add(view.draw().batches().entrySet().stream().filter(batch -> batch.getValue().vertexCount() > 0).map(Map.Entry::getKey).filter(picture -> !picture.isEmpty()).collect(Collectors.toSet()));
        }
        assertEquals(4, new HashSet<>(seen).size(), "whole, and with few, some and many cracks: " + seen);
        assertEquals(seen.get(3), seen.get(4));
        assertEquals(seen.get(0), seen.get(5));
    }

    private static void sheets(MobImporter importer) throws IOException {
        List<int[]> all = new ArrayList<>();
        StringBuilder names = new StringBuilder();
        for (Mobs.Mob mob : Mobs.all()) {
            BakedMesh mesh = new BakedMesh(load(importer, mob));
            all.add(picture(mesh, mesh.rest, 180));
            if (all.size() % 7 == 1) names.append('\n').append((all.size() - 1) / 7).append(':');
            names.append(' ').append(mob.name());
        }
        Files.writeString(Path.of(SHEETS, "names.txt"), names);
        for (int page = 0; page * 35 < all.size(); page++) sheet("mobs-" + page, all.subList(page * 35, Math.min(all.size(), page * 35 + 35)), 7, 180);
        for (String kind : Mobs.kinds()) {
            Mobs.Mob mob = Mobs.get(kind);
            BakedMesh mesh = new BakedMesh(load(importer, mob));
            List<int[]> poses = new ArrayList<>();
            for (String clip : MobClips.NAMES) {
                for (int i = 0; i < 7; i++) poses.add(picture(mesh, pose(mesh, clip, mesh.model.clip(clip).duration() * i / 6f), 130));
            }
            sheet("clips-" + kind, poses, 7, 130);
        }
    }

    private static int[] picture(BakedMesh mesh, float[] vertices, int side) {
        Vector3f[] box = box(mesh.rest);
        float most = Math.max(box[1].y - Math.min(0, box[0].y), Math.max(box[1].x - box[0].x, box[1].z - box[0].z)) * 1.35f;
        Raster raster = new Raster(side, 2);
        Matrix4f eye = new Matrix4f().translate(0, 0, 0).scale(1 / most).rotateX(0.35f).rotateY(-0.6f).translate(0, -(box[1].y + box[0].y) / 2, 0);
        raster.draw(mesh, vertices, eye, false, Map.of());
        int[] pixels = raster.pixels();
        for (int i = 0; i < pixels.length; i++) pixels[i] = Raster.over(pixels[i], 0xFFFFFF, 1, 0xFF7090A0);
        return pixels;
    }

    private static void sheet(String name, List<int[]> pictures, int columns, int side) throws IOException {
        int rows = (pictures.size() + columns - 1) / columns, width = columns * side;
        int[] sheet = new int[width * rows * side];
        Arrays.fill(sheet, 0xFF404040);
        for (int i = 0; i < pictures.size(); i++) {
            for (int y = 0; y < side; y++) System.arraycopy(pictures.get(i), y * side, sheet, (i / columns * side + y) * width + i % columns * side, side);
        }
        Files.write(Path.of(SHEETS, name + ".png"), Sprite.encode(width, rows * side, sheet));
    }
}
