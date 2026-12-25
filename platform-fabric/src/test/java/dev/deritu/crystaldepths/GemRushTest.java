package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.examples.gemrush.GemRushPlugin;
import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.asset.BakedMesh;
import dev.deritu.blockgine.asset.ModelData;
import dev.deritu.blockgine.audio.AudioOutput;
import dev.deritu.blockgine.core.ResourceId;
import dev.deritu.blockgine.fabric.MobShapes;
import dev.deritu.blockgine.game.GameView;
import dev.deritu.blockgine.game.PluginGame;
import dev.deritu.blockgine.game.PluginMatch;
import dev.deritu.blockgine.input.InputMap;
import dev.deritu.blockgine.minecraft.MinecraftModels;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.net.InputCommand;
import dev.deritu.blockgine.net.NetGame;
import dev.deritu.blockgine.render.LightRig;
import dev.deritu.blockgine.render.RenderQueue;
import dev.deritu.blockgine.render.VertexBatch;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.SharedConstants;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The example Gem Rush with the blocks, mobs, items, particles and sounds of the real Minecraft. With -Psheets=folder it saves pictures of a match. */
class GemRushTest {
    private static final String SHEETS = System.getProperty("blockgine.sheets");

    @TempDir
    Path folder;
    private final AssetDatabase shared = new AssetDatabase();
    private final Set<String> sounds = new TreeSet<>();
    private final AudioOutput audio = (sound, volume, pitch, pan) -> sounds.add(sound);
    private final PluginMatch.Entry entry = new PluginMatch.Entry("gem-rush:arena", "Gem Rush", "1.0", new Staged());

    /** Its real view over a moment with everything at once, which no match has. */
    private static final class Staged implements PluginGame {
        @Override
        public NetGame rules(Files files) {
            return new Moment();
        }

        @Override
        public GameView view(Files files, AudioOutput audio) {
            return new GemRushPlugin().view(files, audio);
        }
    }

    private static final class Moment implements NetGame {
        @Override
        public int maxPlayers() {
            return 1;
        }

        @Override
        public void join(int player, String name) {}

        @Override
        public void leave(int player) {}

        @Override
        public void input(int player, InputCommand command, float seconds) {}

        @Override
        public void tick(float seconds) {}

        @Override
        public List<EntityState> entities() {
            List<EntityState> all = new ArrayList<>();
            all.add(new EntityState(500, "sweeper", 0, 0, 0, 0.5f, 0, "", 0, 0));
            all.add(new EntityState(501, "boulder", -14.5f, 0, -6.5f, (float) Math.PI / 2, 0, "warning", 0, 0));
            all.add(new EntityState(502, "boulder", 8, 0, 3, (float) Math.PI, 0.01f, "rolling", 0, 0));
            for (int i = 0; i < 8; i++) all.add(new EntityState(i + 1, "player:" + i + ":Player " + i, i * 3 - 10, 0, i % 2 * 9 - 4, i * 0.8f, 0, i == 5 ? "stunned" : "", 0, i));
            for (int i = 0; i < 12; i++) all.add(new EntityState(1000 + i, "gem", i * 2 - 11, 0, i % 3 * 5 - 5.2f, 0, 0, "", 0, 0));
            return all;
        }

        @Override
        public Map<String, Float> stats(int player) {
            Map<String, Float> stats = new HashMap<>(Map.of("phase", 1f, "time", 42f, "best", 87f, "rest", 0.6f));
            for (int i = 1; i <= 8; i++) stats.put("score:" + i, i * 7f);
            return stats;
        }

        @Override
        public List<GameEvent> drainEvents() {
            return List.of();
        }
    }

    @BeforeEach
    void start() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        EntityModelSet shapes = EntityModelSet.vanilla();
        shared.extensions().minecraft = new MinecraftModels() {
            @Override
            public byte[] read(String path) {
                return MinecraftPainter.FILES.read(path);
            }

            @Override
            public Part mob(String layer) {
                return MobShapes.read(shapes, layer);
            }
        };
    }

    private void size(AssetDatabase assets, String name, float x0, float y0, float z0, float x1, float y1, float z1) {
        ModelData model = assets.model(new ResourceId("gem-rush", "models/" + name + ".blocks"));
        assertEquals(List.of(), model.warnings, name);
        BakedMesh mesh = new BakedMesh(model);
        assertTrue(mesh.min.distance(new Vector3f(x0, y0, z0)) < 0.02f && mesh.max.distance(new Vector3f(x1, y1, z1)) < 0.02f, name + " " + mesh.min + " " + mesh.max);
    }

    /** What the rules of the plugin count on. */
    @Test
    void itsModelsAreAsLargeAsItsRules() {
        AssetDatabase assets = PluginMatch.files(entry, shared, List.of(), folder).assets();
        size(assets, "boulder", -0.9f, -0.9f, -0.9f, 0.9f, 0.9f, 0.9f);
        size(assets, "arm", -1.5f, 0, -0.25f, 1.5f, 0.5f, 0.25f);
        size(assets, "base", -1.9f, -0.435f, -1.9f, 1.9f, 0.04f, 1.9f);
        size(assets, "obstacle", -1, 0, -0.5f, 1, 1, 0.5f);
        for (String gem : List.of("emerald", "diamond", "amethyst_shard")) assertEquals(List.of(), assets.model(new ResourceId("gem-rush", "models/" + gem + ".blocks")).warnings, gem);
        ModelData arena = assets.model(new ResourceId("gem-rush", "models/arena.blocks"));
        assertEquals(List.of(), arena.warnings);
        assertTrue(arena.triangleCount() < 60_000, "triangles " + arena.triangleCount());
    }

    @Test
    void everythingIsOfMinecraft() throws Exception {
        try (PluginMatch match = PluginMatch.host(entry, PluginMatch.files(entry, shared, List.of(), folder), audio, new InputMap(), "Ana", null, 0)) {
            for (int i = 0; i < 40; i++) match.update(1 / 30f, 1280, 720);
            for (String name : List.of("pickup", "scored", "hit", "dash", "boulder", "go", "over")) match.view().event(new GameEvent(name, 4, -1, 0, 5, 3));
            for (int i = 0; i < 4; i++) match.update(1 / 30f, 1280, 720);
            assertFalse(match.failed());
            List<RenderQueue> queues = new ArrayList<>(match.view().still());
            queues.add(match.view().draw());
            Flats flats = new Flats();
            for (int i = 0; i < queues.size(); i++) flats.add("part " + i, queues.get(i));
            assertEquals(List.of(), flats.clashes(true).entrySet().stream().filter(clash -> !clash.getValue().opposite).toList(), "nothing flickers");
            // Only the ring around the own sheep is without a picture: 40 parts of two triangles.
            assertEquals(40 * 6, queues.stream().map(queue -> queue.batches().get(RenderQueue.PLAIN)).filter(batch -> batch != null).mapToInt(VertexBatch::vertexCount).sum());
            assertTrue(queues.getLast().batches().keySet().stream().anyMatch(RenderQueue::cut), "the particles have their pictures");
            sounds.stream().filter(sound -> sound.contains(":")).forEach(sound -> assertTrue(BuiltInRegistries.SOUND_EVENT.containsKey(Identifier.parse(sound)), sound));
            assertTrue(sounds.size() >= 7, sounds::toString);

            MinecraftPainter painter = new MinecraftPainter(1280, 720);
            if (SHEETS != null) picture(painter.out, match.view(), queues);
            match.drawInterface(painter);
            assertFalse(match.failed());
            assertEquals(List.of(), painter.missing);
            if (SHEETS != null) painter.save(Path.of(SHEETS, "gem-rush.png"));
        }
    }

    /** What the shader does, slowly: its light without shadows. */
    static void picture(BufferedImage out, GameView view, List<RenderQueue> queues) {
        int width = out.getWidth(), height = out.getHeight();
        LightRig lights = view.lights();
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) out.setRGB(x, y, screen(lights.fogColor.x, lights.fogColor.y, lights.fogColor.z));
        float[] depths = new float[width * height];
        Arrays.fill(depths, Float.NEGATIVE_INFINITY);
        Matrix4f eye = view.camera().projection((float) width / height).mul(view.camera().view(view.time()));
        for (RenderQueue queue : queues) {
            queue.batches().forEach((key, batch) -> {
                BufferedImage image = queue.texture(key) == null ? null : MinecraftPainter.read(queue.texture(key).bytes());
                ByteBuffer vertices = batch.vertices(), indices = batch.indices();
                for (int i = 0; i < batch.indexCount(); i += 3) {
                    int[] at = {indices.getInt(i * 4) * VertexBatch.VERTEX_SIZE, indices.getInt(i * 4 + 4) * VertexBatch.VERTEX_SIZE, indices.getInt(i * 4 + 8) * VertexBatch.VERTEX_SIZE};
                    float[][] c = new float[3][];
                    for (int k = 0; k < 3; k++) {
                        Vector4f p = eye.transform(new Vector4f(vertices.getFloat(at[k]), vertices.getFloat(at[k] + 4), vertices.getFloat(at[k] + 8), 1));
                        c[k] = new float[] {(p.x / p.w + 1) / 2 * width, (1 - p.y / p.w) / 2 * height, 1 / p.w, vertices.getFloat(at[k] + 12) / p.w, vertices.getFloat(at[k] + 16) / p.w};
                    }
                    float area = (c[1][0] - c[0][0]) * (c[2][1] - c[0][1]) - (c[2][0] - c[0][0]) * (c[1][1] - c[0][1]);
                    // The front goes counterclockwise, with the height of the screen downwards.
                    if (!(area < -1e-6f)) continue;
                    Vector3f normal = new Vector3f(vertices.get(at[0] + 24), vertices.get(at[0] + 25), vertices.get(at[0] + 26)).div(127), tint = new Vector3f();
                    for (int k = 0; k < 3; k++) tint.setComponent(k, (vertices.get(at[0] + 20 + k) & 255) / 255f);
                    float glow = vertices.get(at[0] + VertexBatch.GLOW) / 127f, sun = Math.max(0, -normal.dot(lights.sunDirection));
                    double shade = normal.x * normal.x * 0.325 + normal.y * normal.y * (normal.y > 0 ? 1 : 0.218) + normal.z * normal.z * 0.612;
                    for (int y = Math.max(0, (int) min(c, 1)); y < Math.min(height, min(c, 1) + 2 + spread(c, 1)); y++) {
                        for (int x = Math.max(0, (int) min(c, 0)); x < Math.min(width, min(c, 0) + 2 + spread(c, 0)); x++) {
                            float px = x + 0.5f, py = y + 0.5f;
                            float b = ((px - c[0][0]) * (c[2][1] - c[0][1]) - (c[2][0] - c[0][0]) * (py - c[0][1])) / area, d = ((c[1][0] - c[0][0]) * (py - c[0][1]) - (px - c[0][0]) * (c[1][1] - c[0][1])) / area, a = 1 - b - d;
                            if (a < 0 || b < 0 || d < 0) continue;
                            float near = a * c[0][2] + b * c[1][2] + d * c[2][2];
                            if (near <= depths[y * width + x]) continue;
                            int color = 0xFFFFFFFF;
                            if (image != null) {
                                float u = (a * c[0][3] + b * c[1][3] + d * c[2][3]) / near, v = (a * c[0][4] + b * c[1][4] + d * c[2][4]) / near;
                                color = image.getRGB(Math.floorMod((int) (u * image.getWidth()), image.getWidth()), Math.floorMod((int) (v * image.getHeight()), image.getHeight()));
                            }
                            if (color >>> 24 < 26) continue;
                            depths[y * width + x] = near;
                            double[] seen = new double[3];
                            for (int k = 0; k < 3; k++) {
                                double albedo = Math.pow((color >> 16 - 8 * k & 255) / 255.0 * tint.get(k), 2.2), up = normal.y / 2 + 0.5;
                                double light = lights.groundColor.get(k) * (1 - up) + lights.skyColor.get(k) * up + lights.sunColor.get(k) * sun, over = Math.clamp(light - 0.8, 0, 0.4);
                                seen[k] = Math.min(1, albedo * (Math.min(light, 1.2) - over * over / 0.8)) * shade * (1 - glow) + albedo * glow;
                            }
                            out.setRGB(x, y, screen(seen[0], seen[1], seen[2]));
                        }
                    }
                }
            });
        }
    }

    private static float min(float[][] corners, int axis) {
        return Math.min(corners[0][axis], Math.min(corners[1][axis], corners[2][axis]));
    }

    private static float spread(float[][] corners, int axis) {
        return Math.max(corners[0][axis], Math.max(corners[1][axis], corners[2][axis])) - min(corners, axis);
    }

    private static int screen(double red, double green, double blue) {
        int color = 0;
        for (double channel : new double[] {red, green, blue}) color = color << 8 | (int) Math.round(255 * Math.pow(Math.min(1, channel), 1 / 2.2));
        return color;
    }
}
