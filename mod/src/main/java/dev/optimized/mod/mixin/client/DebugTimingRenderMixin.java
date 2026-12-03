package dev.optimized.mod.mixin.client;

import dev.optimized.mod.render.DebugTimings;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Debug timers for the chunk draw list preparation (see {@link DebugTimings}). */
@Mixin(LevelRenderer.class)
abstract class DebugTimingRenderMixin {
    @Inject(method = "prepareChunkRendersIndirect", at = @At("HEAD"))
    private void optimized$timeChunkListsStart(CallbackInfoReturnable<?> cir) {
        if (DebugTimings.ENABLED) {
            DebugTimings.begin(DebugTimings.Phase.CHUNK_LISTS);
        }
    }

    @Inject(method = "prepareChunkRendersIndirect", at = @At("RETURN"))
    private void optimized$timeChunkListsEnd(CallbackInfoReturnable<?> cir) {
        if (DebugTimings.ENABLED) {
            DebugTimings.end(DebugTimings.Phase.CHUNK_LISTS);
        }
    }

    @Inject(method = "submitFeatures", at = @At("HEAD"))
    private void optimized$timeSubmitStart(CallbackInfo ci) {
        if (DebugTimings.ENABLED) {
            DebugTimings.begin(DebugTimings.Phase.SUBMIT);
        }
    }

    @Inject(method = "submitFeatures", at = @At("RETURN"))
    private void optimized$timeSubmitEnd(CallbackInfo ci) {
        if (DebugTimings.ENABLED) {
            DebugTimings.end(DebugTimings.Phase.SUBMIT);
        }
    }
}
