package dev.optimized.mod.mixin.common;

import dev.optimized.mod.server.ServerTimings;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Debug timings ({@code -Doptimized.debug.timing=true}): how long stopping the server takes (finishing pending chunk
 * work, saving every chunk and closing the levels) — what a player waits for after "Save and Quit".
 */
@Mixin(MinecraftServer.class)
abstract class DebugTimingStopMixin {
    @Unique
    private static final Logger optimized$LOGGER = LoggerFactory.getLogger("Optimized");

    @Unique
    private long optimized$stopStart;

    @Inject(method = "stopServer", at = @At("HEAD"))
    private void optimized$stopStart(CallbackInfo ci) {
        this.optimized$stopStart = System.nanoTime();
    }

    @Inject(method = "stopServer", at = @At("RETURN"))
    private void optimized$stopEnd(CallbackInfo ci) {
        if (ServerTimings.ENABLED) {
            optimized$LOGGER.info("Server stopped in {} ms", (System.nanoTime() - this.optimized$stopStart) / 1_000_000L);
        }
    }
}
