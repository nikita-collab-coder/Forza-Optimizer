package dev.optimized.mod.mixin.client;

import dev.optimized.mod.render.DebugTimings;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Debug timers for level extraction (see {@link DebugTimings}); no-ops unless the debug property is set. */
@Mixin(LevelExtractor.class)
abstract class DebugTimingMixin {
    @Inject(method = "extract", at = @At("HEAD"))
    private void optimized$timeExtractStart(CallbackInfo ci) {
        if (DebugTimings.ENABLED) {
            DebugTimings.begin(DebugTimings.Phase.EXTRACT);
        }
    }

    @Inject(method = "extract", at = @At("RETURN"))
    private void optimized$timeExtractEnd(CallbackInfo ci) {
        if (DebugTimings.ENABLED) {
            DebugTimings.end(DebugTimings.Phase.EXTRACT);
            DebugTimings.frame();
        }
    }
}
