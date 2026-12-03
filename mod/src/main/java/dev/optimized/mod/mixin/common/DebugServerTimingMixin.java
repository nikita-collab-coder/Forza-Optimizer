package dev.optimized.mod.mixin.common;

import dev.optimized.mod.server.ServerTimings;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Debug timers for the server tick (see {@link ServerTimings}); no-ops unless the debug property is set. */
@Mixin(MinecraftServer.class)
abstract class DebugServerTimingMixin {
    @Inject(method = "tickServer", at = @At("HEAD"))
    private void optimized$tickStart(CallbackInfo ci) {
        if (ServerTimings.ENABLED) {
            ServerTimings.begin(ServerTimings.Phase.TICK);
        }
    }

    @Inject(method = "tickServer", at = @At("RETURN"))
    private void optimized$tickEnd(CallbackInfo ci) {
        if (ServerTimings.ENABLED) {
            ServerTimings.end(ServerTimings.Phase.TICK);
            ServerTimings.tick();
        }
    }
}
