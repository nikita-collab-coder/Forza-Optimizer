package dev.optimized.mod.mixin.common;

import dev.optimized.mod.server.ServerTimings;
import net.minecraft.world.level.ServerExplosion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Debug timer for explosions; no-op unless the debug property is set. */
@Mixin(ServerExplosion.class)
abstract class DebugExplosionTimingMixin {
    @Inject(method = "explode", at = @At("HEAD"))
    private void optimized$explodeStart(CallbackInfoReturnable<Integer> cir) {
        if (ServerTimings.ENABLED) {
            ServerTimings.begin(ServerTimings.Phase.EXPLOSIONS);
        }
    }

    @Inject(method = "explode", at = @At("RETURN"))
    private void optimized$explodeEnd(CallbackInfoReturnable<Integer> cir) {
        if (ServerTimings.ENABLED) {
            ServerTimings.end(ServerTimings.Phase.EXPLOSIONS);
        }
    }
}
