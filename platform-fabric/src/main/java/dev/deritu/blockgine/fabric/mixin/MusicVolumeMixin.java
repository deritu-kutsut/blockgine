package dev.deritu.blockgine.fabric.mixin;

import dev.deritu.blockgine.fabric.EngineScreen;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The music of a screen is always as loud as its slider says. The engine has a volume of its own too. Not essential: without it only the slider counts. */
@Mixin(Minecraft.class)
public abstract class MusicVolumeMixin {
    @Inject(method = "getMusicVolume", at = @At("HEAD"), cancellable = true, require = 0)
    private void blockgine$volume(CallbackInfoReturnable<Float> info) {
        if (((Minecraft) (Object) this).gui.screen() instanceof EngineScreen screen) info.setReturnValue(screen.musicVolume());
    }
}
