package dev.optimized.mod.mixin.client;

import com.mojang.blaze3d.vertex.UberGpuBuffer;
import dev.optimized.mod.access.SectionSliceCache;
import dev.optimized.mod.render.TerrainBufferGeneration;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Bumps {@link TerrainBufferGeneration} whenever allocations of a terrain uber buffer can change: an upload that has
 * staged data, a freed allocation, or the buffer being closed. {@code uploadStagedAllocations} runs every frame, so it
 * only counts when something is staged.
 */
@Mixin(UberGpuBuffer.class)
abstract class UberGpuBufferMixin {
    @Shadow
    @Final
    private Object2ObjectOpenHashMap<Object, ?> stagedAllocations;

    @Inject(method = "uploadStagedAllocations", at = @At("HEAD"))
    private void optimized$onUpload(CallbackInfoReturnable<Boolean> cir) {
        if (!this.stagedAllocations.isEmpty()) {
            TerrainBufferGeneration.bump();
        }
    }

    /**
     * Every allocation change of a key passes here: frees, and uploads too (each staged key is freed before its new
     * allocation is made). So the key's cached slices are dropped here.
     */
    @Inject(method = "freeAllocation", at = @At("HEAD"))
    private void optimized$onFree(Object allocationKey, CallbackInfo ci) {
        TerrainBufferGeneration.bump();
        if (allocationKey instanceof SectionSliceCache cache) {
            cache.optimized$invalidateSlices();
        }
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void optimized$onClose(CallbackInfo ci) {
        TerrainBufferGeneration.bump();
        TerrainBufferGeneration.bumpEpoch();
    }
}
