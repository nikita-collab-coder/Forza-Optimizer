package dev.optimized.mod.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.optimized.mod.zoom.Zoom;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** Narrows the world's field of view while zooming (the hand and the HUD keep theirs). */
@Mixin(Camera.class)
abstract class CameraZoomMixin {
    @Shadow
    private boolean isPanoramicMode;

    @ModifyReturnValue(method = "calculateFov", at = @At("RETURN"))
    private float optimized$zoom(float fov) {
        return this.isPanoramicMode ? fov : Zoom.apply(fov);
    }
}
