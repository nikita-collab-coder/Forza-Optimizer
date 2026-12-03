package dev.optimized.mod.mixin.common;

import dev.optimized.mod.server.ServerTimings;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Debug timer for mob AI (goals, brains, navigation, sensing); no-op unless the debug property is set. */
@Mixin(Mob.class)
abstract class DebugMobAiTimingMixin {
    @Inject(method = "serverAiStep", at = @At("HEAD"))
    private void optimized$aiStart(CallbackInfo ci) {
        if (ServerTimings.ENABLED) {
            ServerTimings.begin(ServerTimings.Phase.MOB_AI);
        }
    }

    @Inject(method = "serverAiStep", at = @At("RETURN"))
    private void optimized$aiEnd(CallbackInfo ci) {
        if (ServerTimings.ENABLED) {
            ServerTimings.end(ServerTimings.Phase.MOB_AI);
        }
    }
}
