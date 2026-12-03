package dev.optimized.mod.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.blaze3d.platform.FramerateLimitTracker;
import dev.optimized.mod.config.Feature;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Feature {@code background_fps} (idea from Dynamic FPS): vanilla already slows down a minimized or AFK game; this also
 * caps the frame rate at {@value #BACKGROUND_LIMIT} while the window is open but not focused (another window or
 * monitor in front), so the game stops burning CPU and GPU time nobody looks at.
 */
@Mixin(FramerateLimitTracker.class)
abstract class FramerateLimitTrackerMixin {
    @org.spongepowered.asm.mixin.Unique
    private static final int BACKGROUND_LIMIT = 30;

    @Shadow
    @Final
    private Minecraft minecraft;

    @ModifyReturnValue(method = "getFramerateLimit", at = @At("RETURN"))
    private int optimized$limitInBackground(int limit) {
        if (Feature.BACKGROUND_FPS.enabled() && !this.minecraft.getWindow().isFocused()) {
            return Math.min(limit, BACKGROUND_LIMIT);
        }
        return limit;
    }
}
