package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.asset.BakedMesh;
import dev.deritu.blockgine.asset.ModelData;
import dev.deritu.blockgine.core.ResourceId;
import dev.deritu.blockgine.fabric.MobShapes;
import dev.deritu.blockgine.minecraft.MinecraftModels;
import dev.deritu.blockgine.render.Camera;
import dev.deritu.blockgine.render.ModelInstance;
import dev.deritu.blockgine.render.RenderQueue;
import dev.deritu.blockgine.render.VertexBatch;
import dev.deritu.blockgine.scene.BlockGrid;
import dev.deritu.blockgine.scene.ModelRenderer;
import dev.deritu.blockgine.scene.PointLight;
import dev.deritu.blockgine.scene.Scene;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import javax.imageio.ImageIO;
import net.minecraft.SharedConstants;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.server.Bootstrap;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The generated depths with the blocks of the real Minecraft. With -Psheets=folder it saves pictures of each theme from above and as they are played. */
class DungeonPicturesTest {
    private static final String SHEETS = System.getProperty("blockgine.sheets");
    private static final int CHUNK = 24;
    private static AssetDatabase assets;
    private static final Map<String, byte[]> CHUNKS = new TreeMap<>();

    @BeforeAll
    static void start() {
        ImageIO.setUseCache(false);
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        EntityModelSet shapes = EntityModelSet.vanilla();
        assets = DepthsAssets.open(new MinecraftModels() {
            @Override
            public byte[] read(String path) {
                return MinecraftPainter.FILES.read(path);
            }

            @Override
            public Part mob(String layer) {
                return MobShapes.read(shapes, layer);
            }
        });
        assets.mount("chunks", new AssetDatabase.Source() {
            @Override
            public byte[] read(String path) {
                return CHUNKS.get(path);
            }

            @Override
            public List<String> list() {
                return List.copyOf(CHUNKS.keySet());
            }
        });
    }

    /** The grid in files that the importer of models reads. */
    private static List<String> chunks(BlockGrid grid, String name) {
        Map<String, StringBuilder> files = new TreeMap<>();
        for (int x = -260; x < 260; x++) for (int z = -260; z < 260; z++) for (int y = -16; y < 24; y++) {
            String block = grid.get(x, y, z);
            if (block == null) continue;
            int open = block.indexOf('[');
            String id = open < 0 ? block : block.substring(0, open), state = open < 0 ? "" : ", \"state\": \"" + block.substring(open + 1, block.length() - 1) + "\"";
            StringBuilder file = files.computeIfAbsent(name + "/" + Math.floorDiv(x, CHUNK) + "_" + Math.floorDiv(z, CHUNK) + "_" + Math.floorDiv(y, 12) + ".blocks", key -> new StringBuilder());
            file.append(file.isEmpty() ? "" : ",").append("{\"id\": \"").append(id.substring(10)).append('"').append(state).append(", \"at\": [").append(x).append(',').append(y).append(',').append(z).append("]}");
        }
        files.forEach((path, text) -> CHUNKS.put(path, ("{\"blocks\": [" + text + "]}").getBytes(StandardCharsets.UTF_8)));
        return List.copyOf(files.keySet());
    }

    /** Every block and every state exists in this Minecraft. */
    @Test
    void theyAreMadeOfBlocksOfMinecraft() throws Exception {
        TreeSet<String> warnings = new TreeSet<>();
        for (Theme theme : Theme.values()) {
            Scene scene = Dungeons.make(3, theme.ordinal() + 1, theme);
            List<BakedMesh> meshes = new ArrayList<>();
            for (String path : chunks(scene.all(BlockGrid.class).getFirst(), theme.id)) {
                ModelData model = assets.model(new ResourceId("chunks", path));
                for (String warning : model.warnings) warnings.add(theme + ": " + warning);
                meshes.add(new BakedMesh(model));
            }
            if (SHEETS != null) pictures(scene, theme, meshes);
        }
        assertEquals(new TreeSet<>(), warnings);
    }

    private static void pictures(Scene scene, Theme theme, List<BakedMesh> meshes) throws Exception {
        Files.createDirectories(Path.of(SHEETS));
        RenderQueue queue = new RenderQueue();
        for (BakedMesh mesh : meshes) queue.add(mesh, new Matrix4f());
        for (ModelRenderer look : scene.all(ModelRenderer.class)) model(queue, look.model, look.entity().worldMatrix());
        for (Spawner spawner : scene.all(Spawner.class)) {
            String model = switch (spawner.kind) {
                case "door" -> "door_" + theme.id;
                case "altar" -> "altar";
                case "chest" -> "chest_gold";
                case "barrel" -> "barrel_large";
                case "shrine_might", "shrine_vigor", "shrine_spirit" -> spawner.kind;
                default -> null;
            };
            if (model != null) model(queue, "crystal-depths:models/" + model + ".blocks", spawner.entity().worldMatrix());
        }
        Vector3f low = new Vector3f(1e9f), high = new Vector3f(-1e9f);
        for (Area area : scene.all(Area.class)) {
            Vector3f at = area.entity().transform.position;
            low.min(at);
            high.max(at);
        }
        Camera above = new Camera();
        above.target.set((low.x + high.x) / 2, 0, (low.z + high.z) / 2);
        above.yaw = 0;
        above.pitch = 1;
        above.distance = Math.max(high.x - low.x + 40, (high.z - low.z + 30) * 1.6f) * 0.95f;
        above.far = 1000;
        save(theme.id + "-above", picture(queue, above, scene, theme, 1800, 1000, false));
        int shot = 0;
        for (Area area : scene.all(Area.class)) {
            // The rooms themselves come first, before the corridors.
            if (area.order != shot || shot > 8) continue;
            shot++;
            if (shot != 2 && shot != 3 && shot != 5 && area.order != scene.all(Area.class).stream().mapToInt(a -> a.order).max().orElse(0)) continue;
            Camera camera = new Camera();
            camera.target.set(area.entity().transform.position).add(0, 1, 2);
            camera.yaw = 0.3f;
            camera.pitch = 0.92f;
            camera.distance = 21;
            save(theme.id + "-room" + area.order, picture(queue, camera, scene, theme, 1280, 720, true));
        }
    }

    private static void model(RenderQueue queue, String id, Matrix4f at) {
        BakedMesh mesh = new BakedMesh(assets.model(ResourceId.parse(id)));
        ModelInstance playing = ModelInstance.playing(mesh, "idle");
        (playing == null ? new ModelInstance(mesh) : playing).draw(queue, at, 0xFFFFFFFF, 0);
    }

    private static void save(String name, BufferedImage picture) throws Exception {
        ImageIO.write(picture, "png", Path.of(SHEETS, name + ".png").toFile());
    }

    /** What the shader does, slowly and without shadows. */
    private static BufferedImage picture(RenderQueue queue, Camera camera, Scene scene, Theme theme, int width, int height, boolean fog) {
        BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Vector3f sunDirection = new Vector3f(-0.4f, -1, -0.35f).normalize(), eyeAt = camera.position();
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) out.setRGB(x, y, screen(theme.fog.x, theme.fog.y, theme.fog.z));
        float[] depths = new float[width * height];
        Arrays.fill(depths, Float.NEGATIVE_INFINITY);
        Matrix4f eye = camera.projection((float) width / height).mul(camera.view(0));
        List<float[]> lights = new ArrayList<>();
        for (PointLight light : scene.all(PointLight.class)) {
            Vector3f p = light.entity().worldMatrix().getTranslation(new Vector3f());
            if (!fog || p.distance(camera.target) < 34) lights.add(new float[] {p.x, p.y + light.offsetY, p.z + 0.9f, light.radius, light.red, light.green, light.blue});
        }
        if (fog) {
            lights.sort(Comparator.comparingDouble(l -> Math.hypot(l[0] - camera.target.x, l[2] - camera.target.z)));
            while (lights.size() > 15) lights.removeLast();
            lights.add(new float[] {camera.target.x, camera.target.y + 2, camera.target.z, 9, 0.85f, 0.8f, 0.75f});
        }
        queue.batches().forEach((key, batch) -> {
            BufferedImage image = queue.texture(key) == null ? null : MinecraftPainter.read(queue.texture(key).bytes());
            ByteBuffer vertices = batch.vertices(), indices = batch.indices();
            for (int i = 0; i < batch.indexCount(); i += 3) {
                int[] at = {indices.getInt(i * 4) * VertexBatch.VERTEX_SIZE, indices.getInt(i * 4 + 4) * VertexBatch.VERTEX_SIZE, indices.getInt(i * 4 + 8) * VertexBatch.VERTEX_SIZE};
                float[][] c = new float[3][];
                Vector3f[] w = new Vector3f[3];
                boolean behind = false;
                for (int k = 0; k < 3; k++) {
                    w[k] = new Vector3f(vertices.getFloat(at[k]), vertices.getFloat(at[k] + 4), vertices.getFloat(at[k] + 8));
                    Vector4f p = eye.transform(new Vector4f(w[k], 1));
                    behind |= p.w < 0.5f;
                    c[k] = new float[] {(p.x / p.w + 1) / 2 * width, (1 - p.y / p.w) / 2 * height, 1 / p.w, vertices.getFloat(at[k] + 12) / p.w, vertices.getFloat(at[k] + 16) / p.w};
                }
                if (behind) continue;
                float area = (c[1][0] - c[0][0]) * (c[2][1] - c[0][1]) - (c[2][0] - c[0][0]) * (c[1][1] - c[0][1]);
                if (!(area < -1e-6f)) continue;
                int x0 = Math.max(0, (int) Math.min(c[0][0], Math.min(c[1][0], c[2][0]))), x1 = Math.min(width - 1, (int) Math.max(c[0][0], Math.max(c[1][0], c[2][0])) + 1);
                int y0 = Math.max(0, (int) Math.min(c[0][1], Math.min(c[1][1], c[2][1]))), y1 = Math.min(height - 1, (int) Math.max(c[0][1], Math.max(c[1][1], c[2][1])) + 1);
                if (x0 > x1 || y0 > y1) continue;
                Vector3f normal = new Vector3f(vertices.get(at[0] + 24), vertices.get(at[0] + 25), vertices.get(at[0] + 26)).div(127), tint = new Vector3f();
                for (int k = 0; k < 3; k++) tint.setComponent(k, (vertices.get(at[0] + 20 + k) & 255) / 255f);
                float glow = vertices.get(at[0] + VertexBatch.GLOW) / 127f, sun = Math.max(0, -normal.dot(sunDirection));
                double shade = normal.x * normal.x * 0.325 + normal.y * normal.y * (normal.y > 0 ? 1 : 0.218) + normal.z * normal.z * 0.612;
                for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) {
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
                    float wa = a * c[0][2] / near, wb = b * c[1][2] / near, wd = d * c[2][2] / near;
                    float wx = wa * w[0].x + wb * w[1].x + wd * w[2].x, wy = wa * w[0].y + wb * w[1].y + wd * w[2].y, wz = wa * w[0].z + wb * w[1].z + wd * w[2].z;
                    float[] lit = new float[3];
                    for (float[] light : lights) {
                        float dx = light[0] - wx, dy = light[1] - wy, dz = light[2] - wz, far = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
                        if (far >= light[3]) continue;
                        float reach = 1 - far / light[3], front = Math.max(0, (dx * normal.x + dy * normal.y + dz * normal.z) / Math.max(far, 0.01f));
                        for (int k = 0; k < 3; k++) lit[k] += light[4 + k] * reach * reach * (front * 0.85f + 0.15f) * 2;
                    }
                    double mist = fog ? Math.clamp((Math.hypot(wx - eyeAt.x, wz - eyeAt.z) - theme.fogStart) / (theme.fogEnd - theme.fogStart), 0, 1) : 0;
                    mist = mist * mist * (3 - 2 * mist);
                    double[] seen = new double[3];
                    for (int k = 0; k < 3; k++) {
                        double albedo = Math.pow((color >> 16 - 8 * k & 255) / 255.0 * tint.get(k), 2.2), up = normal.y / 2 + 0.5;
                        double light = theme.ground.get(k) * (1 - up) + theme.sky.get(k) * up + theme.sun.get(k) * sun + lit[k], over = Math.clamp(light - 0.8, 0, 0.4);
                        double value = Math.min(1, albedo * (Math.min(light, 1.2) - over * over / 0.8)) * shade * (1 - glow) + albedo * glow;
                        seen[k] = value * (1 - mist) + theme.fog.get(k) * mist;
                    }
                    out.setRGB(x, y, screen(seen[0], seen[1], seen[2]));
                }
            }
        });
        return out;
    }

    private static int screen(double red, double green, double blue) {
        int color = 0;
        for (double channel : new double[] {red, green, blue}) color = color << 8 | (int) Math.round(255 * Math.pow(Math.min(1, channel), 1 / 2.2));
        return color;
    }
}
