package dev.optimized.mod.mixin.client;

import dev.optimized.mod.render.DebugTimings;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Debug timers for feature preparation: building entity/block-entity/text geometry (see {@link DebugTimings}). */
@Mixin(FeatureRenderDispatcher.class)
abstract class DebugTimingFeatureMixin {
    @Inject(method = "prepareFrame", at = @At("HEAD"))
    private void optimized$timePrepareStart(CallbackInfoReturnable<?> cir) {
        if (DebugTimings.ENABLED) {
            DebugTimings.begin(DebugTimings.Phase.PREPARE_FEATURES);
        }
    }

    @Inject(method = "prepareFrame", at = @At("RETURN"))
    private void optimized$timePrepareEnd(CallbackInfoReturnable<?> cir) {
        if (DebugTimings.ENABLED) {
            DebugTimings.end(DebugTimings.Phase.PREPARE_FEATURES);
        }
    }
}
