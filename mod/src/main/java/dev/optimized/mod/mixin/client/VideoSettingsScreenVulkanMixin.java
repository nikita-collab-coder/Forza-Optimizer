package dev.optimized.mod.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.options.VideoSettingsScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Arrays;

/** Hides the graphics API option: the game always uses Vulkan (see {@link MinecraftVulkanMixin}). */
@Mixin(VideoSettingsScreen.class)
abstract class VideoSettingsScreenVulkanMixin {
    @ModifyReturnValue(method = "displayOptions", at = @At("RETURN"))
    private static OptionInstance<?>[] optimized$hideGraphicsApi(OptionInstance<?>[] options, Options gameOptions) {
        OptionInstance<?> graphicsApi = gameOptions.preferredGraphicsBackend();
        return Arrays.stream(options).filter(option -> option != graphicsApi).toArray(OptionInstance[]::new);
    }
}
