package dev.deritu.blockgine.fabric;

import com.mojang.blaze3d.pipeline.PipelineCache;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.deritu.blockgine.render.Surroundings;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.client.renderer.MappableRingBuffer;
import net.minecraft.resources.Identifier;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * What polished things show without ray tracing: small pictures of all that is around the place that the camera looks at. They are only there while
 * something that shines is in sight, and take about 8 MB of the graphics card. {@link Surroundings} says what each frame does. Render thread only.
 */
final class Mirrors implements AutoCloseable {
    /** Pixels of a side of the box, and of the largest map, which is the MIRROR of box.glsl. */
    private static final int SIDE = 192, MAP = 384;
    /** The metres of what is not there, and the most that anything counts: the same number as in scene.fsh. */
    private static final float AWAY = 20;
    static final RenderPassLayout SIDES = RenderPassLayout.simple("Blockgine surroundings", GpuFormat.RGBA16_FLOAT, GpuFormat.D32_FLOAT);
    private static final RenderPassLayout MAPS = RenderPassLayout.simple("Blockgine mirrors", GpuFormat.RGBA16_FLOAT);
    private static final RenderPipeline FEWER = pipeline("fewer", BindGroupLayout.builder().withUniform("Sides", UniformType.COMBINED_IMAGE_SAMPLER).build()).withShaderDefine("SHRINK", 4).build(),
            FEWEST = pipeline("fewest", BindGroupLayout.builder().withUniform("Sides", UniformType.COMBINED_IMAGE_SAMPLER).build()).withShaderDefine("SHRINK", 2).build(),
            ROUGH = pipeline("rough", BindGroupLayout.builder().withUniform("Sides", UniformType.COMBINED_IMAGE_SAMPLER).withUniform("FewerSides", UniformType.COMBINED_IMAGE_SAMPLER)
                    .withUniform("FewestSides", UniformType.COMBINED_IMAGE_SAMPLER).build()).build();

    private static RenderPipeline.Builder pipeline(String name, BindGroupLayout images) {
        Identifier shader = Identifier.fromNamespaceAndPath("blockgine", "core/mirror");
        return RenderPipeline.builder().withLocation(Identifier.fromNamespaceAndPath("blockgine", "pipeline/mirror_" + name)).withVertexShader(shader).withFragmentShader(shader)
                .withBindGroupLayout(images).withPrimitiveTopology(PrimitiveTopology.TRIANGLES).withColorTargetState(ColorTargetState.DEFAULT).withCull(false);
    }

    static Stream<PipelineCache.Key> pipelines() {
        return Stream.of(FEWER, FEWEST, ROUGH).map(each -> new PipelineCache.Key(each, MAPS.subpass(0)));
    }

    private record Picture(GpuTexture texture, GpuTextureView view) {
        static Picture of(String name, GpuFormat format, int width, int height) {
            var device = RenderSystem.getDevice();
            GpuTexture texture = device.createTexture("Blockgine " + name, GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_RENDER_ATTACHMENT, format, width, height, 1, 1);
            return new Picture(texture, device.createTextureView(texture));
        }

        void close() {
            view.close();
            texture.close();
        }
    }

    final Surroundings plan;
    /** The block of the scene as each side sees it. */
    final MappableRingBuffer uniforms;
    private final Picture sides = Picture.of("surroundings", GpuFormat.RGBA16_FLOAT, SIDE * 3, SIDE * 2), depth = Picture.of("surroundings depth", GpuFormat.D32_FLOAT, SIDE * 3, SIDE * 2),
            fewer = Picture.of("fewer surroundings", GpuFormat.RGBA16_FLOAT, SIDE * 3 / 4, SIDE * 2 / 4), fewest = Picture.of("fewest surroundings", GpuFormat.RGBA16_FLOAT, SIDE * 3 / 8, SIDE * 2 / 8),
            maps = Picture.of("mirrors", GpuFormat.RGBA16_FLOAT, MAP * 2, MAP * 3 / 2);

    Mirrors(int uniformSize, boolean weak) {
        plan = new Surroundings(weak);
        uniforms = new MappableRingBuffer(() -> "Blockgine surroundings", GpuBuffer.USAGE_MAP_WRITE | GpuBuffer.USAGE_UNIFORM, uniformSize);
    }

    GpuTextureView view() {
        return maps.view;
    }

    /** One of the six sides, with whatever {@code scene} draws. */
    void side(CommandEncoder encoder, int side, Vector3f fog, Consumer<RenderPass> scene) {
        int x = side % 3 * SIDE, y = side / 3 * SIDE;
        RenderPassDescriptor.Builder description = RenderPassDescriptor.builder(() -> "Blockgine surroundings", SIDES);
        description.withAttachment(sides.view, new Vector4f(fog, AWAY));
        description.withAttachment(depth.view, 0f);
        try (RenderPass pass = encoder.createRenderPass(description.build(new RenderPass.RenderArea(x, y, SIDE, SIDE)))) {
            pass.setViewport(x, y, SIDE, SIDE);
            scene.accept(pass);
        }
        uniforms.rotate();
    }

    /** The two steps after the sides. */
    void finish(CommandEncoder encoder, int step) {
        if (step == Surroundings.STEPS - 2) {
            pass(encoder, fewer, FEWER, new RenderPass.RenderArea(fewer.view), sides);
            pass(encoder, fewest, FEWEST, new RenderPass.RenderArea(fewest.view), fewer);
        } else pass(encoder, maps, ROUGH, new RenderPass.RenderArea((1 - plan.half) * MAP, 0, MAP, MAP * 3 / 2), sides, fewer, fewest);
    }

    private static void pass(CommandEncoder encoder, Picture to, RenderPipeline pipeline, RenderPass.RenderArea area, Picture... from) {
        RenderPassDescriptor.Builder description = RenderPassDescriptor.builder(() -> "Blockgine mirrors", MAPS);
        description.withAttachment(to.view);
        try (RenderPass pass = encoder.createRenderPass(description.build(area))) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline, pass.activeSubpass()));
            pass.setViewport(area.x(), area.y(), area.width(), area.height());
            String[] names = {"Sides", "FewerSides", "FewestSides"};
            for (int i = 0; i < from.length; i++) pass.setUniform(names[i], from[i].view, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.draw(3, 1, 0, 0);
        }
    }

    @Override
    public void close() {
        for (Picture each : new Picture[] {sides, depth, fewer, fewest, maps}) each.close();
        uniforms.close();
    }
}
