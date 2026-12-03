package dev.optimized.mod.mixin.client;

import com.mojang.renderpearl.backend.vulkan.VulkanRenderPass;
import com.mojang.renderpearl.backend.vulkan.VulkanRenderPipeline;
import org.jspecify.annotations.Nullable;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(VulkanRenderPass.class)
public interface VulkanRenderPassAccessor {
    @Accessor("commandBuffer")
    VkCommandBuffer optimized$commandBuffer();

    @Accessor("pipeline")
    @Nullable VulkanRenderPipeline optimized$pipeline();

    @Accessor("hasDepth")
    boolean optimized$hasDepth();

    @Accessor("anyDescriptorDirty")
    void optimized$setAnyDescriptorDirty(boolean dirty);
}
