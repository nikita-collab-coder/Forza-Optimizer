package dev.optimized.mod.access;

/** Implemented on {@code PacketProcessor} by a mixin (feature {@code packet_budget}). */
public interface PacketBudget {
    /**
     * Handles queued packets in order until the queue is empty or {@code deadlineNanos} ({@link System#nanoTime()}) has
     * passed; at least one packet is handled if any is queued. The rest stays queued, in order, for the next frame.
     */
    void optimized$processQueuedPackets(long deadlineNanos);
}
