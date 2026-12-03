package dev.optimized.mod.mixin.client;

import dev.optimized.mod.config.Feature;
import dev.optimized.mod.config.OptimizedConfig;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Feature {@code lod}: the render distance fog (terrain fading into the sky colour at the edge of the world) moves out
 * to the LOD distance, so the real chunks no longer fade at the render distance and the distant terrain fades at its
 * own edge instead.
 */
@Mixin(FogRenderer.class)
abstract class FogRendererLodMixin {
    @ModifyVariable(method = "setupFog", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private int optimized$lodFogDistance(int renderDistanceInChunks) {
        return Feature.LOD.enabled() ? Math.max(renderDistanceInChunks, OptimizedConfig.lodDistance()) : renderDistanceInChunks;
    }
}
