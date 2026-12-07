package dev.optimized.mod.mixin.client;

import dev.optimized.mod.render.DebugTimings;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Debug timer for the client's light updates of each frame (see {@link DebugTimings}). */
@Mixin(ClientLevel.class)
abstract class DebugTimingLightMixin {
    @Inject(method = "update", at = @At("HEAD"))
    private void optimized$timeLightStart(CallbackInfo ci) {
        if (DebugTimings.ENABLED) {
            DebugTimings.begin(DebugTimings.Phase.LIGHT);
        }
    }

    @Inject(method = "pollLightUpdates", at = @At("HEAD"))
    private void optimized$timeLightQueueStart(CallbackInfo ci) {
        if (DebugTimings.ENABLED) {
            DebugTimings.begin(DebugTimings.Phase.LIGHT_QUEUE);
        }
    }

    @Inject(method = "pollLightUpdates", at = @At("RETURN"))
    private void optimized$timeLightQueueEnd(CallbackInfo ci) {
        if (DebugTimings.ENABLED) {
            DebugTimings.end(DebugTimings.Phase.LIGHT_QUEUE);
        }
    }

    @Inject(method = "update", at = @At("RETURN"))
    private void optimized$timeLightEnd(CallbackInfo ci) {
        if (DebugTimings.ENABLED) {
            DebugTimings.end(DebugTimings.Phase.LIGHT);
        }
    }
}
