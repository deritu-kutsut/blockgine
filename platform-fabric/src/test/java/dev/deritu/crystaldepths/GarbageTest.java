package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import com.sun.management.ThreadMXBean;
import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.fabric.MobShapes;
import dev.deritu.blockgine.minecraft.MinecraftFiles;
import dev.deritu.blockgine.minecraft.MinecraftModels;
import dev.deritu.blockgine.ui.GuiSprites;
import dev.deritu.blockgine.ui.UiPainter;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import jdk.jfr.Recording;
import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordedFrame;
import jdk.jfr.consumer.RecordingFile;
import net.minecraft.SharedConstants;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * How much memory each frame of a match leaves for the garbage collector, in the thread that draws: the rules, the messages, the view, and the interface.
 * With -Dblockgine.garbage=true in JAVA_TOOL_OPTIONS it also says which lines leave it.
 */
class GarbageTest {
    private static final ThreadMXBean THREADS = (ThreadMXBean) ManagementFactory.getThreadMXBean();
    private static final int FRAMES = 60 * 40, WARM = 60 * 5;
    static final Things.Source MINECRAFT = new Things.Source() {
        @Override
        public MinecraftFiles files() {
            return MinecraftPainter.FILES;
        }

        @Override
        public Things.Skin skin() {
            return null;
        }

        @Override
        public int version() {
            return 0;
        }
    };
    static AssetDatabase assets;

    @TempDir
    Path folder;

    @BeforeAll
    static void start() {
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
    }

    /** Draws nothing, so that all that is left comes from whoever asks for it. */
    private static final class Counting implements UiPainter {
        private final GuiSprites sprites = new GuiSprites(MinecraftPainter.FILES);
        int calls;

        @Override
        public void rect(float x, float y, float width, float height, float radius, int color) {
            calls++;
        }

        @Override
        public void ellipse(float x, float y, float width, float height, int color) {
            calls++;
        }

        @Override
        public void text(String text, float x, float y, float width, float height, float size, int color, boolean bold, int align, int valign) {
            calls++;
        }

        @Override
        public void lines(List<Line> lines, float x, float y, float width, float height) {
            calls++;
        }

        @Override
        public void image(String image, float x, float y, float width, float height, int tint) {
            calls++;
        }

        @Override
        public boolean has(String image) {
            return image.startsWith(GuiSprites.GUI) && sprites.shape(image) != null;
        }
    }

    private final Map<String, double[]> places = new TreeMap<>();
    private boolean counting;
    private Runnable begins = () -> { };

    /** The bytes of some work go to a place, with the frame that left most. */
    private void measure(String place, Runnable work) {
        long before = THREADS.getCurrentThreadAllocatedBytes();
        work.run();
        long bytes = THREADS.getCurrentThreadAllocatedBytes() - before;
        if (!counting) return;
        double[] sum = places.computeIfAbsent(place, k -> new double[2]);
        sum[0] += bytes;
        sum[1] = Math.max(sum[1], bytes);
    }

    /** A bot plays a generated dungeon at 60 frames per second. Returns the KB of each frame, by place. */
    private Map<String, Double> play(int depth, long seed) throws Exception {
        Progress progress = new Progress();
        progress.depth = depth;
        progress.seed = seed;
        progress.potions = 4;
        progress.might = progress.vigor = 3;
        progress.bag = "0;0 diamond_sword 1;1 cooked_beef 20;2 golden_apple 5;" + Orders.WORN + " diamond_helmet 1;" + (Orders.WORN + 1) + " diamond_chestplate 1";
        Path home = folder.resolve("depth" + depth);
        Files.createDirectories(home.resolve("saves"));
        Files.writeString(home.resolve("saves/progress.json"), new Gson().toJson(progress));
        Counting painter = new Counting();
        places.clear();
        counting = false;
        try (DepthsApp app = new DepthsApp(assets, (name, volume, pitch, pan) -> { }, home, "Ana", "en_us", () -> { }, new Things(MINECRAFT))) {
            app.action("continue");
            for (int i = 0; i < 3000 && (app.view() == null || !app.view().ready()); i++) {
                app.frame(1 / 60f, 1280, 720);
                if (app.view() != null) app.view().still();
                Thread.sleep(3);
            }
            assertNotNull(app.view());
            app.autoplay();
            // Somebody has a gamepad in the hands while the bot plays.
            int[] reads = {0};
            app.pad(state -> {
                reads[0]++;
                state.rightX = (float) Math.sin(reads[0] * 0.05f);
                state.rightY = (float) Math.cos(reads[0] * 0.05f);
                return true;
            });
            for (int i = 0; i < WARM + FRAMES; i++) {
                counting = i >= WARM;
                if (i == WARM) begins.run();
                measure("1 frame", () -> app.frame(1 / 60f, 1280, 720));
                DepthsView view = app.view();
                if (view == null) break;
                measure("2 still", view::still);
                measure("3 draw", view::draw);
                measure("4 interface", () -> app.drawInterface(painter));
            }
        }
        assertTrue(painter.calls > FRAMES);
        Map<String, Double> each = new TreeMap<>();
        double all = 0;
        for (var place : places.entrySet()) {
            each.put(place.getKey(), place.getValue()[0] / FRAMES / 1024);
            all += place.getValue()[0] / FRAMES / 1024;
            System.out.printf(Locale.ROOT, "  depth %d, %s: %.1f KB per frame, %.0f KB at most%n", depth, place.getKey(), place.getValue()[0] / FRAMES / 1024, place.getValue()[1] / 1024);
        }
        System.out.printf(Locale.ROOT, "  depth %d: %.1f KB per frame%n", depth, all);
        each.put("all", all);
        return each;
    }

    @Test
    void aFrameLeavesLittleGarbage() throws Exception {
        for (int depth : new int[] {1, 3, 6}) {
            Map<String, Double> each = play(depth, 5);
            // About 80 when this was written, and 290 before anybody looked.
            assertTrue(each.get("all") < 150, "KB of garbage per frame in depth " + depth + ": " + each);
        }
        if (!Boolean.getBoolean("blockgine.garbage")) return;
        try (Recording recording = new Recording()) {
            recording.enable("jdk.ObjectAllocationSample").with("throttle", "20000/s").withStackTrace();
            begins = recording::start;
            play(6, 5);
            Path file = folder.resolve("garbage.jfr");
            recording.dump(file);
            lines(file);
        }
    }

    /** The lines of the engine that leave most, and what they make. */
    private static void lines(Path file) throws Exception {
        String thread = Thread.currentThread().getName();
        Map<String, Long> lines = new HashMap<>(), classes = new HashMap<>();
        long all = 0;
        boolean first = true;
        for (RecordedEvent event : RecordingFile.readAllEvents(file)) {
            if (event.getStackTrace() == null || event.getThread() == null || !thread.equals(event.getThread().getJavaName())) continue;
            // The first one carries all that the thread had made before.
            if (first) {
                first = false;
                continue;
            }
            StringBuilder way = new StringBuilder();
            int ours = 0;
            for (RecordedFrame frame : event.getStackTrace().getFrames()) {
                String type = frame.getMethod().getType().getName();
                if (type.startsWith("dev.deritu") && ours++ < 3) way.append(ours == 1 ? "" : " < ").append(type.substring(type.lastIndexOf('.') + 1)).append('.').append(frame.getMethod().getName()).append(':').append(frame.getLineNumber());
            }
            long weight = event.getLong("weight");
            all += weight;
            lines.merge(way + " " + event.getClass("objectClass").getName(), weight, Long::sum);
            classes.merge(event.getClass("objectClass").getName(), weight, Long::sum);
        }
        for (Map<String, Long> of : List.of(classes, lines)) {
            for (var line : of.entrySet().stream().sorted(Map.Entry.comparingByValue(Comparator.reverseOrder())).limit(of == classes ? 15 : 90).toList()) System.out.printf(Locale.ROOT, "  %5.1f%% %s%n", 100.0 * line.getValue() / all, line.getKey());
        }
    }
}
