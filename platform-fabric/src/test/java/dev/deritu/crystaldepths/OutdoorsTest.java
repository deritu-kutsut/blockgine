package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import com.sun.management.ThreadMXBean;
import dev.deritu.blockgine.asset.ModelData;
import dev.deritu.blockgine.minecraft.SkySheet;
import dev.deritu.blockgine.render.RenderQueue;
import dev.deritu.blockgine.render.VertexBatch;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.lang.management.ManagementFactory;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A level under the sky, with the pictures and the blocks of the real Minecraft. */
class OutdoorsTest {
    private static final ThreadMXBean THREADS = (ThreadMXBean) ManagementFactory.getThreadMXBean();

    @TempDir
    Path folder;

    @BeforeAll
    static void start() {
        GarbageTest.start();
    }

    private static int[] count(BufferedImage image, int x, int y, int w, int h) {
        int clear = 0, solid = 0;
        for (int py = y; py < y + h; py++) for (int px = x; px < x + w; px++) {
            int alpha = image.getRGB(px, py) >>> 24;
            if (alpha == 0) clear++;
            if (alpha > 0) solid++;
        }
        return new int[] {clear, solid};
    }

    @Test
    void thePicturesOfTheSkyAreThere() throws Exception {
        ModelData.Texture sheet = SkySheet.read(MinecraftPainter.FILES);
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(sheet.bytes()));
        assertEquals(512, image.getWidth());
        assertEquals(256, image.getHeight());
        for (int[] part : new int[][] {{0, 0, 256, 256}, {256, 0, 64, 256}, {320, 0, 64, 256}}) {
            int[] count = count(image, part[0], part[1], part[2], part[3]);
            assertTrue(count[0] > 500 && count[1] > 100, part[0] + ": " + count[0] + " empty and " + count[1] + " drawn");
        }
        assertTrue(count(image, 384, 0, 32, 32)[1] > 50, "the sun");
        // The phases go from a full one to a new one and back, so the light of each is another one.
        long full = light(image, 0), fresh = light(image, 4);
        assertTrue(full > fresh, full + " " + fresh);
    }

    private static long light(BufferedImage image, int phase) {
        long sum = 0;
        for (int y = 0; y < 32; y++) for (int x = 0; x < 32; x++) sum += image.getRGB(384 + phase % 4 * 32 + x, 32 + phase / 4 * 32 + y) & 255;
        return sum;
    }

    /** Only plants move, more at their top than at the floor, and nothing under water. */
    @Test
    void theWindKnowsWhatIsAPlant() throws Exception {
        try (Dungeon garden = Dungeon.garden(folder, 12, "clear")) {
            int still = 0, rooted = 0, bent = 0, high = 0;
            for (RenderQueue queue : garden.view().still()) for (VertexBatch batch : queue.batches().values()) {
                ByteBuffer vertices = batch.vertices();
                for (int i = 0; i < batch.vertexCount(); i++) {
                    int at = i * VertexBatch.VERTEX_SIZE, sway = (vertices.get(at + VertexBatch.GLINT) & 255) >> 2;
                    float x = vertices.getFloat(at), y = vertices.getFloat(at + 4), z = vertices.getFloat(at + 8);
                    assertEquals(0, vertices.get(at + VertexBatch.GLINT) & 3, "nothing here is enchanted");
                    if (y < 1.99f) assertEquals(0, sway, "the ground at " + x + " " + y + " " + z);
                    if (sway == 0) still++;
                    else if (y < 2.95f) bent++;
                    else high++;
                    if (sway == 0 && y > 1.99f && y < 2.01f) rooted++;
                    // Trunks and planks.
                    if (x > -2.5f && x < 1.5f && z > 8.5f && z < 13.5f && y > 4.9f) assertEquals(0, sway, "the roof");
                }
            }
            assertTrue(still > 5000 && rooted > 500 && bent > 200 && high > 500, still + " " + rooted + " " + bent + " " + high);
        }
    }

    @Test
    void aStormLeavesLittleGarbage() throws Exception {
        try (Dungeon garden = Dungeon.garden(folder, 20, "storm")) {
            for (int i = 0; i < 300; i++) {
                garden.frame();
                garden.view().still();
                garden.view().draw();
            }
            long before = THREADS.getCurrentThreadAllocatedBytes();
            for (int i = 0; i < 1200; i++) {
                garden.frame();
                garden.view().still();
                garden.view().draw();
            }
            double each = (THREADS.getCurrentThreadAllocatedBytes() - before) / 1200.0 / 1024;
            System.out.printf("  a storm: %.1f KB per frame%n", each);
            assertTrue(each < 100, each + " KB per frame");
            assertEquals(1, garden.view().heaven.storm);
            assertNotNull(garden.view().heaven.sheet);
        }
    }

    private static final List<String> LANGUAGES = List.of("en", "de", "es", "fr", "pt_br", "ja", "zh_cn");

    /** The values of the sky in the editor, with its slider, in every language and on a small screen too. */
    @Test
    void theEditorShowsTheSky() throws Exception {
        String sheets = System.getProperty("blockgine.sheets");
        for (String code : LANGUAGES) for (int[] size : new int[][] {{1280, 720}, {960, 720}, {2560, 1440}}) {
            try (DepthsApp app = new DepthsApp(DepthsAssets.open(), (name, volume, pitch, pan) -> { }, folder.resolve(code + size[0]), "Ana", code, () -> { }, new Things(GarbageTest.MINECRAFT))) {
                app.action("editor");
                for (int i = 0; i < 1000 && app.editor() == null; i++) {
                    app.frame(0.03f, size[0], size[1]);
                    Thread.sleep(2);
                }
                var view = app.editor();
                var scene = view.editor().scene();
                for (String type : List.of("sky", "sky change")) {
                    var entity = scene.create(type);
                    entity.add(Level.serializer().create(type));
                    view.select(entity);
                    for (int i = 0; i < 40; i++) {
                        app.frame(0.03f, size[0], size[1]);
                        Thread.sleep(1);
                    }
                    MinecraftPainter painter = new MinecraftPainter(size[0], size[1]);
                    app.drawInterface(painter);
                    assertEquals(List.of(), painter.missing);
                    painter.squeezed.forEach((text, left) -> assertTrue(left > 0.45f, code + " " + size[0] + ": " + text + " " + left));
                    if (sheets != null) painter.save(Path.of(sheets, "editor-" + type.replace(' ', '-') + "-" + code + "-" + size[0] + ".png"));
                }
            }
        }
    }
}
