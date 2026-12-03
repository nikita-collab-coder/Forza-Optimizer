package dev.optimized.mod.render;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Counts every change of the terrain GPU buffer allocations (uploads, frees, buffer close). Chunk draw data derived
 * from allocations stays valid exactly as long as this counter does not change: allocations themselves are immutable
 * (fixed heap and offset), and they only change through the hooked {@code UberGpuBuffer} methods.
 */
public final class TerrainBufferGeneration {
    private static final AtomicLong GENERATION = new AtomicLong();

    private TerrainBufferGeneration() {
    }

    public static long current() {
        return GENERATION.get();
    }

    public static void bump() {
        GENERATION.incrementAndGet();
    }
}
