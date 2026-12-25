package dev.deritu.blockgine.fabric.mixin;

import com.mojang.blaze3d.pipeline.GlslCompiler;
import dev.deritu.blockgine.fabric.NativeStack;
import java.nio.ByteBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Minecraft compiles its shaders while it loads, in many threads. Not essential: without it the game works as it does alone. */
@Mixin(GlslCompiler.class)
public abstract class GlslCompilerMixin {
    @Inject(method = "compileToSpv", at = @At("HEAD"), require = 0)
    private void blockgine$growStack(CallbackInfoReturnable<ByteBuffer> info) {
        NativeStack.grow();
    }
}
