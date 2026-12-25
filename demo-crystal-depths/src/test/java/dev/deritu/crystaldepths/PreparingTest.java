package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.audio.AudioOutput;
import dev.deritu.blockgine.minecraft.MinecraftFiles;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.render.RenderQueue;
import dev.deritu.blockgine.render.RenderView;
import dev.deritu.blockgine.scene.BlockGrid;
import dev.deritu.blockgine.scene.Scene;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What is prepared before it is seen, with another thread that works when the test says so. */
class PreparingTest {
    private static final float FRAME = 1 / 60f;
    private final Deque<Runnable> work = new ArrayDeque<>();
    private int version;
    private final Things things = new Things(new Things.Source() {
        @Override
        public MinecraftFiles files() {
            return path -> null;
        }

        @Override
        public Things.Skin skin() {
            return null;
        }

        @Override
        public int version() {
            return version;
        }
    }, Runnable::run, work::add);

    private void work() {
        while (!work.isEmpty()) work.poll().run();
    }

    private static int drawn(DepthsView view) {
        int count = 0;
        for (var batch : view.draw().batches().entrySet()) if (!batch.getKey().isEmpty()) count += batch.getValue().vertexCount();
        return count;
    }

    @Test
    void aLevelKeepsItsModelsUntilThoseOfTheNewPacksAreMade() {
        AssetDatabase assets = DepthsAssets.open();
        DepthsView view = new DepthsView(assets, DepthsAssets.level(assets), AudioOutput.SILENT, things);
        Map<Integer, EntityState> states = Map.of(1, new EntityState(1, new Look(1, 0, 0, 0, 0, 0).type(), 5, 0, 5, 0, 0, "run", 0, 1), 2, new EntityState(2, "golem", 6, 0, 5, 0, 0, "attack", 0, 0.4f),
                3, new EntityState(3, Look.DROP + 1, 7, 0, 5, 0, 0, "idle", 0, 1));
        for (int i = 0; i < 10; i++) view.update(states, 1, FRAME);
        List<RenderQueue> still = view.still();
        int before = drawn(view);
        version++;
        view.update(states, 1, 0);
        assertSame(still, view.still());
        assertEquals(before, drawn(view), "nothing goes away while the new ones are made");
        work();
        view.update(states, 1, 0);
        assertNotSame(still, view.still());
        assertTrue(still.stream().noneMatch(view.still()::contains), "all of them are other ones");
        assertEquals(before, drawn(view));
        still = view.still();
        view.update(states, 1, 0);
        assertSame(still, view.still());
    }

    @Test
    void whatTheBossNeedsIsKnownBeforeItWakes() {
        AssetDatabase assets = DepthsAssets.open();
        DepthsView view = new DepthsView(assets, DepthsAssets.level(assets), AudioOutput.SILENT, things);
        RenderQueue moving = view.draw();
        var ready = List.copyOf(moving.expected().keySet());
        for (float health : new float[] {1, 0.7f, 0.4f, 0.1f}) {
            view.update(Map.of(2, new EntityState(2, "golem", 1, 0, 1, 0, 0, "idle", 0, health)), 1, FRAME);
            for (String picture : view.draw().batches().keySet()) assertTrue(picture.isEmpty() || moving.texture(picture) != null && (ready.contains(picture) || RenderQueue.cut(picture)), picture);
        }
    }

    @Test
    void aMatchIsSeenWhenAllOfItIsReady(@TempDir Path folder) {
        DepthsApp app = new DepthsApp(DepthsAssets.open(), AudioOutput.SILENT, folder, "One", "en", () -> {}, things);
        boolean[] uploaded = {false};
        List<RenderView> asked = new java.util.ArrayList<>();
        app.ready(view -> {
            asked.add(view);
            return uploaded[0];
        });
        app.action("new");
        app.frame(FRAME, 1280, 720);
        assertNull(app.session());
        app.action("editor");
        assertEquals(1, work.size(), "nothing else begins meanwhile");
        work();
        for (int i = 0; i < 20; i++) app.frame(FRAME, 1280, 720);
        assertNotNull(app.session());
        assertNull(app.view());
        assertNull(app.scene());
        work();
        for (int i = 0; i < 200; i++) app.frame(FRAME, 1280, 720);
        assertNull(app.view(), "its geometry is still on its way");
        assertFalse(asked.isEmpty());
        assertTrue(app.stats().isEmpty() || app.stats().get("health") == 100);
        uploaded[0] = true;
        app.frame(FRAME, 1280, 720);
        assertNotNull(app.view());
        assertSame(app.view(), app.scene());
        assertTrue(app.view().time() < 0.1f, "the match has just begun");
        app.close();
    }

    /** Seven files of almost a megabyte each. The thread of the screen only takes what the other one made of them. */
    @Test
    void theWordsOfAGameAreReadWhileItLoads(@TempDir Path folder) throws Exception {
        Path project = folder.resolve("project");
        Files.createDirectories(project.resolve("scenes"));
        Files.createDirectories(project.resolve("lang"));
        Scene level = Level.blank(1);
        dev.deritu.blockgine.logic.Message sign = level.create("sign").add(new dev.deritu.blockgine.logic.Message());
        sign.text = "Text number 7";
        Files.writeString(project.resolve("scenes/dungeon.scene.json"), Level.serializer().write(level));
        for (String code : List.of("de", "es", "fr", "ja", "pt_br", "zh_cn", "en")) {
            StringBuilder file = new StringBuilder("{\"Text number 7\": \"" + code + " 7\"");
            for (int i = 8; file.length() < 1_000_000; i++) file.append(",\n\"Text number ").append(i).append("\": \"").append(code).append(' ').append(i).append('"');
            Files.writeString(project.resolve("lang/" + code + ".json"), file.append("}"));
        }
        DepthsApp app = new DepthsApp(DepthsAssets.open(), AudioOutput.SILENT, folder, "One", "es", () -> {}, things);
        app.ready(view -> true);
        app.action("levels");
        app.action("level play");
        var threads = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        long most = 0, longest = 0;
        for (int i = 0; i < 100; i++) {
            work();
            long before = threads.getCurrentThreadAllocatedBytes(), at = System.nanoTime();
            app.frame(FRAME, 1280, 720);
            longest = Math.max(longest, System.nanoTime() - at);
            most = Math.max(most, threads.getCurrentThreadAllocatedBytes() - before);
        }
        System.out.println("The worst frame of a match that begins with 7 MB of words: " + longest / 1_000_000 + " ms, " + most / 1_000_000 + " MB");
        assertNotNull(app.view(), app.toString());
        assertEquals("es 7", app.language().tr("Text number 7"));
        assertTrue(most < 10_000_000, most + " bytes in one frame");
        app.action("leave");
        assertEquals("es 7", app.language().tr("Text number 7"), "the list of levels says it too");
        app.close();
    }

    @Test
    void aLevelIsNotReadyBeforeItsBlocks() throws Exception {
        AssetDatabase assets = DepthsAssets.open();
        Scene level = DepthsAssets.level(assets);
        level.create("Blocks").add(new BlockGrid()).set(1, 0, 1, "minecraft:stone");
        DepthsView view = new DepthsView(assets, level, AudioOutput.SILENT, things);
        view.still();
        assertFalse(view.ready());
        for (int i = 0; i < 500 && !view.ready(); i++) {
            Thread.sleep(10);
            view.still();
        }
        assertTrue(view.ready());
    }

    @Test
    void whoeverGoesBackWhileItLoadsIsInTheMenu(@TempDir Path folder) {
        DepthsApp app = new DepthsApp(DepthsAssets.open(), AudioOutput.SILENT, folder, "One", "en", () -> {}, things);
        app.action("new");
        assertTrue(app.back());
        work();
        app.frame(FRAME, 1280, 720);
        assertNull(app.session());
        assertTrue(app.inMenu());
        app.action("editor");
        assertNull(app.editor());
        work();
        app.frame(FRAME, 1280, 720);
        assertNotNull(app.editor());
        app.close();
    }
}
