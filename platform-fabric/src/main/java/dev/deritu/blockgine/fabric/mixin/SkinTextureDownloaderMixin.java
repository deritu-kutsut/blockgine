package dev.deritu.blockgine.fabric.mixin;

import dev.deritu.blockgine.fabric.MinecraftSource;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.renderer.texture.SkinTextureDownloader;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A texture cannot be read back, but its file stays on the disk. Not essential: without it the hero gets a skin of those that come with Minecraft. */
@Mixin(SkinTextureDownloader.class)
public abstract class SkinTextureDownloaderMixin {
    @Inject(method = "downloadAndRegisterSkin", at = @At("HEAD"), require = 0)
    private void blockgine$remember(Identifier texture, Path file, String url, boolean skin, CallbackInfoReturnable<CompletableFuture<ClientAsset.Texture>> info) {
        // Capes and wings come this way too.
        if (skin) MinecraftSource.remember(texture, file);
    }
}
