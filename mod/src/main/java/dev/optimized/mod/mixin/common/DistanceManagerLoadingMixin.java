package dev.optimized.mod.mixin.common;

import dev.optimized.mod.config.Feature;
import net.minecraft.server.level.DistanceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Feature {@code fast_chunk_loading}: more chunks around players are loaded at the same time.
 *
 * <p>Vanilla lets at most 4 player loading tickets per level be in execution; each is released only when its chunk
 * has gone through every status up to entity ticking, which takes several hops through the server thread. The
 * throughput is therefore 4 chunks per round trip — about 50 chunks per second, whether the chunks are read from
 * disk or generated, and however many cores are idle. The tickets are still handed out nearest first (the
 * dispatcher's priority queue is unchanged); only how many may be in flight grows with the processor count.
 */
@Mixin(DistanceManager.class)
abstract class DistanceManagerLoadingMixin {
    /** {@code -Doptimized.debug.loadingTickets=N}: overrides the limit, to measure other values. */
    private static final int DEBUG_OVERRIDE = Integer.getInteger("optimized.debug.loadingTickets", 0);

    @ModifyArg(method = "<init>", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ThrottlingChunkTaskDispatcher;<init>(Lnet/minecraft/util/thread/TaskScheduler;Ljava/util/concurrent/Executor;I)V"),
            index = 2)
    private int optimized$moreLoadingTickets(int vanilla) {
        if (!Feature.FAST_CHUNK_LOADING.enabled()) {
            return vanilla;
        }
        if (DEBUG_OVERRIDE > 0) {
            return DEBUG_OVERRIDE;
        }
        return Math.max(vanilla, Runtime.getRuntime().availableProcessors() * 4);
    }
}
