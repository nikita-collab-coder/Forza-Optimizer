package dev.optimized.mod.mixin.common;

import dev.optimized.mod.access.PacketBudget;
import net.minecraft.network.PacketProcessor;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import java.util.Queue;

/** The time-limited variant of {@code processQueuedPackets} used by the client (see {@link PacketBudget}). */
@Mixin(PacketProcessor.class)
abstract class PacketProcessorBudgetMixin implements PacketBudget {
    @Shadow
    @Final
    private Queue<?> packetsToBeHandled;

    @Shadow
    private boolean closed;

    @Override
    public void optimized$processQueuedPackets(long deadlineNanos) {
        if (this.closed) {
            return;
        }
        do {
            Object next = this.packetsToBeHandled.poll();
            if (next == null) {
                return;
            }
            ((ListenerAndPacketInvoker) next).optimized$handle();
        } while (System.nanoTime() < deadlineNanos);
    }
}
