package dev.optimized.mod.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.renderpearl.backend.vulkan.VulkanConst;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Feature {@code nvidium} (restart): vertex and indirect-command buffers may also be read as storage buffers, which
 * is how the mesh shaders fetch chunk vertices and draw commands.
 */
@Mixin(VulkanConst.class)
abstract class VulkanConstMixin {
    @ModifyReturnValue(method = "bufferUsageToVk", at = @At("RETURN"))
    private static int optimized$allowStorage(int vkUsage, int usage) {
        boolean vertexOrIndirect = (usage & (32 | 512)) != 0; // USAGE_VERTEX | USAGE_INDIRECT_PARAMETERS
        return vertexOrIndirect ? vkUsage | 0x20 : vkUsage;  // VK_BUFFER_USAGE_STORAGE_BUFFER_BIT
    }
}
