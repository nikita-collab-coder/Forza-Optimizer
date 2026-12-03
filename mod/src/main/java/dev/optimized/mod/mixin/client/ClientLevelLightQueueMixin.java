package dev.optimized.mod.mixin.client;

import dev.optimized.mod.config.Feature;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Deque;

/**
 * Feature {@code fast_chunk_loading}: received light data is applied within a time budget per frame, not only a
 * fixed count.
 *
 * <p>Every chunk the client receives queues its light data, and a section is only built once the eight chunks around
 * it are lit. Vanilla applies {@code max(10, queued / 10)} entries per frame (all of them from 1000 on), so a burst of
 * a few hundred chunks after a teleport is lit over dozens of frames — the slower the frame rate, the longer the
 * world stays invisible although it is already there. After vanilla's own share, more entries are applied while the
 * frame has spent less than {@value #BUDGET_NANOS} ns on them; the order is unchanged.
 */
@Mixin(ClientLevel.class)
abstract class ClientLevelLightQueueMixin {
    @Unique
    private static final long BUDGET_NANOS = 2_000_000L;

    @Shadow
    @Final
    private Deque<Runnable> lightUpdateQueue;

    @Unique
    private long optimized$lightPollStart;

    @Inject(method = "pollLightUpdates", at = @At("HEAD"))
    private void optimized$startLightBudget(CallbackInfo ci) {
        this.optimized$lightPollStart = System.nanoTime();
    }

    @Inject(method = "pollLightUpdates", at = @At("RETURN"))
    private void optimized$useLightBudget(CallbackInfo ci) {
        if (!Feature.FAST_CHUNK_LOADING.enabled()) {
            return;
        }
        while (System.nanoTime() - this.optimized$lightPollStart < BUDGET_NANOS) {
            Runnable update = this.lightUpdateQueue.poll();
            if (update == null) {
                return;
            }
            update.run();
        }
    }
}
