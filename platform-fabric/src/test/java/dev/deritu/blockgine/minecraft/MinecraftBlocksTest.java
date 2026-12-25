package dev.deritu.blockgine.minecraft;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.crystaldepths.DepthsAssets;
import dev.deritu.crystaldepths.Goods;
import dev.deritu.crystaldepths.Level;
import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.asset.BakedMesh;
import dev.deritu.blockgine.asset.ModelData;
import dev.deritu.blockgine.core.ResourceId;
import dev.deritu.blockgine.scene.ModelRenderer;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/** Every block of the real Minecraft, and the dungeon made of them. The files are read from its jar and nothing of them is kept here. */
class MinecraftBlocksTest {
    private static final MinecraftModels MINECRAFT = new MinecraftModels() {
        @Override
        public byte[] read(String path) {
            try (InputStream in = MinecraftBlocksTest.class.getResourceAsStream("/assets/minecraft/" + path)) {
                return in == null ? null : in.readAllBytes();
            } catch (IOException e) {
                return null;
            }
        }

        @Override
        public Part mob(String layer) {
            return null;
        }
    };
    private final AssetDatabase assets = DepthsAssets.open(MINECRAFT);

    private ModelData block(String id) {
        return assets.model(ResourceId.parse("minecraft:block/" + id + ".blocks"));
    }

    @Test
    void everyBlockHasAModel() throws Exception {
        URI place = MinecraftBlocksTest.class.getResource("/assets/minecraft/blockstates/stone.json").toURI();
        List<String> ids;
        try (var jar = FileSystems.newFileSystem(place, Map.of()); var list = Files.list(jar.getPath("/assets/minecraft/blockstates"))) {
            ids = list.map(p -> p.getFileName().toString().replace(".json", "")).sorted().toList();
        }
        assertTrue(ids.size() > 1200, "only " + ids.size());
        List<String> wrong = new ArrayList<>();
        Set<String> empty = new TreeSet<>();
        for (String id : ids) {
            ModelData model = block(id);
            model.validate();
            if (!model.warnings.isEmpty()) wrong.add(id + " " + model.warnings);
            if (model.triangleCount() == 0) empty.add(id);
            assertTrue(model.triangleCount() < 1500, id + " " + model.triangleCount());
            if (model.triangleCount() == 0) continue;
            BakedMesh mesh = new BakedMesh(model);
            assertTrue(mesh.max.y >= 0 && mesh.max.y < 3 && mesh.min.y > -1.1f, id + " " + mesh.min + " " + mesh.max);
        }
        assertEquals(List.of(), wrong);
        assertEquals(Set.of("air", "barrier", "cave_air", "end_gateway", "end_portal", "light", "moving_piston", "structure_void", "void_air"), empty, "what Minecraft does not draw, or draws only with code");
    }

    /** The palette leaves out exactly these. */
    @Test
    void theItemsWithoutABlockOfTheirNameAreKnown() {
        Set<String> without = new TreeSet<>();
        for (Goods goods : Goods.all()) {
            if (!goods.block) continue;
            ModelData model = block(goods.name());
            if (!model.warnings.isEmpty() || model.triangleCount() == 0) without.add(goods.name());
        }
        without.removeAll(Set.of("air", "barrier", "light", "structure_void"));
        assertEquals(new TreeSet<>(Set.of("redstone", "string", "powder_snow_bucket", "cocoa_beans", "wheat_seeds", "pumpkin_seeds", "melon_seeds", "torchflower_seeds", "beetroot_seeds", "pitcher_pod",
                "carrot", "potato", "sweet_berries", "glow_berries")), without);
    }

    @Test
    void theDungeonIsMadeOfBlocks() {
        int count = 0;
        for (ResourceId id : assets.models(DepthsAssets.NAMESPACE)) {
            if (!id.path().endsWith(".blocks")) continue;
            count++;
            ModelData model = assets.model(id);
            model.validate();
            assertEquals(List.of(), model.warnings, id.toString());
            assertTrue(model.triangleCount() > 0 && model.triangleCount() <= 1300, id + " " + model.triangleCount());
        }
        assertTrue(count > 40, "only " + count);
    }

    /** What the solid boxes and the rules count on, from the models that the dungeon had before. */
    @Test
    void itKeepsItsMeasures() {
        size("wall", -2, 0, -0.5f, 2, 4, 0.5f);
        size("wall_cracked", -2, 0, -0.5f, 2, 4, 0.6f);
        size("wall_doorway", -2, 0, -0.5f, 2, 4, 0.5f);
        size("wall_gated", -2, 0, -0.5f, 2, 4, 0.5f);
        size("wall_corner", -2, 0, -0.5f, 0.5f, 4, 2);
        size("pillar", -0.75f, 0, -0.75f, 0.75f, 4, 0.75f);
        size("barrel_large", -0.75f, 0, -0.75f, 0.75f, 1.5f, 0.75f);
        size("chest_gold", -0.75f, 0, -0.7f, 0.75f, 1.35f, 0.75f);
        size("platform", -1.5f, -0.2f, -1.5f, 1.5f, 0.3f, 1.5f);
        size("spikes", -0.95f, 0, -0.95f, 0.95f, 0.85f, 0.95f);
        size("crystal", -0.4f, 0.05f, -0.4f, 0.4f, 1.35f, 0.4f);
        size("altar", -1, 0, -1, 1, 1.88f, 1);
        for (String floor : List.of("floor_tile_large", "floor_tile_dark")) size(floor, -2, -0.95f, -2, 2, 0.05f, 2);
    }

    private void size(String name, float x0, float y0, float z0, float x1, float y1, float z1) {
        BakedMesh mesh = new BakedMesh(assets.model(DepthsAssets.id("models/" + name + ".blocks")));
        assertTrue(mesh.min.distance(new Vector3f(x0, y0, z0)) < 0.2f && mesh.max.distance(new Vector3f(x1, y1, z1)) < 0.2f, name + " " + mesh.min + " " + mesh.max);
    }

    /** The ray tracer draws 128 textures at once, and the characters need some too. */
    @Test
    void theWholeLevelIsLight() {
        int triangles = 0;
        Set<String> textures = new HashSet<>();
        for (ModelRenderer look : Level.serializer().read(DepthsAssets.text(assets, "scenes/dungeon.scene.json")).all(ModelRenderer.class)) {
            ModelData model = assets.model(ResourceId.parse(look.model));
            triangles += model.triangleCount();
            model.textures.forEach(texture -> textures.add(texture.name()));
        }
        assertTrue(triangles < 60_000, "triangles " + triangles);
        assertTrue(textures.size() < 90, "textures " + textures.size());
    }
}
