package dev.deritu.blockgine.fabric;

import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.PipelineCache;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.device.DeviceInfo;
import com.mojang.renderpearl.api.device.DeviceType;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.IndexType;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.deritu.blockgine.render.Camera;
import dev.deritu.blockgine.render.Cutaway;
import dev.deritu.blockgine.render.Detail;
import dev.deritu.blockgine.render.Heaven;
import dev.deritu.blockgine.render.LightRig;
import dev.deritu.blockgine.render.Pace;
import dev.deritu.blockgine.render.RenderQueue;
import dev.deritu.blockgine.render.ShadowSlots;
import dev.deritu.blockgine.render.Sight;
import dev.deritu.blockgine.render.VertexBatch;
import dev.deritu.blockgine.asset.Images;
import dev.deritu.blockgine.asset.Mips;
import dev.deritu.blockgine.minecraft.Glint;
import dev.deritu.blockgine.minecraft.MinecraftFiles;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Stream;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MappableRingBuffer;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import org.joml.FrustumIntersection;
import org.joml.Intersectionf;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** Draws render queues into its own image with Minecraft's graphics device, so it works on OpenGL and Vulkan. Render thread only. */
public final class SceneRenderer implements AutoCloseable {
    private static final int SHADOW_SIZE = 2048, UNIFORM_SIZE = 64 * 2 + 16 * 21 + 16 * 2 * LightRig.MAX_POINTS;
    private static final int MAX_TEXTURE = 8192;
    private static final float SHADOW_REACH = 24;
    /** The same numbers as in scene.fsh and box.glsl. */
    private static final int SIDE = 512;
    private static final float SPREAD = 1.03f, NEAR = 0.9f;
    /** No graphics card asks for more than this between two pieces of a buffer of uniforms. */
    private static final int STEP = 256;
    private static final Vector3f[] WAYS = {new Vector3f(1, 0, 0), new Vector3f(-1, 0, 0), new Vector3f(0, 1, 0), new Vector3f(0, -1, 0), new Vector3f(0, 0, 1), new Vector3f(0, 0, -1)};
    private static final VertexFormat FORMAT = VertexFormat.builder(0).addAttribute("Position", GpuFormat.RGB32_FLOAT).addAttribute("UV0", GpuFormat.RG32_FLOAT)
            .addAttribute("Color", GpuFormat.RGBA8_UNORM).addAttribute("Normal", GpuFormat.RGBA8_SNORM).addAttribute("Material", GpuFormat.RGBA8_UNORM).build();
    /** The second buffer of what has more images. {@link VertexBatch#DETAIL_SIZE} says what is in it. */
    private static final VertexFormat DETAILS = VertexFormat.builder(0).addAttribute("Tangent", GpuFormat.RGBA8_SNORM).addAttribute("Light", GpuFormat.RGBA8_UNORM).build();
    private static final BindGroupLayout SCENE = BindGroupLayout.builder().withUniform("Scene", UniformType.UNIFORM_BUFFER).build();
    private static final BindGroupLayout IMAGES = BindGroupLayout.builder().withUniform("Sampler0", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("ShadowMap", UniformType.COMBINED_IMAGE_SAMPLER).withUniform("LampShadows", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("ItemGlint", UniformType.COMBINED_IMAGE_SAMPLER).withUniform("ArmourGlint", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("SkySheet", UniformType.COMBINED_IMAGE_SAMPLER).withUniform("RoofMap", UniformType.COMBINED_IMAGE_SAMPLER).build();
    private static final BindGroupLayout SKY = BindGroupLayout.builder().withUniform("SkySheet", UniformType.COMBINED_IMAGE_SAMPLER).withUniform("RoofMap", UniformType.COMBINED_IMAGE_SAMPLER).build();
    private static final BindGroupLayout DEPTH = BindGroupLayout.builder().withUniform("Depth", UniformType.COMBINED_IMAGE_SAMPLER).build();
    private static final BindGroupLayout AROUND = BindGroupLayout.builder().withUniform("Around", UniformType.COMBINED_IMAGE_SAMPLER).build();
    private static final BindGroupLayout MAPS = BindGroupLayout.builder().withUniform("NormalMap", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("SurfaceMap", UniformType.COMBINED_IMAGE_SAMPLER).withUniform("LightMap", UniformType.COMBINED_IMAGE_SAMPLER).build();
    private static final BindGroupLayout FACE = BindGroupLayout.builder().withUniform("Face", UniformType.UNIFORM_BUFFER).build();
    private static final RenderPipeline MAIN = pipeline("scene", SCENE).withBindGroupLayout(IMAGES).withColorTargetState(ColorTargetState.DEFAULT).build();
    /** The same with holes. Apart, because whoever may leave pixels out is slower with all of them. */
    private static final RenderPipeline CUT = pipeline("scene", SCENE).withLocation(Identifier.fromNamespaceAndPath("blockgine", "pipeline/cut")).withShaderDefine("CUT").withBindGroupLayout(IMAGES)
            .withColorTargetState(ColorTargetState.DEFAULT).build();
    /** For what may be between the camera and the hero. */
    private static final RenderPipeline HOLE = pipeline("scene", SCENE).withLocation(Identifier.fromNamespaceAndPath("blockgine", "pipeline/hole")).withShaderDefine("HOLE").withBindGroupLayout(IMAGES)
            .withColorTargetState(ColorTargetState.DEFAULT).build();
    /** For materials with more images than their colour, and the same with a hole. */
    private static final RenderPipeline MAPPED = shining(mapped("mapped")).build(), MAPPED_HOLE = shining(mapped("mapped_hole")).withShaderDefine("HOLE").build();
    /** Those of {@link #MAIN} and {@link #HOLE} that reflect what is around them. The shader of the rest stays as short as it was, which weak cards notice. */
    private static final RenderPipeline POLISHED = shining(polished("polished")).build(), POLISHED_HOLE = shining(polished("polished_hole")).withShaderDefine("HOLE").build();
    /** For {@link Mirrors}: only the light and how far it is. */
    private static final RenderPipeline SEEN = pipeline("scene", SCENE).withLocation(Identifier.fromNamespaceAndPath("blockgine", "pipeline/seen")).withShaderDefine("MIRROR_SIDE").withBindGroupLayout(IMAGES)
            .withColorTargetState(ColorTargetState.DEFAULT).build(), SEEN_MAPPED = mapped("seen_mapped").withShaderDefine("MIRROR_SIDE").build();
    /** For water and lava, over everything else: they do not hide what is behind, not even from each other. */
    private static final RenderPipeline LIQUID = pipeline("scene", SCENE).withLocation(Identifier.fromNamespaceAndPath("blockgine", "pipeline/liquid")).withShaderDefine("LIQUID").withBindGroupLayout(IMAGES)
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT)).withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false)).build();
    private static final RenderPipeline SHADOW = pipeline("shadow", SCENE).build();
    private static final RenderPipeline LAMP = pipeline("lamp", FACE).withBindGroupLayout(SCENE).build();
    /** The sky where nothing else is, the same for {@link Mirrors}, and what falls from it, over the finished picture. Each one is a single triangle that covers all. */
    private static final RenderPipeline HEAVEN = heaven("heaven").withColorTargetState(ColorTargetState.DEFAULT).withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false)).build(),
            HEAVEN_SIDE = heaven("heaven_side").withShaderDefine("MIRROR_SIDE").withColorTargetState(ColorTargetState.DEFAULT).withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false)).build(),
            FALLING = heaven("falling").withShaderDefine("FALLING").withBindGroupLayout(DEPTH).withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT)).build();

    /** The keys of the pictures of what is enchanted, for items and for armour. */
    static final List<String> GLINTS = List.of("glint/item", "glint/armour");
    /** Those of the sky and of the map of the roofs, which are white in a level without a sky of its own. */
    static final String SHEET = "sky#crisp", ROOFS = "roofs#crisp";

    /** For Minecraft to compile them with its own, in other threads and before anything is drawn. */
    private static RenderPipeline.Builder polished(String name) {
        return pipeline("scene", SCENE).withLocation(Identifier.fromNamespaceAndPath("blockgine", "pipeline/" + name)).withBindGroupLayout(IMAGES).withColorTargetState(ColorTargetState.DEFAULT);
    }

    private static RenderPipeline.Builder heaven(String name) {
        Identifier shader = Identifier.fromNamespaceAndPath("blockgine", "core/heaven");
        return RenderPipeline.builder().withLocation(Identifier.fromNamespaceAndPath("blockgine", "pipeline/" + name)).withVertexShader(shader).withFragmentShader(shader)
                .withBindGroupLayout(SCENE).withBindGroupLayout(SKY).withPrimitiveTopology(PrimitiveTopology.TRIANGLES).withCull(false);
    }

    private static RenderPipeline.Builder shining(RenderPipeline.Builder pipeline) {
        return pipeline.withShaderDefine("SHINES").withBindGroupLayout(AROUND);
    }

    public static Stream<PipelineCache.Key> pipelines() {
        return Stream.concat(Mirrors.pipelines(), Stream.of(new PipelineCache.Key(SEEN, Mirrors.SIDES.subpass(0)), new PipelineCache.Key(SEEN_MAPPED, Mirrors.SIDES.subpass(0)), new PipelineCache.Key(MAIN, RenderPassLayouts.COLOR_DEPTH.subpass(0)), new PipelineCache.Key(CUT, RenderPassLayouts.COLOR_DEPTH.subpass(0)), new PipelineCache.Key(HOLE, RenderPassLayouts.COLOR_DEPTH.subpass(0)),
                new PipelineCache.Key(POLISHED, RenderPassLayouts.COLOR_DEPTH.subpass(0)), new PipelineCache.Key(POLISHED_HOLE, RenderPassLayouts.COLOR_DEPTH.subpass(0)),
                new PipelineCache.Key(LIQUID, RenderPassLayouts.COLOR_DEPTH.subpass(0)),
                new PipelineCache.Key(MAPPED, RenderPassLayouts.COLOR_DEPTH.subpass(0)), new PipelineCache.Key(MAPPED_HOLE, RenderPassLayouts.COLOR_DEPTH.subpass(0)),
                new PipelineCache.Key(SHADOW, RenderPassLayouts.DEPTH_ONLY.subpass(0)), new PipelineCache.Key(LAMP, RenderPassLayouts.DEPTH_ONLY.subpass(0)),
                new PipelineCache.Key(HEAVEN, RenderPassLayouts.COLOR_DEPTH.subpass(0)), new PipelineCache.Key(HEAVEN_SIDE, Mirrors.SIDES.subpass(0)), new PipelineCache.Key(FALLING, RenderPassLayouts.COLOR_ONLY.subpass(0))));
    }

    private static RenderPipeline.Builder pipeline(String name, BindGroupLayout uniforms) {
        Identifier shader = Identifier.fromNamespaceAndPath("blockgine", "core/" + name);
        return RenderPipeline.builder().withLocation(Identifier.fromNamespaceAndPath("blockgine", "pipeline/" + name)).withVertexShader(shader).withFragmentShader(shader)
                .withBindGroupLayout(uniforms).withVertexBinding(0, FORMAT).withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                .withDepthStencilState(DepthStencilState.DEFAULT).withCull(false);
    }

    private static RenderPipeline.Builder mapped(String name) {
        return pipeline("scene", SCENE).withLocation(Identifier.fromNamespaceAndPath("blockgine", "pipeline/" + name)).withShaderDefine("MAPS").withBindGroupLayout(IMAGES).withBindGroupLayout(MAPS)
                .withVertexBinding(1, DETAILS).withColorTargetState(ColorTargetState.DEFAULT);
    }

    private record Image(GpuTexture texture, GpuTextureView view) {}

    /** One draw call. */
    private static final class Draw extends Sight.Piece {
        final String texture;
        final GpuBufferSlice vertices;
        final GpuBuffer indices;
        final int indexCount, firstIndex, vertexOffset;
        /** Null when it has only one image. */
        final String[] images;
        final GpuBufferSlice details;
        /** Null when it has only one level. The sun, the lamps and the camera see the same one, so that nothing shadows itself. */
        final VertexBatch levels;
        final boolean polished;
        int level;

        Draw(String key, String[] images, VertexBatch batch, GpuBufferSlice vertices, GpuBufferSlice details, GpuBuffer indices, int indexCount, int firstIndex, int vertexOffset) {
            this(key, images, batch, vertices, details, indices, indexCount, firstIndex, vertexOffset, Sight.around(batch));
        }

        private Draw(String key, String[] images, VertexBatch batch, GpuBufferSlice vertices, GpuBufferSlice details, GpuBuffer indices, int indexCount, int firstIndex, int vertexOffset, Vector3f[] around) {
            super(around[0], around[1]);
            texture = images == null ? key : images[0];
            this.images = details == null ? null : images;
            this.details = details;
            levels = batch.detail() == null ? null : batch;
            polished = batch.polished();
            this.vertices = vertices;
            this.indices = indices;
            this.indexCount = indexCount;
            this.firstIndex = firstIndex;
            this.vertexOffset = vertexOffset;
        }
    }

    /** Geometry that stays on the graphics card. */
    static final class Uploaded implements AutoCloseable {
        final RenderQueue queue;
        /** What is not there yet. */
        private final Iterator<Map.Entry<String, VertexBatch>> left;
        private final List<Draw> draws = new ArrayList<>();
        /** The same geometry for rays, once they have needed it. */
        private RayTracer.Mesh traced;

        private Uploaded(RenderQueue queue) {
            this.queue = queue;
            left = queue.batches().entrySet().iterator();
        }

        boolean whole() {
            return !left.hasNext();
        }

        @Override
        public void close() {
            for (Draw draw : draws) {
                living -= draw.details == null ? 2 : 3;
                if (draw.details != null) draw.details.buffer().close();
                draw.vertices.buffer().close();
                draw.indices.close();
            }
            draws.clear();
            if (traced != null) traced.close();
            traced = null;
        }
    }

    private final Map<String, Image> images = new HashMap<>();
    private final List<Image> replaced = new ArrayList<>();
    /** The pictures that other threads are decoding. */
    private final Map<String, CompletableFuture<NativeImage[]>> decoding = new HashMap<>();
    private final MappableRingBuffer uniforms = new MappableRingBuffer(() -> "Blockgine scene", GpuBuffer.USAGE_MAP_WRITE | GpuBuffer.USAGE_UNIFORM, UNIFORM_SIZE);
    /** For the images with smaller versions. It looks along what is seen from the side, so that a floor is not blurred. */
    private final GpuSampler smooth;
    private final GpuTexture shadowTexture;
    private final GpuTextureView shadowView;
    private final GpuTexture lampTexture;
    private final GpuTextureView lampView;
    private final MappableRingBuffer faces = new MappableRingBuffer(() -> "Blockgine lamps", GpuBuffer.USAGE_MAP_WRITE | GpuBuffer.USAGE_UNIFORM, STEP * 6 * (LightRig.MAX_SHADOWS + 1));
    /** The lamps that cast shadows, more of them on a card that is not part of the processor. */
    private final ShadowSlots slots = new ShadowSlots(strong(RenderSystem.getDevice().getDeviceInfo()) ? LightRig.MORE_SHADOWS : LightRig.MAX_SHADOWS);
    /** Only while something shines and there are no rays. */
    private Mirrors mirrors;
    private final Matrix4f facing = new Matrix4f();
    /** What of the sky is on the card now. */
    private Object sheet, roofs;
    private int roofsVersion;
    private final Pace pace = new Pace(strong(RenderSystem.getDevice().getDeviceInfo()));
    private long lastFrame;
    /** Whether something of the last frame reflects what is around it. */
    private boolean shining;
    private MappableRingBuffer vertices, indices, details;
    /** The one that chooses the detail of what stays. */
    private final Detail.Eye eye = new Detail.Eye();
    /** Triangles that the card has been given, for the camera, the sun and the lamps. */
    private static long sent;
    private TextureTarget target;
    private RayTracer rays;
    /** The same while another thread makes it. */
    private CompletableFuture<RayTracer> comingRays;
    /** Whether the last frame was made with rays. */
    private boolean tracing;
    private boolean raysFailed;
    /** What the sun sees in this frame. */
    private final Matrix4f shadow = new Matrix4f();
    /** How far the glint has moved, and how strong it is. */
    private final Vector4f glint = new Vector4f();
    /** Lists that each frame fills again: the parts that do not move, and those that the sun, a side of a lamp or the camera sees. */
    private final ArrayList<List<Draw>> parts = new ArrayList<>();
    private final ArrayList<Draw> seen = new ArrayList<>(), mapped = new ArrayList<>(), polished = new ArrayList<>();
    /** Buffers of {@link Uploaded} that exist now. */
    private static int living;
    /** What has geometry for rays. */
    private final List<Uploaded> traced = new ArrayList<>();

    SceneRenderer() {
        GpuDevice device = RenderSystem.getDevice();
        int sideways = device.getDeviceInfo().hintsAndWorkarounds().anisotropyHasKnownIssues() ? 1 : Math.clamp(device.getDeviceInfo().limits().maxAnisotropy(), 1, 4);
        smooth = device.createSampler(AddressMode.REPEAT, AddressMode.REPEAT, FilterMode.LINEAR, FilterMode.LINEAR, sideways, OptionalDouble.empty());
        shadowTexture = device.createTexture("Blockgine shadow map", GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_RENDER_ATTACHMENT, GpuFormat.D32_FLOAT, SHADOW_SIZE, SHADOW_SIZE, 1, 1);
        shadowView = device.createTextureView(shadowTexture);
        lampTexture = device.createTexture("Blockgine lamp shadows", GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_RENDER_ATTACHMENT, GpuFormat.D32_FLOAT, SIDE * 3 * (slots.many / 4), SIDE * 2 * 4, 1, 1);
        lampView = device.createTextureView(lampTexture);
        NativeImage white = new NativeImage(1, 1, false);
        white.setPixel(0, 0, 0xFFFFFFFF);
        images.put(RenderQueue.PLAIN, upload("white", white));
        noGlint();
    }

    /** Whether the card has power to spare. OpenGL does not say what kind it is, only its name. */
    static boolean strong(DeviceInfo card) {
        String name = card.name().toLowerCase(Locale.ROOT);
        return card.type() == DeviceType.DISCRETE || card.type() == DeviceType.OTHER && Stream.of("geforce", "nvidia rtx", "quadro", "radeon rx", "radeon pro").anyMatch(name::contains);
    }

    /** Whether it is a picture that no queue draws. */
    static boolean own(String key) {
        return GLINTS.contains(key) || key.equals(SHEET) || key.equals(ROOFS);
    }

    /** Black, so nothing shines. */
    private void noGlint() {
        for (String key : GLINTS) {
            NativeImage black = new NativeImage(1, 1, false);
            black.setPixel(0, 0, 0xFF000000);
            images.put(key, upload(key, black));
        }
    }

    /** The textures of what is enchanted, of the resource packs in use. One that cannot be read does not shine. */
    void glints(MinecraftFiles files) {
        forget(GLINTS::contains);
        noGlint();
        for (int i = 0; i < 2; i++) {
            byte[] png = files.read(i == 0 ? Glint.FILE : Glint.ARMOUR_FILE);
            if (png == null) continue;
            try {
                Image made = upload(GLINTS.get(i), png(GLINTS.get(i), png)), black = images.put(GLINTS.get(i), made);
                black.view.close();
                black.texture.close();
            } catch (IOException | IllegalArgumentException e) {
                BlockgineClient.LOG.warn("What is enchanted does not shine: {}", GLINTS.get(i), e);
            }
        }
    }

    /** The options of Minecraft about it. Call it before each frame. */
    void glint(long millis, double speed, double strength) {
        float[] moved = Glint.moved(millis, speed);
        glint.set(moved[0], moved[1], (float) Math.clamp(strength, 0, 1), 0);
    }

    /** The smaller versions of an image come after it. */
    private static Image upload(String name, NativeImage... levels) {
        try {
            GpuDevice device = RenderSystem.getDevice();
            GpuTexture texture = device.createTexture("Blockgine " + name, GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, GpuFormat.RGBA8_UNORM, levels[0].getWidth(), levels[0].getHeight(), 1, levels.length);
            for (int i = 0; i < levels.length; i++) levels[i].writeToGpuTexture(device.createCommandEncoder(), texture, i, 0, 0, 0);
            return new Image(texture, device.createTextureView(texture));
        } finally {
            for (NativeImage level : levels) level.close();
        }
    }

    /** Whether an image has smaller versions for what is far: those of models that are not pixel art. */
    private static boolean shrinks(String key) {
        return !key.isEmpty() && !key.startsWith("ui/") && !GLINTS.contains(key) && !RenderQueue.crisp(key);
    }

    private static NativeImage[] levels(String key, byte[] encoded) {
        NativeImage first = decode(key, encoded);
        boolean normals = key.endsWith(RenderQueue.NORMALS);
        if (!shrinks(key) && !normals) return new NativeImage[] {first};
        int width = first.getWidth(), height = first.getHeight();
        int[] pixels = first.getPixels();
        int[][] made = shrinks(key) ? Mips.of(pixels, width, height, normals ? Mips.Kind.NORMALS : key.endsWith(RenderQueue.SURFACE) ? Mips.Kind.SURFACE : Mips.Kind.COLOR) : new int[][] {Mips.opaque(pixels)};
        NativeImage[] out = new NativeImage[made.length];
        out[0] = first;
        for (int level = normals ? 0 : 1; level < out.length; level++) {
            int w = width >> level, h = height >> level;
            if (level > 0) out[level] = new NativeImage(w, h, false);
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) out[level].setPixel(x, y, made[level][y * w + x]);
        }
        return out;
    }

    /** Reads the size from the PNG header, so a small file cannot ask for gigabytes when it is decoded. */
    private static void checkSize(String key, byte[] encoded) {
        if (encoded.length < 24) throw new IllegalArgumentException("Not a PNG image: " + key);
        ByteBuffer header = ByteBuffer.wrap(encoded);
        int width = header.getInt(16), height = header.getInt(20);
        if (width < 1 || height < 1 || width > MAX_TEXTURE || height > MAX_TEXTURE) throw new IllegalArgumentException("Image size not supported: " + key);
    }

    private static NativeImage png(String key, byte[] encoded) throws IOException {
        checkSize(key, encoded);
        return NativeImage.read(encoded);
    }

    private static NativeImage jpeg(byte[] encoded, boolean numbers) throws IOException {
        var from = Images.read(encoded, MAX_TEXTURE, 0);
        NativeImage to = new NativeImage(from.getWidth(), from.getHeight(), false);
        int[] row = new int[from.getWidth()], all = numbers ? Images.numbers(from) : null;
        for (int y = 0; y < from.getHeight(); y++) {
            if (numbers) System.arraycopy(all, y * row.length, row, 0, row.length);
            else from.getRGB(0, y, row.length, 1, row, 0, row.length);
            for (int x = 0; x < row.length; x++) to.setPixel(x, y, row[x]);
        }
        return to;
    }

    /** A normal map without bumps, a rough surface without metal, and no light. */
    private static final int FLAT = 0xFF8080FF, DULL = 0xFF00FF00, DARK = 0xFF000000;

    private static NativeImage decode(String key, byte[] encoded) {
        try {
            return Images.isJpeg(encoded) ? jpeg(encoded, key.endsWith(RenderQueue.NORMALS) || key.endsWith(RenderQueue.SURFACE)) : png(key, encoded);
        } catch (IOException | IllegalArgumentException e) {
            // Anyone can bring models. One bad picture must not close Minecraft.
            BlockgineClient.LOG.warn("Drawn without its image, only PNG and JPEG are supported: {}", key, e);
            NativeImage white = new NativeImage(1, 1, false);
            white.setPixel(0, 0, key.endsWith(RenderQueue.NORMALS) ? FLAT : key.endsWith(RenderQueue.SURFACE) ? DULL : key.endsWith(RenderQueue.LIGHT) ? DARK : 0xFFFFFFFF);
            return white;
        }
    }

    /** The image for a key, decoded the first time. */
    GpuTextureView image(String key, Supplier<byte[]> file) {
        Image image = images.get(key);
        if (image == null) {
            CompletableFuture<NativeImage[]> begun = decoding.remove(key);
            image = upload(key, begun != null ? begun.join() : levels(key, file.get()));
            images.put(key, image);
        }
        return image.view;
    }

    /** Has another thread decode the image, if it is not there yet. Returns whether {@link #image} would not have to wait. */
    boolean decoded(String key, Supplier<byte[]> file) {
        if (images.containsKey(key)) return true;
        return decoding.computeIfAbsent(key, k -> CompletableFuture.supplyAsync(() -> levels(k, file.get()), Util.backgroundExecutor())).isDone();
    }

    /** The number of images on the card and their megabytes, for the self test. */
    String holds() {
        long bytes = 0;
        for (Image image : images.values()) for (int i = 0; i < image.texture.getMipLevels(); i++) bytes += 4L * image.texture.getWidth(i) * image.texture.getHeight(i);
        return images.size() + " images of " + bytes / 1024 + " KB, " + living + " buffers";
    }

    /** Another picture for the same key. The one of before may already be part of this frame, so it goes with the next one. */
    void replace(String key, byte[] encoded) {
        Image old = images.remove(key);
        if (old != null) replaced.add(old);
        image(key, () -> encoded);
    }

    /** A square picture that changes all the time: 0xAARRGGBB, from the top. Its place on the card stays the same while its size does. */
    GpuTextureView pixels(String key, int size, int[] pixels) {
        Image image = images.get(key);
        try (NativeImage out = new NativeImage(size, size, false)) {
            for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) out.setPixel(x, y, pixels[y * size + x]);
            if (image == null) {
                GpuDevice device = RenderSystem.getDevice();
                GpuTexture texture = device.createTexture("Blockgine " + key, GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, GpuFormat.RGBA8_UNORM, size, size, 1, 1);
                image = new Image(texture, device.createTextureView(texture));
                images.put(key, image);
            }
            out.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), image.texture);
        }
        return image.view;
    }

    /** Call it before drawing each frame. */
    void frame() {
        for (Image image : replaced) {
            image.view.close();
            image.texture.close();
        }
        replaced.clear();
    }

    boolean hasImage(String key) {
        return images.containsKey(key);
    }

    /** Gives back the images that no screen uses any more. */
    void forget(Predicate<String> gone) {
        images.entrySet().removeIf(entry -> {
            if (!gone.test(entry.getKey())) return false;
            entry.getValue().view.close();
            entry.getValue().texture.close();
            return true;
        });
    }

    /** A place for the geometry of a queue, which {@link #more} fills. The queue does not change from now on. */
    static Uploaded begin(RenderQueue queue) {
        return new Uploaded(queue);
    }

    /** Uploads one more batch: all the triangles of a queue with the same texture. */
    static void more(Uploaded part) {
        Map.Entry<String, VertexBatch> next = part.left.next();
        VertexBatch batch = next.getValue();
        if (batch.indexCount() == 0) return;
        GpuDevice device = RenderSystem.getDevice();
        GpuBuffer v = device.createBuffer(() -> "Blockgine static vertices", GpuBuffer.USAGE_VERTEX, batch.vertices());
        GpuBuffer i = device.createBuffer(() -> "Blockgine static indices", GpuBuffer.USAGE_INDEX, batch.allIndices());
        ByteBuffer details = batch.details();
        GpuBuffer d = details == null ? null : device.createBuffer(() -> "Blockgine static details", GpuBuffer.USAGE_VERTEX, details);
        living += d == null ? 2 : 3;
        part.draws.add(new Draw(next.getKey(), part.queue.images(next.getKey()), batch, v.slice(), d == null ? null : d.slice(), i, batch.indexCount(), 0, 0));
    }

    private static MappableRingBuffer fit(MappableRingBuffer buffer, int usage, int size) {
        if (buffer != null && buffer.size() >= size) return buffer;
        if (buffer != null) buffer.close();
        return new MappableRingBuffer(() -> "Blockgine moving geometry", GpuBuffer.USAGE_MAP_WRITE | usage, Math.max(1 << 20, size + size / 2));
    }

    private List<Draw> stream(RenderQueue queue) {
        int vertexBytes = 0, indexBytes = 0, detailBytes = 0;
        for (VertexBatch batch : queue.batches().values()) {
            vertexBytes += batch.vertexCount() * VertexBatch.VERTEX_SIZE;
            indexBytes += batch.indexCount() * 4;
            if (batch.details() != null) detailBytes += batch.vertexCount() * VertexBatch.DETAIL_SIZE;
        }
        List<Draw> draws = new ArrayList<>();
        if (indexBytes == 0) return draws;
        vertices = fit(vertices, GpuBuffer.USAGE_VERTEX, vertexBytes);
        indices = fit(indices, GpuBuffer.USAGE_INDEX, indexBytes);
        GpuBuffer v = vertices.currentBuffer(), i = indices.currentBuffer();
        int firstVertex = 0, firstIndex = 0;
        if (detailBytes > 0) {
            details = fit(details, GpuBuffer.USAGE_VERTEX, detailBytes);
            try (GpuBufferSlice.MappedView map = details.currentBuffer().map(false, true)) {
                for (VertexBatch batch : queue.batches().values()) if (batch.details() != null) map.data().put(batch.details());
            }
        }
        long firstDetail = 0;
        try (GpuBufferSlice.MappedView vertexMap = v.map(false, true); GpuBufferSlice.MappedView indexMap = i.map(false, true)) {
            for (Map.Entry<String, VertexBatch> entry : queue.batches().entrySet()) {
                VertexBatch batch = entry.getValue();
                if (batch.indexCount() == 0) continue;
                vertexMap.data().put(batch.vertices());
                indexMap.data().put(batch.indices());
                // Both buffers have the same offset of vertices in a draw, so the one with the details begins where it fits this batch.
                long bytes = batch.details() == null ? 0 : (long) batch.vertexCount() * VertexBatch.DETAIL_SIZE;
                if (bytes == 0) draws.add(new Draw(entry.getKey(), queue.images(entry.getKey()), batch, v.slice(), null, i, batch.indexCount(), firstIndex, firstVertex));
                else draws.add(new Draw(entry.getKey(), queue.images(entry.getKey()), batch, v.slice((long) firstVertex * VertexBatch.VERTEX_SIZE, (long) batch.vertexCount() * VertexBatch.VERTEX_SIZE),
                        details.currentBuffer().slice(firstDetail, bytes), i, batch.indexCount(), firstIndex, 0));
                firstDetail += bytes;
                firstVertex += batch.vertexCount();
                firstIndex += batch.indexCount();
            }
        }
        return draws;
    }

    private void closeRays() {
        for (Uploaded part : traced) {
            if (part.traced != null) part.traced.close();
            part.traced = null;
        }
        traced.clear();
        if (rays != null) rays.close();
        rays = null;
        tracing = false;
        if (comingRays != null) comingRays.thenAcceptAsync(RayTracer::close, Minecraft.getInstance());
        comingRays = null;
    }

    /** Has the rays ready, with the geometry of these parts, a little in each frame. Returns whether all of it is there. After a failure too, because then there is nothing to wait for. */
    boolean prepareRays(List<Uploaded> still) {
        return prepareRays(still, StillParts.PLAYING);
    }

    /** Whether these parts could be drawn now with what draws the others. While that is rays, it builds what they need, a little in each frame. */
    boolean seenByRays(List<Uploaded> still) {
        return !tracing || prepareRays(still);
    }

    private boolean prepareRays(List<Uploaded> still, long nanos) {
        if (!canTrace() || raysFailed) return true;
        try {
            if (rays == null) {
                if (comingRays == null) comingRays = RayTracer.begin();
                if (!comingRays.isDone()) return false;
                CompletableFuture<RayTracer> done = comingRays;
                comingRays = null;
                rays = done.join();
            }
            return rays.prepare(traced(still), queues(still), nanos);
        } catch (RuntimeException | LinkageError e) {
            noRays(e);
            return true;
        }
    }

    private void noRays(Throwable e) {
        BlockgineClient.LOG.error("Ray tracing failed, back to the normal light", e);
        raysFailed = true;
        closeRays();
    }

    private List<RayTracer.Mesh> traced(List<Uploaded> still) {
        traced.removeIf(part -> part.traced == null);
        List<RayTracer.Mesh> meshes = new ArrayList<>();
        for (Uploaded part : still) {
            if (part.traced == null) {
                part.traced = rays.mesh();
                traced.add(part);
            }
            meshes.add(part.traced);
        }
        return meshes;
    }

    private static List<RenderQueue> queues(List<Uploaded> still) {
        List<RenderQueue> queues = new ArrayList<>();
        for (Uploaded part : still) queues.add(part.queue);
        return queues;
    }

    /** Whether this computer can trace rays. */
    boolean canTrace() {
        return RayTracer.available();
    }

    /** Whether the last try ended badly. Asking forgets it, so whoever asks decides when to try again. */
    boolean raysFailed() {
        boolean failed = raysFailed;
        raysFailed = false;
        return failed;
    }

    /** The picture made with rays, or null when it was not possible. */
    private GpuTextureView trace(int width, int height, Matrix4f viewProjection, List<Uploaded> still, RenderQueue moving) {
        try {
            for (Uploaded part : still) for (Draw draw : part.draws) textures(part.queue, draw);
            moving.batches().forEach((key, batch) -> {
                if (batch.indexCount() == 0) return;
                String[] images = moving.images(key);
                if (images == null) texture(moving, key);
                else for (String image : images) if (image != null) texture(moving, image);
            });
            GpuTextureView image = rays.render(width, height, uniforms.currentBuffer(), viewProjection, traced(still), queues(still), moving, this::view);
            uniforms.rotate();
            return image;
        } catch (RuntimeException | LinkageError e) {
            noRays(e);
            return null;
        }
    }

    /** The pictures of the sky, when they are others. */
    private void sky(Heaven heaven) {
        long now = System.nanoTime();
        pace.frame((now - lastFrame) / 1e9f, heaven != null && heaven.rain + heaven.snow > 0);
        lastFrame = now;
        if (heaven == null) return;
        if (heaven.sheet != null && heaven.sheet != sheet) replace(SHEET, heaven.sheet.bytes());
        if (heaven.sheet != null) sheet = heaven.sheet;
        if (heaven.roofs == null || heaven.roofs == roofs && heaven.roofs.version() == roofsVersion) return;
        Image old = roofs == heaven.roofs ? null : images.remove(ROOFS);
        if (old != null) replaced.add(old);
        pixels(ROOFS, heaven.roofs.size, heaven.roofs.pixels());
        roofs = heaven.roofs;
        roofsVersion = heaven.roofs.version();
    }

    /** One that is not there is white. */
    private GpuTextureView view(String key) {
        Image image = images.get(key);
        return image == null ? images.get(RenderQueue.PLAIN).view : image.view;
    }

    private void bindSky(RenderPass pass) {
        pass.setUniform("SkySheet", view(SHEET), RenderSystem.getSamplerCache().getRepeat(FilterMode.NEAREST));
        pass.setUniform("RoofMap", view(ROOFS), RenderSystem.getSamplerCache().getRepeat(FilterMode.NEAREST));
    }

    private void heaven(RenderPass pass, RenderPipeline pipeline, GpuBuffer block) {
        pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline, pass.activeSubpass()));
        pass.setUniform("Scene", block);
        bindSky(pass);
        if (pipeline == FALLING) pass.setUniform("Depth", target.getDepthTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
        pass.draw(3, 1, 0, 0);
    }

    /** Whether rays hold memory of the card now. */
    boolean raysReady() {
        return rays != null;
    }

    /** Milliseconds of the graphics card, or nothing without rays. */
    String rayTiming() {
        return rays == null ? "" : ", " + rays.timing();
    }

    /** Whether some geometry may be left out by the cutaway: what is high, and what the way from the camera to the hero passes by. */
    private static boolean cuts(Cutaway cut, Vector3f eye, Draw draw) {
        if (draw.max.y > cut.ceiling()) return true;
        Vector3f low = eye.min(cut.hero(), new Vector3f()).sub(cut.radius(), cut.radius(), cut.radius()), high = eye.max(cut.hero(), new Vector3f()).add(cut.radius(), cut.radius(), cut.radius());
        return cut.radius() > 0 && Intersectionf.testAabAab(low, high, draw.min, draw.max);
    }

    /** Returns the finished image, upside down as the graphics device leaves it. {@code cut} may be null. */
    GpuTextureView render(boolean withRays, int width, int height, Camera camera, LightRig lights, float time, Cutaway cut, List<Uploaded> still, RenderQueue moving) {
        GpuDevice device = RenderSystem.getDevice();
        List<LightRig.Point> points = lights.nearest(camera.target);
        boolean zeroToOne = device.getDeviceInfo().isZZeroToOne();
        sky(lights.heaven);
        slots.next(points, lights.shadows(points, camera.target, slots.many));
        // Only once something that shines has been seen, and never in the same frame as the rays.
        if (shining && !tracing && mirrors == null) mirrors = new Mirrors(UNIFORM_SIZE, slots.many == LightRig.MAX_SHADOWS);
        int step = mirrors == null ? -1 : mirrors.plan.next(camera.target, shining);
        if (mirrors != null && !mirrors.plan.needed()) closeMirrors();
        Matrix4f viewProjection = writeUniforms(camera, lights, points, time, cut, (float) width / height, zeroToOne);
        if (withRays && canTrace() && prepareRays(still, tracing ? Long.MAX_VALUE / 2 : StillParts.PLAYING) && rays != null) {
            GpuTextureView image = trace(width, height, viewProjection, still, moving);
            tracing = image != null;
            if (image != null) {
                closeMirrors();
                return image;
            }
        }
        if (!withRays && (rays != null || comingRays != null)) {
            // Its images take hundreds of megabytes.
            closeRays();
        }
        if (target == null) target = new TextureTarget("Blockgine scene", width, height, GpuFormat.RGBA8_UNORM, GpuFormat.D32_FLOAT);
        else if (target.width != width || target.height != height) target.resize(width, height);
        CommandEncoder encoder = device.createCommandEncoder();
        List<Draw> movingDraws = stream(moving);
        // Textures are uploaded before any pass begins.
        parts.clear();
        eye.set(camera);
        for (Uploaded part : still) {
            for (Draw draw : part.draws) {
                textures(part.queue, draw);
                if (draw.levels != null) draw.level = draw.levels.detail().seen(eye);
            }
            parts.add(part.draws);
        }
        for (Draw draw : movingDraws) textures(moving, draw);
        // Particles throw no shadow: it would be the one of a whole square. Neither do liquids.
        List<Draw> solid = movingDraws.stream().filter(draw -> !RenderQueue.cut(draw.texture) && !RenderQueue.liquid(draw.texture)).toList();

        RenderPassDescriptor.Builder shadows = RenderPassDescriptor.builder(() -> "Blockgine shadows", RenderPassLayouts.DEPTH_ONLY);
        shadows.withAttachment(shadowView, 0f);
        try (RenderPass pass = encoder.createRenderPass(shadows.build())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(SHADOW, pass.activeSubpass()));
            pass.setUniform("Scene", uniforms.currentBuffer());
            for (Draw draw : Sight.of(parts, new FrustumIntersection(shadow, false), null, seen)) draw(pass, draw);
            for (Draw draw : solid) draw(pass, draw);
        }
        lamps(encoder, points, zeroToOne, solid);
        if (step >= 0) around(encoder, step, camera, lights, points, time, zeroToOne, solid);
        shining = false;
        Vector3f fog = lights.fogColor;
        Vector4f clear = new Vector4f((float) Math.pow(fog.x, 1 / 2.2), (float) Math.pow(fog.y, 1 / 2.2), (float) Math.pow(fog.z, 1 / 2.2), 1);
        try (RenderPass pass = encoder.createRenderPass(() -> "Blockgine scene", RenderPassLayouts.COLOR_DEPTH, target.getColorTextureView(), Optional.of(clear),
                target.getDepthTextureView(), OptionalDouble.of(0))) {
            scene(pass, MAIN);
            List<Draw> holed = new ArrayList<>();
            Vector3f eye = camera.position();
            for (Draw draw : Sight.of(parts, new FrustumIntersection(viewProjection, false), eye, seen)) {
                shining |= draw.polished;
                if (cut == null || !cuts(cut, eye, draw)) {
                    drawOrWait(pass, draw);
                }
                else if (draw.min.y < cut.ceiling()) holed.add(draw);
            }
            for (Draw draw : solid) {
                shining |= draw.polished;
                drawOrWait(pass, draw);
            }
            drawWaiting(pass, POLISHED, MAPPED);
            if (!holed.isEmpty()) scene(pass, HOLE);
            for (Draw draw : holed) drawOrWait(pass, draw);
            drawWaiting(pass, POLISHED_HOLE, MAPPED_HOLE);
            if (lights.heaven != null && lights.heaven.sheet != null) heaven(pass, HEAVEN, uniforms.currentBuffer());
            if (solid.size() < movingDraws.size()) scene(pass, CUT);
            for (Draw draw : movingDraws) if (RenderQueue.cut(draw.texture)) drawTextured(pass, draw);
            for (Draw draw : movingDraws) {
                if (!RenderQueue.liquid(draw.texture)) continue;
                scene(pass, LIQUID);
                drawTextured(pass, draw);
            }
        }
        if (falls(lights.heaven)) {
            try (RenderPass pass = encoder.createRenderPass(() -> "Blockgine weather", RenderPassLayouts.COLOR_ONLY, target.getColorTextureView(), Optional.empty())) {
                heaven(pass, FALLING, uniforms.currentBuffer());
            }
        }
        if (step >= 0) mirrors.plan.done();
        uniforms.rotate();
        faces.rotate();
        if (!movingDraws.isEmpty()) {
            vertices.rotate();
            indices.rotate();
            if (details != null) details.rotate();
        }
        return target.getColorTextureView();
    }

    private static boolean falls(Heaven heaven) {
        return heaven != null && heaven.sheet != null && heaven.rain + heaven.snow > 0;
    }

    /** What some of the closest lamps see, each one in its place of one picture. The places of the others stay as they were. */
    private void lamps(CommandEncoder encoder, List<LightRig.Point> points, boolean zeroToOne, List<Draw> moving) {
        if (slots.draws == 0) return;
        FrustumIntersection[] views = new FrustumIntersection[6 * slots.draws];
        try (GpuBufferSlice.MappedView map = faces.currentBuffer().map(false, true)) {
            for (int i = 0; i < slots.draws; i++) {
                LightRig.Point p = points.get(slots.draw[i]);
                for (int side = 0; side < 6; side++) {
                    Matrix4f look = new Matrix4f().lookAlong(WAYS[side], up(side)).translate(-p.x(), -p.y(), -p.z());
                    // It ends where the light does for what is left out, and nowhere for the depth, which must be the same while the light flickers.
                    views[i * 6 + side] = new FrustumIntersection(new Matrix4f().setPerspective((float) (2 * Math.atan(SPREAD)), 1, Math.max(p.radius(), NEAR + 0.1f), NEAR, zeroToOne).mul(look), false);
                    new Matrix4f().setPerspective((float) (2 * Math.atan(SPREAD)), 1, Float.POSITIVE_INFINITY, NEAR, zeroToOne).mul(look).get(map.data().position() + (i * 6 + side) * STEP, map.data());
                }
            }
        }
        for (int i = 0; i < slots.draws; i++) {
            LightRig.Point p = points.get(slots.draw[i]);
            if (p.radius() <= NEAR) continue;
            int place = slots.place[slots.draw[i]], x = place / 4 * 3 * SIDE, y = place % 4 * 2 * SIDE;
            RenderPassDescriptor.Builder description = RenderPassDescriptor.builder(() -> "Blockgine lamp shadows", RenderPassLayouts.DEPTH_ONLY);
            description.withAttachment(lampView, 0f);
            try (RenderPass pass = encoder.createRenderPass(description.build(new RenderPass.RenderArea(x, y, SIDE * 3, SIDE * 2)))) {
                pass.setPipeline(RenderSystem.getCompiledPipeline(LAMP, pass.activeSubpass()));
                pass.setUniform("Scene", uniforms.currentBuffer());
                for (int side = 0; side < 6; side++) {
                    pass.setViewport(x + side % 3 * SIDE, y + side / 3 * SIDE, SIDE, SIDE);
                    pass.setUniform("Face", faces.currentBuffer().slice((i * 6 + side) * STEP, 64));
                    FrustumIntersection view = views[i * 6 + side];
                    for (Draw draw : Sight.of(parts, view, null, seen)) draw(pass, draw);
                    for (Draw draw : moving) if (view.testAab(draw.min, draw.max)) draw(pass, draw);
                }
            }
        }
    }

    /** One step of the pictures for what shines. */
    private void around(CommandEncoder encoder, int step, Camera camera, LightRig lights, List<LightRig.Point> points, float time, boolean zeroToOne, List<Draw> moving) {
        if (step >= 6) {
            mirrors.finish(encoder, step);
            return;
        }
        Vector3f middle = mirrors.plan.making;
        facing.setPerspective((float) (2 * Math.atan(SPREAD)), 1, 150, 0.1f, zeroToOne).mul(new Matrix4f().lookAlong(WAYS[step], up(step))).translate(-middle.x, -middle.y, -middle.z);
        write(mirrors.uniforms.currentBuffer(), facing, middle, lights, points, time, null, camera);
        mirrors.side(encoder, step, lights.fogColor, pass -> {
            scene(pass, SEEN, mirrors.uniforms.currentBuffer());
            FrustumIntersection view = new FrustumIntersection(facing, false);
            for (Draw draw : Sight.of(parts, view, middle, seen)) {
                if (draw.images == null) drawTextured(pass, draw);
                else mapped.add(draw);
            }
            for (Draw draw : moving) {
                if (!view.testAab(draw.min, draw.max)) continue;
                if (draw.images == null) drawTextured(pass, draw);
                else mapped.add(draw);
            }
            if (!mapped.isEmpty()) scene(pass, SEEN_MAPPED, mirrors.uniforms.currentBuffer());
            for (Draw draw : mapped) drawTextured(pass, draw);
            mapped.clear();
            if (lights.heaven != null && lights.heaven.sheet != null) heaven(pass, HEAVEN_SIDE, mirrors.uniforms.currentBuffer());
        });
    }

    private static Vector3f up(int side) {
        return side == 2 || side == 3 ? new Vector3f(0, 0, 1) : new Vector3f(0, 1, 0);
    }

    private void closeMirrors() {
        if (mirrors != null) mirrors.close();
        mirrors = null;
        shining = false;
    }

    private void scene(RenderPass pass, RenderPipeline pipeline) {
        scene(pass, pipeline, uniforms.currentBuffer());
        if (pipeline == POLISHED || pipeline == POLISHED_HOLE || pipeline == MAPPED || pipeline == MAPPED_HOLE) pass.setUniform("Around", mirrors == null ? images.get(RenderQueue.PLAIN).view : mirrors.view(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
    }

    private void scene(RenderPass pass, RenderPipeline pipeline, GpuBuffer block) {
        pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline, pass.activeSubpass()));
        pass.setUniform("Scene", block);
        pass.setUniform("ShadowMap", shadowView, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
        pass.setUniform("LampShadows", lampView, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
        pass.setUniform("ItemGlint", images.get(GLINTS.get(0)).view, RenderSystem.getSamplerCache().getRepeat(FilterMode.LINEAR));
        pass.setUniform("ArmourGlint", images.get(GLINTS.get(1)).view, RenderSystem.getSamplerCache().getRepeat(FilterMode.LINEAR));
        bindSky(pass);
    }

    private void texture(RenderQueue queue, String key) {
        if (!images.containsKey(key)) image(key, () -> queue.texture(key).bytes());
    }

    private void textures(RenderQueue queue, Draw draw) {
        texture(queue, draw.texture);
        if (draw.images == null) return;
        for (int i = 1; i < 4; i++) if (draw.images[i] != null) texture(queue, draw.images[i]);
    }

    private void bind(RenderPass pass, String name, String key) {
        pass.setUniform(name, images.get(key).view, RenderQueue.crisp(key) ? RenderSystem.getSamplerCache().getRepeat(FilterMode.NEAREST) : smooth);
    }

    /** Those that need another shader wait for the rest, so that it changes only once. */
    private void drawOrWait(RenderPass pass, Draw draw) {
        if (draw.images != null) mapped.add(draw);
        else if (draw.polished && mirrors != null) polished.add(draw);
        else drawTextured(pass, draw);
    }

    private void drawWaiting(RenderPass pass, RenderPipeline shines, RenderPipeline maps) {
        if (!polished.isEmpty()) scene(pass, shines);
        for (Draw draw : polished) drawTextured(pass, draw);
        polished.clear();
        if (!mapped.isEmpty()) scene(pass, maps);
        for (Draw draw : mapped) drawTextured(pass, draw);
        mapped.clear();
    }

    private void drawTextured(RenderPass pass, Draw draw) {
        bind(pass, "Sampler0", draw.texture);
        if (draw.images != null) {
            // Vertices without a tangent, without the marks of the image, or without light, make nothing of the white one.
            bind(pass, "NormalMap", draw.images[1] == null ? RenderQueue.PLAIN : draw.images[1]);
            bind(pass, "SurfaceMap", draw.images[2] == null ? RenderQueue.PLAIN : draw.images[2]);
            bind(pass, "LightMap", draw.images[3] == null ? RenderQueue.PLAIN : draw.images[3]);
            pass.setVertexBuffer(1, draw.details);
        }
        draw(pass, draw);
    }

    private static void draw(RenderPass pass, Draw draw) {
        pass.setVertexBuffer(0, draw.vertices);
        pass.setIndexBuffer(draw.indices, IndexType.INT);
        int from = draw.level == 0 ? draw.firstIndex : draw.levels.end(draw.level - 1), count = draw.level == 0 ? draw.indexCount : draw.levels.end(draw.level) - from;
        if (count == 0) return;
        sent += count / 3;
        pass.drawIndexed(count, 1, from, draw.vertexOffset, 0);
    }

    /** The triangles since the last call. */
    static long sent() {
        long all = sent;
        sent = 0;
        return all;
    }

    private Matrix4f writeUniforms(Camera camera, LightRig lights, List<LightRig.Point> points, float time, Cutaway cut, float aspect, boolean zeroToOne) {
        // Minecraft keeps depth reversed, so near and far trade places.
        Matrix4f viewProjection = new Matrix4f().setPerspective(camera.fov, aspect, camera.far, camera.near, zeroToOne).mul(camera.view(time));
        Vector3f sun = lights.sunDirection;
        Matrix4f lightView = new Matrix4f().lookAlong(sun, new Vector3f(0, 1, 0));
        Vector3f centre = lightView.transformPosition(new Vector3f(camera.target));
        // Whole texels only: otherwise the edges of the shadows crawl when the camera moves.
        float texel = SHADOW_REACH * 2 / SHADOW_SIZE;
        centre.x = (float) Math.floor(centre.x / texel) * texel;
        centre.y = (float) Math.floor(centre.y / texel) * texel;
        shadow.setOrtho(centre.x - SHADOW_REACH, centre.x + SHADOW_REACH, centre.y - SHADOW_REACH, centre.y + SHADOW_REACH,
                -centre.z + 45, -centre.z - 45, zeroToOne).mul(lightView);
        write(uniforms.currentBuffer(), viewProjection, camera.position(), lights, points, time, cut, camera);
        return viewProjection;
    }

    /** What scene.glsl says of the sky: nothing but 0 without one. */
    private void sky(Std140Builder out, LightRig lights, Camera camera) {
        Heaven heaven = lights.heaven;
        if (heaven == null) {
            for (int i = 0; i < 8; i++) out.putVec4(0, 0, 0, 0);
            return;
        }
        boolean seen = heaven.sheet != null;
        float blows = heaven.still ? 0 : 0.11f * heaven.gusts(), flatly = camera.distance * (float) Math.cos(camera.pitch);
        out.putVec4(heaven.zenith.x, heaven.zenith.y, heaven.zenith.z, seen ? 1 - heaven.sunk : 0).putVec4(heaven.sun.x, heaven.sun.y, heaven.sun.z, heaven.stars)
                .putVec4(heaven.moon.x, heaven.moon.y, heaven.moon.z, heaven.face());
        // They stand around the middle of what is seen, however far the camera is.
        if (seen) out.putVec4(heaven.rain * (1 - heaven.sunk), heaven.snow * (1 - heaven.sunk), pace.sheets(), Math.max(0, flatly - pace.sheets() * Heaven.SPACING * 0.6f));
        else out.putVec4(0, 0, 0, 0);
        out.putVec4(heaven.windX * blows, heaven.windZ * blows, heaven.waves, (float) heaven.drift)
                .putVec4(seen && heaven.clouds ? 1 : 0, Heaven.CLOUDS, heaven.cover, seen && heaven.clouds && pace.shadows() ? 0.35f * (1 - heaven.cover) : 0);
        if (heaven.roofs == null) out.putVec4(0, 0, 0, 0);
        else out.putVec4(heaven.roofs.x, heaven.roofs.z, heaven.roofs.size, heaven.roofs.size);
        out.putVec4(heaven.falls, heaven.glow, heaven.shine, 0);
    }

    /** The block of scene.glsl for somebody who looks from there. */
    private void write(GpuBuffer to, Matrix4f viewProjection, Vector3f eye, LightRig lights, List<LightRig.Point> points, float time, Cutaway cut, Camera camera) {
        Vector3f sun = lights.sunDirection;
        try (GpuBufferSlice.MappedView map = to.map(false, true)) {
            Std140Builder out = Std140Builder.intoBuffer(map.data()).putMat4f(viewProjection).putMat4f(shadow).putVec4(eye.x, eye.y, eye.z, time)
                    .putVec4(sun.x, sun.y, sun.z, 0).putVec4(new Vector4f(lights.sunColor, 0)).putVec4(new Vector4f(lights.skyColor, 0))
                    .putVec4(new Vector4f(lights.groundColor, 0)).putVec4(new Vector4f(lights.fogColor, 0))
                    .putVec4(lights.fogStart, lights.fogEnd, points.size(), 1f / SHADOW_SIZE);
            for (int i = 0; i < LightRig.MAX_POINTS; i++) {
                if (i < points.size()) out.putVec4(points.get(i).x(), points.get(i).y(), points.get(i).z(), points.get(i).radius());
                else out.putVec4(0, 0, 0, 1);
            }
            for (int i = 0; i < LightRig.MAX_POINTS; i++) {
                if (i < points.size()) out.putVec4(points.get(i).red(), points.get(i).green(), points.get(i).blue(), i < slots.many && slots.shown[i] > 0 && points.get(i).radius() > NEAR + 0.1f ? slots.place[i] * 2 + slots.shown[i] : 0);
                else out.putVec4(0, 0, 0, 0);
            }
            if (cut == null) out.putVec4(0, 0, 0, 0).putVec4(1e9f, 0, 0, 0);
            else out.putVec4(cut.hero().x, cut.hero().y, cut.hero().z, cut.radius()).putVec4(Math.min(cut.ceiling(), 1e9f), 0, 0, 0);
            out.putVec4(glint);
            if (mirrors == null) out.putVec4(0, 0, 0, 0).putVec4(0, 0, 0, 0).putVec4(0, 0, 0, 0);
            else out.putVec4(new Vector4f(mirrors.plan.from, mirrors.plan.fromWeight)).putVec4(new Vector4f(mirrors.plan.to, mirrors.plan.toWeight)).putVec4(mirrors.plan.blend(), mirrors.plan.half, 0, 0);
            sky(out, lights, camera);
        }
    }

    @Override
    public void close() {
        for (Image image : images.values()) {
            image.view.close();
            image.texture.close();
        }
        images.clear();
        frame();
        for (CompletableFuture<NativeImage[]> each : decoding.values()) each.thenAccept(levels -> {
            for (NativeImage level : levels) level.close();
        });
        decoding.clear();
        smooth.close();
        shadowView.close();
        shadowTexture.close();
        lampView.close();
        lampTexture.close();
        faces.close();
        uniforms.close();
        if (vertices != null) vertices.close();
        if (indices != null) indices.close();
        if (details != null) details.close();
        if (target != null) target.destroyBuffers();
        closeMirrors();
        closeRays();
    }
}
