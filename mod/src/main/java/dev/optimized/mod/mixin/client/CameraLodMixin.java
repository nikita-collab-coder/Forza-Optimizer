package dev.optimized.mod.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.optimized.mod.config.Feature;
import dev.optimized.mod.config.OptimizedConfig;
import net.minecraft.client.Camera;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Feature {@code lod}: moves the far clipping plane out so that the distant terrain is not clipped. The game puts it
 * at four times the render distance; with LOD it is at least 1.5 times the LOD distance (corners and height).
 */
@Mixin(Camera.class)
abstract class CameraLodMixin {
    @ModifyExpressionValue(method = "update", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Options;getEffectiveRenderDistance()I"))
    private int optimized$lodFarPlane(int renderDistance) {
        return Feature.LOD.enabled() ? Math.max(renderDistance, OptimizedConfig.lodDistance() * 3 / 8) : renderDistance;
    }
}
