package dev.optimized.mod.mixin.common;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.optimized.mod.server.ServerTimings;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * {@code -Doptimized.debug.timing}: logs how long each full save took (the one right after the world loaded, autosaves,
 * {@code /save-all}).
 */
@Mixin(MinecraftServer.class)
abstract class DebugTimingSaveMixin {
    @Unique
    private static final Logger optimized$LOGGER = LoggerFactory.getLogger("Optimized");

    @WrapMethod(method = "saveEverything")
    private boolean optimized$timeSave(boolean silent, boolean flush, boolean force, Operation<Boolean> original) {
        long start = System.nanoTime();
        boolean saved = original.call(silent, flush, force);
        if (ServerTimings.ENABLED) {
            optimized$LOGGER.info("Saved everything in {} ms (flush {})", (System.nanoTime() - start) / 1_000_000L, flush);
        }
        return saved;
    }
}
