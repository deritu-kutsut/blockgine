package dev.deritu.blockgine.fabric.mixin;

import com.mojang.blaze3d.pipeline.PipelineCache;
import dev.deritu.blockgine.fabric.SceneRenderer;
import java.util.stream.Stream;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Minecraft compiles the pipelines of the engine together with its own while it loads. Not essential: without it they are compiled when they are first used. */
@Mixin(RenderPipelines.class)
public abstract class RenderPipelinesMixin {
    @Inject(method = "staticPipelinesToPrecompile", at = @At("RETURN"), cancellable = true, require = 0)
    private static void blockgine$precompile(CallbackInfoReturnable<Stream<PipelineCache.Key>> info) {
        info.setReturnValue(Stream.concat(info.getReturnValue(), SceneRenderer.pipelines()));
    }
}
