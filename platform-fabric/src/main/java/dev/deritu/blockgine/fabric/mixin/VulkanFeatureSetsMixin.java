package dev.deritu.blockgine.fabric.mixin;

import com.mojang.renderpearl.backend.vulkan.VulkanFeatureSets;
import com.mojang.renderpearl.backend.vulkan.init.FeatureSet;
import dev.deritu.blockgine.fabric.RayFeatures;
import java.util.HashSet;
import java.util.Set;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Asks for ray tracing when Minecraft opens the graphics card. It is optional: cards without it start as always. */
@Mixin(VulkanFeatureSets.class)
public abstract class VulkanFeatureSetsMixin {
    @Inject(method = "optionalFeatureSets", at = @At("RETURN"), cancellable = true)
    private static void blockgine$rays(CallbackInfoReturnable<Set<FeatureSet>> info) {
        Set<FeatureSet> sets = new HashSet<>(info.getReturnValue());
        sets.add(RayFeatures.SET);
        info.setReturnValue(sets);
    }
}
