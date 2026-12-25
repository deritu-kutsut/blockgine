package dev.deritu.blockgine.fabric.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.SkinTextureDownloader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** What Minecraft does to a skin before it is seen. */
@Mixin(SkinTextureDownloader.class)
public interface SkinTextureDownloaderAccessor {
    @Invoker("processLegacySkin")
    static NativeImage blockgine$complete(NativeImage skin, String url) {
        throw new AssertionError();
    }
}
