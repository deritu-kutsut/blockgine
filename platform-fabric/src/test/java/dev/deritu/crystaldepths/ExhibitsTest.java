package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import com.sun.management.ThreadMXBean;
import dev.deritu.blockgine.asset.BakedMesh;
import dev.deritu.blockgine.fabric.Exhibits;
import dev.deritu.blockgine.render.Camera;
import dev.deritu.blockgine.render.Detail;
import dev.deritu.blockgine.render.ModelInstance;
import dev.deritu.blockgine.render.RenderQueue;
import dev.deritu.blockgine.render.VertexBatch;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import javax.imageio.ImageIO;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;

/** The models that the self test shows, drawn here without a graphics card, and what levels of detail save. */
class ExhibitsTest {
    private static final int WIDTH = 960, HEIGHT = 540;
    private final Map<String, BufferedImage> images = new HashMap<>();

    private Vector3f pixel(RenderQueue queue, String key, float u, float v) {
        BufferedImage image = images.computeIfAbsent(key, k -> {
            try {
                return ImageIO.read(new ByteArrayInputStream(queue.texture(k).bytes()));
            } catch (IOException e) {
                throw new AssertionError(e);
            }
        });
        int rgb = image.getRGB((int) ((u - Math.floor(u)) * image.getWidth()) % image.getWidth(), (int) ((v - Math.floor(v)) * image.getHeight()) % image.getHeight());
        return new Vector3f(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255).div(255);
    }

    /** The same as in scene.glsl. */
    private static Vector3f bumped(Vector3f normal, Vector4f tangent, Vector3f picture) {
        Vector3f right = new Vector3f(tangent.x, tangent.y, tangent.z);
        right.sub(new Vector3f(normal).mul(normal.dot(right)));
        if (right.lengthSquared() < 0.0001f) return normal;
        right.normalize();
        Vector3f up = normal.cross(right, new Vector3f()).mul(tangent.w < 0 ? -1 : 1), bump = new Vector3f(picture).mul(255).sub(128, 128, 128).div(127);
        float strength = Math.abs(tangent.w) * 127 / 32;
        return right.mul(bump.x * strength).add(up.mul(bump.y * strength)).add(new Vector3f(normal).mul(Math.max(bump.z, 0.05f))).normalize();
    }

    /** A lamp by the camera to the left and above, a mirror of the sky, and nothing else: enough to see where each image is. */
    private int draw(RenderQueue queue, Camera camera, Detail.Eye eye, BufferedImage out, float[] depth) {
        Matrix4f view = camera.projection((float) WIDTH / HEIGHT).mul(camera.view(0));
        Vector3f from = camera.position(), lamp = new Vector3f(-0.5f, 0.6f, 0.6f).normalize();
        int drawn = 0;
        for (var entry : queue.batches().entrySet()) {
            VertexBatch batch = entry.getValue();
            String[] looks = queue.images(entry.getKey());
            ByteBuffer v = batch.vertices(), d = batch.details(), all = batch.allIndices();
            int level = batch.detail() == null ? 0 : batch.detail().seen(eye), first = level == 0 ? 0 : batch.end(level - 1), end = level == 0 ? batch.indexCount() : batch.end(level);
            drawn += (end - first) / 3;
            for (int i = first; i < end; i += 3) {
                Vector4f[] p = new Vector4f[3];
                int[] at = new int[3];
                boolean behind = false;
                for (int k = 0; k < 3; k++) {
                    at[k] = all.getInt((i + k) * 4);
                    int b = at[k] * VertexBatch.VERTEX_SIZE;
                    p[k] = view.transform(new Vector4f(v.getFloat(b), v.getFloat(b + 4), v.getFloat(b + 8), 1));
                    behind |= p[k].w < camera.near;
                }
                if (behind) continue;
                float[] x = new float[3], y = new float[3];
                for (int k = 0; k < 3; k++) {
                    x[k] = (p[k].x / p[k].w + 1) / 2 * WIDTH;
                    y[k] = (1 - p[k].y / p[k].w) / 2 * HEIGHT;
                }
                float area = (x[1] - x[0]) * (y[2] - y[0]) - (x[2] - x[0]) * (y[1] - y[0]);
                if (area == 0) continue;
                for (int py = Math.max(0, (int) Math.min(y[0], Math.min(y[1], y[2]))); py <= Math.min(HEIGHT - 1, Math.max(y[0], Math.max(y[1], y[2]))); py++) {
                    for (int px = Math.max(0, (int) Math.min(x[0], Math.min(x[1], x[2]))); px <= Math.min(WIDTH - 1, Math.max(x[0], Math.max(x[1], x[2]))); px++) {
                        float cx = px + 0.5f, cy = py + 0.5f, b1 = ((cx - x[0]) * (y[2] - y[0]) - (x[2] - x[0]) * (cy - y[0])) / area, b2 = ((x[1] - x[0]) * (cy - y[0]) - (cx - x[0]) * (y[1] - y[0])) / area;
                        if (b1 < 0 || b2 < 0 || b1 + b2 > 1) continue;
                        float[] w = {(1 - b1 - b2) / p[0].w, b1 / p[1].w, b2 / p[2].w};
                        float sum = w[0] + w[1] + w[2];
                        if (sum <= depth[py * WIDTH + px]) continue;
                        depth[py * WIDTH + px] = sum;
                        Vector3f place = new Vector3f(), normal = new Vector3f(), color = new Vector3f(), light = new Vector3f();
                        Vector4f tangent = new Vector4f(0, 0, 0, 0);
                        float s = 0, t = 0, rough = 0, metal = 0;
                        int uses = 0;
                        for (int k = 0; k < 3; k++) {
                            float share = w[k] / sum;
                            int b = at[k] * VertexBatch.VERTEX_SIZE;
                            place.add(v.getFloat(b) * share, v.getFloat(b + 4) * share, v.getFloat(b + 8) * share);
                            s += v.getFloat(b + 12) * share;
                            t += v.getFloat(b + 16) * share;
                            color.add((v.get(b + 20) & 255) * share / 255, (v.get(b + 21) & 255) * share / 255, (v.get(b + 22) & 255) * share / 255);
                            normal.add(v.get(b + 24) * share, v.get(b + 25) * share, v.get(b + 26) * share);
                            rough = (v.get(b + 28) & 255) / 255f;
                            metal = (v.get(b + 29) & 255) / 255f;
                            if (d == null) continue;
                            int c = at[k] * VertexBatch.DETAIL_SIZE;
                            tangent.add(d.get(c) * share / 127, d.get(c + 1) * share / 127, d.get(c + 2) * share / 127, d.get(c + 3) * share / 127);
                            light.set(d.get(c + 4) & 255, d.get(c + 5) & 255, d.get(c + 6) & 255).div(255);
                            uses = d.get(c + 7);
                        }
                        normal.normalize();
                        String base = looks == null ? entry.getKey() : looks[0];
                        if (!base.isEmpty()) color.mul(pixel(queue, base, s, t));
                        if (looks != null && looks[1] != null) normal = bumped(normal, tangent, pixel(queue, looks[1], s, t));
                        if (looks != null && looks[2] != null) {
                            Vector3f surface = pixel(queue, looks[2], s, t);
                            if ((uses & 1) != 0) rough *= surface.y;
                            if ((uses & 2) != 0) metal *= surface.z;
                        }
                        Vector3f toEye = new Vector3f(from).sub(place).normalize(), half = new Vector3f(toEye).add(lamp).normalize();
                        float facing = Math.max(0, normal.dot(lamp)), shine = (float) Math.pow(Math.max(0, normal.dot(half)), 2 / Math.pow(Math.max(rough, 0.2), 4)) * (1 - rough) * 1.5f;
                        float sky = 0.25f + 0.25f * new Vector3f(toEye).negate().reflect(normal).y;
                        Vector3f seen = new Vector3f(color).mul((0.25f + 0.75f * facing) * (1 - metal)).add(new Vector3f(color).mul(metal * (sky + shine))).add(new Vector3f((1 - metal) * shine * 0.5f));
                        if (looks != null && looks[3] != null) seen.add(pixel(queue, looks[3], s, t).mul(light));
                        out.setRGB(px, py, 0xFF000000 | (int) (Math.min(1, seen.x) * 255) << 16 | (int) (Math.min(1, seen.y) * 255) << 8 | (int) (Math.min(1, seen.z) * 255));
                    }
                }
            }
        }
        return drawn;
    }

    /** With -Psheets there are pictures of all. */
    @Test
    void allPagesShowTheirModels() throws IOException {
        for (Exhibits.Page page : Exhibits.Page.values()) {
            Exhibits view = new Exhibits(page);
            Detail.Eye eye = new Detail.Eye();
            BufferedImage out = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
            float[] depth = new float[WIDTH * HEIGHT];
            RenderQueue moving = null;
            for (int i = 0; i < 2; i++) {
                moving = view.draw();
                moving.seenFrom(view.camera());
            }
            eye.set(view.camera());
            int drawn = draw(view.still().getFirst(), view.camera(), eye, out, depth) + draw(moving, view.camera(), eye, out, depth);
            if (page == Exhibits.Page.DETAIL) assertTrue(drawn < 450_000, "of the 900000 triangles of its models it draws " + drawn);
            if (System.getProperty("blockgine.sheets") != null) ImageIO.write(out, "png", new File(System.getProperty("blockgine.sheets"), "exhibits-" + page.name().toLowerCase(Locale.ROOT) + ".png"));
            java.util.Set<Integer> colors = new java.util.HashSet<>();
            for (int i = 0; i < WIDTH * HEIGHT; i++) colors.add(out.getRGB(i % WIDTH, i / WIDTH));
            // Without lamps here, those that are about light have few colours.
            assertTrue(colors.size() > (page.ordinal() < 2 ? 300 : 8), "colours " + colors.size());
        }
    }

    /** No level brings faces that flicker, neither alone nor between the materials of a model. */
    @Test
    void levelsHaveNoFacesInTheSamePlace() {
        BakedMesh vase = new BakedMesh(Exhibits.read(Exhibits.vase(80, 100))).simplify();
        Camera camera = new Camera();
        List<Integer> seen = new ArrayList<>();
        for (float distance : new float[] {3, 22, 40, 60, 110}) {
            RenderQueue queue = new RenderQueue();
            camera.distance = distance;
            queue.seenFrom(camera);
            new ModelInstance(vase).draw(queue, new Matrix4f(), -1, 0);
            seen.add(queue.batches().values().stream().mapToInt(VertexBatch::indexCount).sum() / 3);
            Flats flats = new Flats();
            flats.add("vase", queue);
            assertEquals(Map.of(), flats.clashes(true));
        }
        assertTrue(seen.stream().distinct().count() >= 4, "levels " + seen);
        for (Exhibits.Page page : Exhibits.Page.values()) {
            if (page == Exhibits.Page.DETAIL) continue;
            Flats flats = new Flats();
            flats.add(page.name(), new Exhibits(page).still().getFirst());
            assertEquals(Map.of(), flats.clashes(true));
        }
    }

    private static <T> T timed(String what, Supplier<T> work) {
        long start = System.nanoTime();
        T out = work.get();
        System.out.printf(Locale.ROOT, "  %s: %.0f ms%n", what, (System.nanoTime() - start) / 1e6);
        return out;
    }

    /**
     * A hall with 60 heavy models that stay and 12 that move, as a camera goes along it, without levels and with them. What the graphics card and the
     * driver do with the triangles is not here. It takes a second for each, or as many as -Pmeasure says for both.
     */
    @Test
    void whatLevelsOfDetailSave() {
        byte[] file = timed("making the file", () -> Exhibits.vase(200, 250));
        BakedMesh whole = timed("reading a model of 100000 triangles", () -> new BakedMesh(Exhibits.read(file)));
        BakedMesh first = new BakedMesh(Exhibits.read(file)), levels = timed("its levels", first::simplify);
        long memory = levels.levels().stream().mapToLong(level -> 4L * (level.indices().length + level.used().length)).sum();
        System.out.printf(Locale.ROOT, "  memory: %d KB of vertices and triangles, and %d KB more for %d levels%n", 4L * (whole.rest.length + whole.indices.length) / 1024, memory / 1024, levels.levels().size());
        double[] before = hall("whole", whole), after = hall("levels", levels);
        assertTrue(after[0] < before[0] / 3, "triangles: " + after[0] + " and not " + before[0]);
        // The other tests at the same time make a second too little to compare.
        if (System.getProperty("blockgine.measure") != null) assertTrue(after[1] < before[1], "milliseconds: " + after[1] + " and not " + before[1]);
        assertTrue(after[2] < before[2] + 20, "KB of garbage: " + after[2] + " and not " + before[2]);
    }

    /** The triangles for the camera, the milliseconds and the KB of garbage of each frame. */
    private static double[] hall(String name, BakedMesh mesh) {
        ThreadMXBean threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        RenderQueue moving = new RenderQueue(), still = new RenderQueue(moving);
        long start = System.nanoTime(), bytes = 0;
        for (int i = 0; i < 60; i++) still.add(mesh, new Matrix4f().translation(i % 2 == 0 ? -3 : 3, 0, -i * 1.5f), -1, -1, 0);
        double filled = (System.nanoTime() - start) / 1e6;
        for (VertexBatch batch : still.batches().values()) bytes += batch.vertices().remaining() + batch.allIndices().remaining();
        System.out.printf(Locale.ROOT, "  %s: %.0f ms to fill what stays, %.1f MB for the graphics card%n", name, filled, bytes / 1048576.0);
        List<ModelInstance> alive = new ArrayList<>();
        for (int i = 0; i < 12; i++) alive.add(ModelInstance.playing(mesh, "sway"));
        Camera camera = new Camera();
        camera.pitch = 0.3f;
        camera.distance = 6;
        Detail.Eye eye = new Detail.Eye();
        long end = System.nanoTime() + (long) (Double.parseDouble(System.getProperty("blockgine.measure", "2")) / 2 * 1e9), triangles = 0, garbage = 0, spent = 0;
        int frames = 0;
        // The first ones are for Java to compile what runs often.
        for (int i = 0; i < 20 || System.nanoTime() < end; i++) {
            camera.target.set(0, 1, -(i * 0.05f % 60));
            long from = System.nanoTime(), had = threads.getCurrentThreadAllocatedBytes(), sent = 0;
            moving.clear();
            for (int k = 0; k < alive.size(); k++) {
                alive.get(k).animator.update(1 / 60f);
                alive.get(k).draw(moving, new Matrix4f().translation(0, 0, -k * 6), -1, 0);
            }
            moving.seenFrom(camera);
            eye.set(camera);
            for (VertexBatch batch : still.batches().values()) {
                int level = batch.detail() == null ? 0 : batch.detail().seen(eye);
                sent += level == 0 ? batch.indexCount() / 3 : (batch.end(level) - batch.end(level - 1)) / 3;
            }
            for (VertexBatch batch : moving.batches().values()) sent += batch.indexCount() / 3;
            if (i < 10) continue;
            spent += System.nanoTime() - from;
            garbage += threads.getCurrentThreadAllocatedBytes() - had;
            triangles += sent;
            frames++;
        }
        double[] each = {(double) triangles / frames, spent / 1e6 / frames, garbage / 1024.0 / frames};
        System.out.printf(Locale.ROOT, "  %s: %.0f triangles, %.2f ms and %.1f KB of garbage in each of %d frames%n", name, each[0], each[1], each[2], frames);
        return each;
    }
}
