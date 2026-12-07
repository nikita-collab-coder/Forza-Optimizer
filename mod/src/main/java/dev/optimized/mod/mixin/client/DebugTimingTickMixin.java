package dev.optimized.mod.mixin.client;

import dev.optimized.mod.render.DebugTimings;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Debug timers for packet handling and client ticks on the render thread (see {@link DebugTimings}). */
@Mixin(Minecraft.class)
abstract class DebugTimingTickMixin {
    @Inject(method = "runTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/PacketProcessor;processQueuedPackets()V"))
    private void optimized$timePacketsStart(CallbackInfo ci) {
        if (DebugTimings.ENABLED) {
            DebugTimings.begin(DebugTimings.Phase.PACKETS);
        }
    }

    @Inject(method = "runTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/PacketProcessor;processQueuedPackets()V", shift = At.Shift.AFTER))
    private void optimized$timePacketsEnd(CallbackInfo ci) {
        if (DebugTimings.ENABLED) {
            DebugTimings.end(DebugTimings.Phase.PACKETS);
        }
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void optimized$timeTickStart(CallbackInfo ci) {
        if (DebugTimings.ENABLED) {
            DebugTimings.begin(DebugTimings.Phase.CLIENT_TICK);
        }
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void optimized$timeTickEnd(CallbackInfo ci) {
        if (DebugTimings.ENABLED) {
            DebugTimings.end(DebugTimings.Phase.CLIENT_TICK);
        }
    }
}
