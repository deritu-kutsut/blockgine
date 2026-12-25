package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import dev.deritu.blockgine.render.Camera;
import dev.deritu.blockgine.render.LightRig;
import dev.deritu.blockgine.render.RenderQueue;
import dev.deritu.blockgine.render.Sight;
import dev.deritu.blockgine.render.VertexBatch;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Generated dungeons as the graphics card draws them, slowly: with {@link Sight} the picture is the same with much less work. */
class SightTest {
    private static final int WIDTH = 480, HEIGHT = 270, SHADOW = 384;

    @TempDir
    Path folder;

    @BeforeAll
    static void start() {
        GarbageTest.start();
    }

    private static final class Drawn extends Sight.Piece {
        final int number;
        final VertexBatch batch;

        Drawn(int number, VertexBatch batch, Vector3f[] around) {
            super(around[0], around[1]);
            this.number = number;
            this.batch = batch;
        }
    }

    /** What each pixel shows, and how much work it was. */
    private static final class Picture {
        final int width, height;
        final float[] depth;
        final long[] seen;
        long shaded, triangles;

        Picture(int width, int height) {
            this.width = width;
            this.height = height;
            depth = new float[width * height];
            seen = new long[width * height];
            Arrays.fill(depth, Float.NEGATIVE_INFINITY);
        }

        /** Larger depths are closer, and the last of two that are equal stays, as in the renderer. */
        void draw(Drawn drawn, Matrix4f matrix) {
            ByteBuffer vertices = drawn.batch.vertices(), indices = drawn.batch.indices();
            Vector4f p = new Vector4f();
            float[] x = new float[3], y = new float[3], z = new float[3];
            triangles += drawn.batch.indexCount() / 3;
            for (int i = 0; i < drawn.batch.indexCount(); i += 3) {
                boolean behind = false;
                for (int k = 0; k < 3; k++) {
                    int at = indices.getInt((i + k) * 4) * VertexBatch.VERTEX_SIZE;
                    matrix.transform(p.set(vertices.getFloat(at), vertices.getFloat(at + 4), vertices.getFloat(at + 8), 1));
                    behind |= p.w < 0.1f;
                    x[k] = (p.x / p.w + 1) / 2 * width;
                    y[k] = (1 - p.y / p.w) / 2 * height;
                    z[k] = p.z / p.w;
                }
                if (behind) continue;
                float area = (x[1] - x[0]) * (y[2] - y[0]) - (x[2] - x[0]) * (y[1] - y[0]);
                if (Math.abs(area) < 1e-6f) continue;
                int x0 = Math.max(0, (int) Math.min(x[0], Math.min(x[1], x[2]))), x1 = Math.min(width - 1, (int) Math.max(x[0], Math.max(x[1], x[2])));
                int y0 = Math.max(0, (int) Math.min(y[0], Math.min(y[1], y[2]))), y1 = Math.min(height - 1, (int) Math.max(y[0], Math.max(y[1], y[2])));
                for (int row = y0; row <= y1; row++) for (int column = x0; column <= x1; column++) {
                    float px = column + 0.5f, py = row + 0.5f;
                    float b = ((px - x[0]) * (y[2] - y[0]) - (x[2] - x[0]) * (py - y[0])) / area, c = ((x[1] - x[0]) * (py - y[0]) - (px - x[0]) * (y[1] - y[0])) / area, a = 1 - b - c;
                    if (a < 0 || b < 0 || c < 0) continue;
                    float near = a * z[0] + b * z[1] + c * z[2];
                    int at = row * width + column;
                    if (near < -1 || near > 1 || near < depth[at]) continue;
                    shaded++;
                    depth[at] = near;
                    seen[at] = (long) drawn.number << 32 | i / 6;
                }
            }
        }
    }

    private static int differences(Picture one, Picture other) {
        int different = 0;
        // Two faces that touch at an edge may take turns at a pixel of it. They are as far, so either is right.
        for (int i = 0; i < one.depth.length; i++) if (one.seen[i] != other.seen[i] && Math.abs(one.depth[i] - other.depth[i]) > 1e-5f) different++;
        return different;
    }

    @Test
    void thePictureIsTheSame() throws Exception {
        for (int depth : new int[] {1, 3, 6}) {
            Progress progress = new Progress();
            progress.depth = depth;
            progress.seed = 5L;
            Path home = folder.resolve("depth" + depth);
            Files.createDirectories(home.resolve("saves"));
            Files.writeString(home.resolve("saves/progress.json"), new Gson().toJson(progress));
            try (DepthsApp app = new DepthsApp(GarbageTest.assets, (name, volume, pitch, pan) -> { }, home, "Ana", "en_us", () -> { }, new Things(GarbageTest.MINECRAFT))) {
                app.action("continue");
                for (int i = 0; i < 3000 && (app.view() == null || !app.view().ready()); i++) {
                    app.frame(1 / 60f, 1280, 720);
                    if (app.view() != null) app.view().still();
                    Thread.sleep(3);
                }
                app.autoplay();
                long[] sums = new long[10];
                for (int shot = 0; shot < 5; shot++) {
                    for (int i = 0; i < 400; i++) app.frame(1 / 60f, 1280, 720);
                    compare(app.view(), sums);
                }
                System.out.printf(Locale.ROOT, "  depth %d: triangles %d -> %d, pixels with light %d -> %d, triangles for the shadow of the sun %d -> %d, draws %d -> %d%n", depth, sums[0] / 5, sums[1] / 5, sums[2] / 5, sums[3] / 5,
                        sums[4] / 5, sums[5] / 5, sums[6] / 5, sums[7] / 5);
                assertTrue(sums[1] * 1.5 < sums[0], "triangles");
                // Blocks are drawn from above, or the light of 1.7 faces is worked out for each pixel.
                assertTrue(sums[3] < sums[8] * 1.4, "pixels");
                System.out.printf(Locale.ROOT, "  depth %d: %.1f lamps of 16 reach a pixel%n", depth, (double) sums[9] / sums[8]);
            }
        }
    }

    /** How many pixels show something, and how many lamps reach them. */
    private static void lamps(DepthsView view, Picture picture, Matrix4f matrix, long[] sums) {
        List<LightRig.Point> points = view.lights().nearest(view.camera().target);
        Matrix4f back = new Matrix4f(matrix).invert();
        Vector3f at = new Vector3f();
        for (int i = 0; i < picture.depth.length; i++) {
            if (picture.depth[i] == Float.NEGATIVE_INFINITY) continue;
            back.transformProject(at.set((i % WIDTH + 0.5f) / WIDTH * 2 - 1, 1 - (i / WIDTH + 0.5f) / HEIGHT * 2, picture.depth[i]));
            sums[8]++;
            for (LightRig.Point p : points) if (at.distance(p.x(), p.y(), p.z()) < p.radius()) sums[9]++;
        }
    }

    private static void compare(DepthsView view, long[] sums) {
        List<RenderQueue> still = view.still();
        List<Drawn> all = new ArrayList<>();
        for (int i = 0; i < still.size(); i++) {
            if (!view.visible(i)) continue;
            for (Map.Entry<String, VertexBatch> batch : still.get(i).batches().entrySet()) if (batch.getValue().indexCount() > 0) all.add(new Drawn(all.size(), batch.getValue(), Sight.around(batch.getValue())));
        }
        Camera camera = view.camera();
        Vector3f eye = camera.position(), target = camera.target;
        // The same matrices as in SceneRenderer, with the depth between -1 and 1.
        Matrix4f seen = new Matrix4f().setPerspective(camera.fov, (float) WIDTH / HEIGHT, camera.far, camera.near, false).mul(camera.view(0));
        Matrix4f light = new Matrix4f().lookAlong(view.lights().sunDirection, new Vector3f(0, 1, 0));
        Vector3f centre = light.transformPosition(new Vector3f(target));
        Matrix4f shadow = new Matrix4f().setOrtho(centre.x - 24, centre.x + 24, centre.y - 24, centre.y + 24, -centre.z + 45, -centre.z - 45, false).mul(light);
        List<Drawn> near = Sight.of(List.of(all), new FrustumIntersection(seen, false), eye, new ArrayList<>());
        List<Drawn> lit = Sight.of(List.of(all), new FrustumIntersection(shadow, false), null, new ArrayList<>());
        Picture before = new Picture(WIDTH, HEIGHT), after = new Picture(WIDTH, HEIGHT), sunBefore = new Picture(SHADOW, SHADOW), sunAfter = new Picture(SHADOW, SHADOW);
        for (Drawn drawn : all) before.draw(drawn, seen);
        for (Drawn drawn : near) after.draw(drawn, seen);
        for (Drawn drawn : all) sunBefore.draw(drawn, shadow);
        for (Drawn drawn : lit) sunAfter.draw(drawn, shadow);
        assertTrue(before.shaded > WIDTH * HEIGHT / 4, "nothing to see");
        assertEquals(0, differences(before, after));
        assertArrayEquals(sunBefore.depth, sunAfter.depth);
        long[] now = {before.triangles, after.triangles, before.shaded, after.shaded, sunBefore.triangles, sunAfter.triangles, all.size(), near.size(), 0, 0};
        lamps(view, after, seen, now);
        for (int i = 0; i < now.length; i++) sums[i] += now[i];
    }
}
