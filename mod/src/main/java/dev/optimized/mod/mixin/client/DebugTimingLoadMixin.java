package dev.optimized.mod.mixin.client;

import dev.optimized.mod.render.DebugTimings;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.management.ManagementFactory;

/** Debug timings ({@code -Doptimized.debug.timing=true}): logs how long the game took to load, from the JVM start. */
@Mixin(Minecraft.class)
abstract class DebugTimingLoadMixin {
    @Unique
    private static final Logger optimized$LOGGER = LoggerFactory.getLogger("Optimized");

    @Inject(method = "onGameLoadFinished", at = @At("HEAD"))
    private void optimized$logLoadTime(CallbackInfo ci) {
        if (DebugTimings.ENABLED) {
            optimized$LOGGER.info("Game load finished {} ms after the JVM started", ManagementFactory.getRuntimeMXBean().getUptime());
        }
    }
}
