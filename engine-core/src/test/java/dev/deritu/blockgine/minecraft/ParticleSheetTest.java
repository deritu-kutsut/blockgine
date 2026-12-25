package dev.deritu.blockgine.minecraft;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.asset.BakedMesh;
import dev.deritu.blockgine.asset.ModelData;
import dev.deritu.blockgine.game.PluginGame;
import dev.deritu.blockgine.render.Camera;
import dev.deritu.blockgine.render.Particles;
import dev.deritu.blockgine.render.RenderQueue;
import dev.deritu.blockgine.render.VertexBatch;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ParticleSheetTest {
    private final Map<String, byte[]> files = new HashMap<>();

    private void picture(String name, int side, int color) {
        int[] pixels = new int[side * side];
        Arrays.fill(pixels, color);
        files.put("textures/particle/" + name + ".png", Sprite.encode(side, side, pixels));
    }

    private void particle(String name, String textures) {
        files.put("particles/" + name + ".json", ("{\"textures\":[" + textures + "]}").getBytes(StandardCharsets.UTF_8));
    }

    private ParticleSheet sheet() {
        picture("a", 8, 0xFFFF0000);
        picture("b", 32, 0xFF00FF00);
        picture("large", 512, 0xFF0000FF);
        particle("smoke", "\"minecraft:a\",\"b\"");
        particle("flame", "\"minecraft:large\"");
        particle("heart", "\"minecraft:missing\"");
        particle("crit", "{");
        return ParticleSheet.read(files::get);
    }

    private static int color(ParticleSheet sheet, String name, float age) {
        Sprite all = Sprite.read("sheet", sheet.texture.bytes());
        float[] uv = sheet.frame(name, age, 0);
        assertEquals(all.at(uv[0], uv[1]), all.at(uv[2], uv[3]), "nothing of its neighbours");
        return all.at(uv[0], uv[1]);
    }

    @Test
    void findsEachPictureByAge() {
        ParticleSheet sheet = sheet();
        assertEquals(0xFFFF0000, color(sheet, "smoke", 0));
        assertEquals(0xFF00FF00, color(sheet, "smoke", 1));
        assertEquals(0xFF0000FF, color(sheet, "flame", 0.5f));
        assertTrue(sheet.steady("flame") && !sheet.steady("smoke"));
        assertNull(sheet.frame("heart", 0, 0));
        assertNull(sheet.frame("crit", 0, 0));
        assertNull(sheet.frame("anything", 0, 0));
        assertNull(ParticleSheet.read(path -> null), "without Minecraft");
    }

    @Test
    void theGameOfAPluginGetsThem() {
        PluginGame.Files plugin = new PluginGame.Files(new AssetDatabase(), null);
        assertNull(plugin.particles().sheet, "without Minecraft");
        picture("a", 8, 0xFFFF0000);
        particle("smoke", "\"minecraft:a\"");
        plugin.assets().extensions().minecraft = new MinecraftModels() {
            @Override
            public byte[] read(String path) {
                return files.get(path);
            }

            @Override
            public Part mob(String layer) {
                return null;
            }
        };
        assertNotNull(plugin.particles().sheet.frame("smoke", 0, 0));
    }

    @Test
    void particlesShareOneBatchAndTheRestArePlain() {
        Particles particles = new Particles();
        particles.burst(0, 1, 0, 5, 1, 0.1f, 1, 0, new Particles.Kind("smoke", 0xFF000000, 0xFFFFFFFF, 0));
        particles.burst(0, 1, 0, 5, 1, 0.1f, 1, 0, new Particles.Kind("flame", 0xFFFFFFFF, 0xFFFFFFFF, 1));
        particles.burst(0, 1, 0, 3, 1, 0.1f, 1, 0, 0xFFFF0000);
        RenderQueue queue = new RenderQueue();
        particles.draw(queue, new Camera(), 0);
        assertEquals(java.util.Set.of(RenderQueue.PLAIN), queue.batches().keySet(), "before its pictures are there");
        particles.sheet = sheet();
        queue.clear();
        particles.draw(queue, new Camera(), 0);
        assertEquals(2, queue.batches().size());
        queue.batches().forEach((key, batch) -> {
            assertEquals(key.isEmpty() ? 3 * 24 : 10 * 6, batch.indexCount());
            assertEquals(!key.isEmpty(), RenderQueue.cut(key));
            assertEquals(!key.isEmpty(), RenderQueue.crisp(key));
            if (!key.isEmpty()) assertSame(particles.sheet.texture, queue.texture(key));
        });
    }

    @Test
    void crumbsHaveThePictureOfWhatBreaks() {
        Mesh mesh = new Mesh();
        ModelData model = new ModelData("crumb");
        model.nodes.add(new ModelData.Node("all", -1, new org.joml.Vector3f(), new org.joml.Quaternionf(), new org.joml.Vector3f(1)));
        int[] pixels = new int[256];
        Arrays.fill(pixels, 0xFF123456);
        mesh.face(Sprite.of("minecraft:textures/block/stone.png", 16, 16, pixels), 0xFF8000, true, new org.joml.Vector3f(0, 1, 0), new org.joml.Vector3f(), new org.joml.Vector3f(1, 1, 0), 0, 0, 1, 1, new org.joml.Vector3f(0, 0, 1));
        mesh.addTo(model, 0);
        Particles particles = new Particles();
        particles.crumbs(0, 1, 0, 4, 1, 0.1f, 1, 9, new BakedMesh(model), 0xFFFFFFFF);
        particles.crumbs(0, 1, 0, 2, 1, 0.1f, 1, 9, new BakedMesh(new ModelData("nothing")), 0xFFFFFFFF);
        RenderQueue queue = new RenderQueue();
        particles.draw(queue, new Camera(), 0);
        assertEquals(List.of(4 * 6, 2 * 24), queue.batches().values().stream().map(VertexBatch::indexCount).toList());
        assertEquals(1, model.materials.getFirst().roughness(), "blocks are matt");
    }

    @Test
    void onlyPolishedBlocksReflect() {
        Map<String, Float> expected = Map.of("block/stone", 1f, "block/packed_ice", 0.2f, "block/amethyst_block", 0.2f, "block/iron_block", 0.5f, "block/spruce_planks", 1f, "block/white_stained_glass", 0.2f, "item/iron_sword", 1f);
        expected.forEach((name, roughness) -> {
            Mesh mesh = new Mesh();
            mesh.face(Sprite.of("minecraft:textures/" + name + ".png", 1, 1, new int[] {-1}), -1, false, new org.joml.Vector3f(0, 1, 0), new org.joml.Vector3f(), new org.joml.Vector3f(1, 1, 0), 0, 0, 1, 1, new org.joml.Vector3f(0, 0, 1));
            ModelData model = new ModelData(name);
            mesh.addTo(model, 0);
            assertEquals(roughness, model.materials.getFirst().roughness(), name);
        });
    }
}
