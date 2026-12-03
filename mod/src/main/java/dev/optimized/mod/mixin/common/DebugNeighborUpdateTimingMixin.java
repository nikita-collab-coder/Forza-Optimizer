package dev.optimized.mod.mixin.common;

import dev.optimized.mod.server.ServerTimings;
import net.minecraft.world.level.redstone.CollectingNeighborUpdater;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Debug timer for queued neighbour updates (redstone and other block updates); no-op unless the debug property is set. */
@Mixin(CollectingNeighborUpdater.class)
abstract class DebugNeighborUpdateTimingMixin {
    @Inject(method = "runUpdates", at = @At("HEAD"))
    private void optimized$updatesStart(CallbackInfo ci) {
        if (ServerTimings.ENABLED && !Thread.currentThread().getName().equals("Render thread")) {
            ServerTimings.begin(ServerTimings.Phase.NEIGHBOR_UPDATES);
        }
    }

    @Inject(method = "runUpdates", at = @At("RETURN"))
    private void optimized$updatesEnd(CallbackInfo ci) {
        if (ServerTimings.ENABLED && !Thread.currentThread().getName().equals("Render thread")) {
            ServerTimings.end(ServerTimings.Phase.NEIGHBOR_UPDATES);
        }
    }
}
