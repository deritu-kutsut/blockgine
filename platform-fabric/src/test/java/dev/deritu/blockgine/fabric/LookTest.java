package dev.deritu.blockgine.fabric;

import static org.junit.jupiter.api.Assertions.*;

import com.mojang.blaze3d.pipeline.PipelineCache;
import com.mojang.blaze3d.pipeline.ShaderSource;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.device.GpuBackend;
import com.mojang.renderpearl.api.device.GpuDebugOptions;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.backend.opengl.GlBackend;
import com.mojang.renderpearl.backend.vulkan.VulkanBackend;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanFeatureSets;
import com.mojang.renderpearl.backend.vulkan.VulkanInstance;
import com.mojang.renderpearl.backend.vulkan.VulkanPhysicalDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanUtils;
import com.mojang.renderpearl.backend.vulkan.checkpoints.NoopCheckpointExtension;
import com.mojang.renderpearl.backend.vulkan.init.FeatureSet;
import com.mojang.renderpearl.frontend.FrontendGpuDevice;
import dev.deritu.crystaldepths.Dungeon;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.render.RenderView;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.AccessibleObject;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.locks.LockSupport;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.sdl.SDLError;
import org.lwjgl.sdl.SDLInit;
import org.lwjgl.vulkan.VkDevice;

/**
 * Draws the {@link Exhibits}, three levels of the game, enemies on the move and a pool with the graphics card and without opening Minecraft: only its graphics library, in a window that nobody sees.
 * Not all computers have a card, so it only runs when it is asked for: {@code gradlew :platform-fabric:test --tests "*LookTest*" -Plook=<folder>},
 * with {@code -Pvulkan} on that side, and with {@code -Prays} too for ray tracing.
 * {@code -Ponly=<name>} draws only those that begin like that.
 */
@EnabledIfSystemProperty(named = "blockgine.look", matches = ".+")
class LookTest {
    private static final int WIDTH = 960, HEIGHT = 540;

    @TempDir
    Path home;

    private static String read(String path) {
        try (InputStream in = LookTest.class.getResourceAsStream(path)) {
            return in == null ? null : new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static final ShaderSource SOURCE = new ShaderSource() {
        private final Map<Identifier, CachedIncludeSource> includes = new HashMap<>();

        @Override
        public String getShader(Identifier id, ShaderType type) {
            return read("/assets/" + id.getNamespace() + "/shaders/" + id.getPath() + (type == ShaderType.VERTEX ? ".vsh" : ".fsh"));
        }

        @Override
        public CachedIncludeSource getInclude(Identifier id) {
            return includes.computeIfAbsent(id, i -> CachedIncludeSource.create(i, read("/assets/" + i.getNamespace() + "/shaders/include/" + i.getPath())));
        }

        @Override
        public void close() {
            includes.values().forEach(CachedIncludeSource::close);
            includes.clear();
        }
    };

    /** The time when the card has done all that it was asked for. */
    private static long finished() {
        var encoder = RenderSystem.getDevice().createCommandEncoder();
        var fence = encoder.createFence();
        encoder.submit();
        assertTrue(fence.awaitCompletion(5_000_000_000L));
        return System.nanoTime();
    }

    private static NativeImage picture(GpuTextureView view) {
        GpuDevice device = RenderSystem.getDevice();
        GpuTexture texture = view.texture();
        int width = texture.getWidth(0), height = texture.getHeight(0);
        try (GpuBuffer buffer = device.createBuffer(() -> "picture", GpuBuffer.USAGE_COPY_DST | GpuBuffer.USAGE_MAP_READ, width * height * 4L)) {
            var encoder = device.createCommandEncoder();
            encoder.copyTextureToBuffer(texture, buffer, 0, 0);
            var fence = encoder.createFence();
            encoder.submit();
            assertTrue(fence.awaitCompletion(5_000_000_000L));
            NativeImage image = new NativeImage(width, height, false);
            try (GpuBufferSlice.MappedView map = buffer.map(true, false)) {
                for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) image.setPixelABGR(x, height - 1 - y, map.data().getInt((y * width + x) * 4) | 0xFF000000);
            }
            return image;
        }
    }

    /** What Minecraft does to open the card, with ray tracing as {@code VulkanFeatureSetsMixin} asks for it. There are no mixins here, so {@link RayTracer} is told which one it is. */
    private static GpuDevice withRays(GpuDebugOptions options) throws Exception {
        Set<FeatureSet> needed = VulkanFeatureSets.requiredFeatureSets(), more = VulkanFeatureSets.requiredIfExtensionsAvailableFeatureSets(), all = new HashSet<>(needed);
        VulkanInstance instance = open(VulkanInstance.class.getDeclaredConstructor(String.class, int.class, int.class, boolean.class)).newInstance("Blockgine tests", 1, options.logLevel(), options.useValidationLayers());
        VulkanPhysicalDevice card = (VulkanPhysicalDevice) open(VulkanBackend.class.getDeclaredMethod("findPhysicalDevice", VulkanInstance.class, Set.class, Set.class)).invoke(null, instance, needed, more);
        Set<String> extensions = VulkanUtils.enumerateExtensions(card.vkPhysicalDevice());
        for (FeatureSet set : more) if (set.isSupported(card.vkPhysicalDevice(), extensions)) all.add(set);
        assertTrue(RayFeatures.SET.isSupported(card.vkPhysicalDevice(), extensions), "this card has no ray tracing");
        all.add(RayFeatures.SET);
        FeatureSet enabled = new FeatureSet("Enabled", all);
        VkDevice made = (VkDevice) open(VulkanBackend.class.getDeclaredMethod("createDevice", FeatureSet.class, VulkanPhysicalDevice.class)).invoke(null, enabled, card);
        long memory = (long) open(VulkanBackend.class.getDeclaredMethod("createVma", VkDevice.class)).invoke(null, made);
        VulkanDevice vulkan = new VulkanDevice(instance, card, enabled, made, memory, NoopCheckpointExtension.INSTANCE);
        GpuDevice device = new FrontendGpuDevice(vulkan, options);
        open(RayTracer.class.getDeclaredField("asked")).set(null, device);
        open(RayTracer.class.getDeclaredField("answer")).set(null, vulkan);
        return device;
    }

    private static <T extends AccessibleObject> T open(T of) {
        of.setAccessible(true);
        return of;
    }

    private static final float[][] STORY = {
            {1, 11, 0, 8}, {1, 21, 0, 9}, {1, 40, 0, 10}, {1, 63, 0, 9}, {1, 80, 0, 8}, {1, 92, 0, -2}, {1, 114, 0, 10}, {1, 130, 0, 10},
            {2, 8, 0, 9}, {2, 33, 0, 6}, {2, 26, 0, -14}, {2, 38, 0, -13}, {2, 53, 0, 9}, {2, 72, 0, 8}, {2, 82, 3, 8}, {2, 114, 3, 10}, {2, 132, 3, 8},
            {3, 13, 0, 9}, {3, 13, 0, -9}, {3, 10, 6, -28}, {3, 19, 12, -45}, {3, 40, 12, -45}, {3, 38, 18, -63},
            {4, 10, 0, 9}, {4, 36, 0, 8}, {4, 55, 0, 8}, {4, 68, 0, -4}, {4, 86, 0, 9}, {4, 104, 0, 8}, {4, 122, 0, 12}};

    private static final Object[][] SKIES = {
            {"noon", 12f, "clear", 0f}, {"noon-low", 12f, "clear", 0.05f}, {"morning", 7.5f, "clear", 0f}, {"dusk", 17.6f, "clear", 0f}, {"dusk-low", 18f, "clear", 0.05f}, {"night", 0f, "clear", 0f}, {"night-low", 21f, "clear", 0.05f},
            {"rain", 13f, "rain", 0f}, {"rain-low", 13f, "rain", 0.12f}, {"storm-night", 23f, "storm", 0f}, {"snow", 11f, "snow", 0f}, {"snow-low", 11f, "snow", 0.12f},
            {"bolt", 23f, "storm", 0f}, {"bolt-low", 23f, "storm", 0.12f}};

    private static void draw(Path folder, String name, RenderView view, Runnable step, int frames) throws Exception {
        if (!name.startsWith(System.getProperty("blockgine.look.only"))) return;
        SceneRenderer renderer = new SceneRenderer();
        StillParts parts = new StillParts(renderer, view);
        boolean rays = Boolean.getBoolean("blockgine.look.rays");
        for (long end = System.nanoTime() + 60_000_000_000L; rays && !renderer.raysReady() && System.nanoTime() < end; Thread.sleep(5)) {
            // The shaders of the rays compile on another thread.
            renderer.frame();
            parts.update(StillParts.LOADING);
            renderer.render(true, WIDTH * 2, HEIGHT * 2, view.camera(), view.lights(), view.time(), view.cutaway(), parts.visible(), view.draw());
            RenderSystem.getDevice().createCommandEncoder().submit();
        }
        assertEquals(rays, renderer.raysReady());
        GpuTextureView image = null;
        long begun = 0;
        List<Double> times = new ArrayList<>();
        for (int i = 0; i < frames; i++) {
            if (i >= 60 && i % 30 == 0) {
                long now = finished();
                if (i > 60) times.add((now - begun) / 30e6);
                begun = now;
            }
            step.run();
            renderer.frame();
            parts.update(StillParts.LOADING);
            view.camera().pixels = HEIGHT;
            image = renderer.render(rays, WIDTH * 2, HEIGHT * 2, view.camera(), view.lights(), view.time(), view.cutaway(), parts.visible(), view.draw());
            if (i < frames - 1) RenderSystem.getDevice().createCommandEncoder().submit();
        }
        System.out.println(name + ": " + times.stream().sorted().skip(times.size() / 2).findFirst().orElse(0.0) + " ms a frame, " + renderer.holds() + renderer.rayTiming());
        Files.createDirectories(folder);
        try (NativeImage picture = picture(image)) {
            picture.writeToFile(folder.resolve(name + ".png"));
        }
        parts.close();
        renderer.close();
    }

    /** The exhibits, and three levels of the game with the blocks of Minecraft. */
    @Test
    void theExhibits() throws Exception {
        NativeStack.grow();
        RenderSystem.initRenderThread();
        assertTrue(SDLInit.SDL_Init(32), SDLError::SDL_GetError);
        GpuBackend backend = Boolean.getBoolean("blockgine.look.vulkan") ? new VulkanBackend() : new GlBackend();
        backend.loadLibrary();
        GpuDebugOptions options = new GpuDebugOptions(2, true, false, false, false);
        boolean rays = Boolean.getBoolean("blockgine.look.rays");
        GpuDevice device = rays ? withRays(options) : backend.createDevice("Blockgine tests", 1, options);
        RenderSystem.initRenderer(device);
        System.out.println(device.getDeviceInfo().name() + ", " + device.getDeviceInfo().type());
        RenderSystem.setFallbackPipelineCache(new PipelineCache(RenderSystem.getPipelineBuilder(), SOURCE));
        Path folder = Path.of(System.getProperty("blockgine.look"), device.getDeviceInfo().backendName() + (rays ? "-rays" : ""));
        try {
            for (Exhibits.Page page : Exhibits.Page.values()) {
                Exhibits view = new Exhibits(page);
                draw(folder, page.name().toLowerCase(java.util.Locale.ROOT), view, () -> view.frame(1 / 60f), 180);
            }
            for (int depth : new int[] {1, 3, 6}) {
                try (Dungeon dungeon = new Dungeon(home.resolve("depth" + depth), depth)) {
                    draw(folder, "dungeon" + depth, dungeon.view(), dungeon::frame, 360);
                }
            }
            // The story: its number, and where the hero is.
            for (float[] at : STORY) {
                String name = "story" + (int) at[0] + "-" + (int) at[1] + "_" + (int) at[3];
                if (!name.startsWith(System.getProperty("blockgine.look.only"))) continue;
                try (Dungeon dungeon = Dungeon.story(home.resolve(name), (int) at[0], at[1], at[2], at[3])) {
                    draw(folder, name, dungeon.view(), dungeon::frame, 150);
                }
            }
            for (String title : new String[] {"Last stand", "The long run", "Up the cliff", "Nowhere to hide"}) {
                String name = "example-" + title.toLowerCase(java.util.Locale.ROOT).replace(' ', '-');
                if (!name.startsWith(System.getProperty("blockgine.look.only"))) continue;
                try (Dungeon dungeon = Dungeon.example(home.resolve(name), title)) {
                    draw(folder, name, dungeon.view(), dungeon::frame, 240);
                }
            }
            // Enemies that jump, climb and swim, after each of these frames.
            for (int frames : new int[] {160, 220, 340}) {
                String name = "moves-" + frames;
                if (!name.startsWith(System.getProperty("blockgine.look.only"))) continue;
                try (Dungeon dungeon = Dungeon.example(home.resolve(name), "Nowhere to hide")) {
                    draw(folder, name, dungeon.view(), () -> {
                        dungeon.frame();
                        dungeon.view().camera().distance = 34;
                        dungeon.view().camera().yaw = 0;
                        LockSupport.parkNanos(12_000_000);
                    }, frames);
                }
            }
            // The sky: its hour, its weather, and how low the camera is.
            for (Object[] sky : SKIES) {
                String name = "sky-" + sky[0];
                if (!name.startsWith(System.getProperty("blockgine.look.only"))) continue;
                int[] frames = {0};
                try (Dungeon garden = Dungeon.garden(home.resolve(name), (float) sky[1], (String) sky[2])) {
                    draw(folder, name, garden.view(), () -> {
                        garden.frame();
                        // Lightning again and again, so that the last frame has it.
                        if (name.contains("bolt") && frames[0]++ % 12 == 0) garden.view().event(new GameEvent("lightning", 0, 4, 2, 1, 0));
                        if ((float) sky[3] > 0) garden.view().camera().pitch = (float) sky[3];
                    }, 240);
                }
            }
            Exhibits balls = new Exhibits(Exhibits.Page.MIRRORS);
            draw(folder, "water-balls", Dungeon.wet(balls), () -> balls.frame(1 / 60f), 180);
            for (boolean diving : new boolean[] {false, true}) {
                try (Dungeon pool = Dungeon.pool(home.resolve("pool" + diving), diving)) {
                    draw(folder, diving ? "water-diving" : "water-pool", pool.view(), () -> {
                        pool.frame();
                        // The server of this match goes by the clock.
                        LockSupport.parkNanos(12_000_000);
                    }, 240);
                }
            }
        } finally {
            RenderSystem.shutdownRenderer();
        }
    }
}
