package dev.optimized.mod.mixin.client;

import net.minecraft.client.PreferredGraphicsApi;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * The game always starts with Vulkan (the graphics API option is hidden, see {@link VideoSettingsScreenVulkanMixin}).
 * In 26.3 the "Default" choice tries OpenGL first, and after a crash during startup the game itself switches the
 * option from Vulkan to Default. If no Vulkan device can be created (old graphics card or driver), the game still falls
 * back to OpenGL on its own, as it does for the Vulkan choice, so the game keeps starting everywhere.
 */
@Mixin(Minecraft.class)
abstract class MinecraftVulkanMixin {
    @ModifyVariable(method = "<init>", at = @At("STORE"), name = "preferredGraphicsBackend")
    private PreferredGraphicsApi optimized$alwaysVulkan(PreferredGraphicsApi chosen) {
        return PreferredGraphicsApi.VULKAN;
    }
}
