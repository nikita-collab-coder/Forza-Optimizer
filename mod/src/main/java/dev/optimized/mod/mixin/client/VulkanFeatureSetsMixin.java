package dev.optimized.mod.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.renderpearl.backend.vulkan.VulkanFeatureSets;
import com.mojang.renderpearl.backend.vulkan.init.FeatureSet;
import dev.optimized.mod.nvidium.NvidiumSupport;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Set;

/** Feature {@code nvidium} (restart): asks the Vulkan backend to enable mesh shaders where offered. */
@Mixin(VulkanFeatureSets.class)
abstract class VulkanFeatureSetsMixin {
    @ModifyReturnValue(method = "optionalFeatureSets", at = @At("RETURN"))
    private static Set<FeatureSet> optimized$addMeshShaders(Set<FeatureSet> sets) {
        sets.add(NvidiumSupport.featureSet());
        return sets;
    }
}
