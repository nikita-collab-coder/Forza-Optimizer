package dev.optimized.mod.mixin.client;

import dev.optimized.mod.render.DebugTimings;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Debug timer for copying finished section meshes to the GPU (see {@link DebugTimings}). */
@Mixin(SectionRenderDispatcher.class)
abstract class DebugTimingUploadMixin {
    @Inject(method = "uploadTerrainBuffersToGpu", at = @At("HEAD"))
    private void optimized$timeUploadStart(CallbackInfo ci) {
        if (DebugTimings.ENABLED) {
            DebugTimings.begin(DebugTimings.Phase.TERRAIN_UPLOAD);
        }
    }

    @Inject(method = "uploadTerrainBuffersToGpu", at = @At("RETURN"))
    private void optimized$timeUploadEnd(CallbackInfo ci) {
        if (DebugTimings.ENABLED) {
            DebugTimings.end(DebugTimings.Phase.TERRAIN_UPLOAD);
        }
    }
}
