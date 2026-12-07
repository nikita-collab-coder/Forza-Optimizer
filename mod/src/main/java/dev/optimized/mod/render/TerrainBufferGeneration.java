package dev.optimized.mod.render;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Counts every change of the terrain GPU buffer allocations (uploads, frees, buffer close). Chunk draw data derived
 * from allocations stays valid exactly as long as this counter does not change: allocations themselves are immutable
 * (fixed heap and offset), and they only change through the hooked {@code UberGpuBuffer} methods.
 */
public final class TerrainBufferGeneration {
    private static final AtomicLong GENERATION = new AtomicLong();
    /**
     * Changes only when a terrain buffer is closed (all its allocations dropped at once). Between two such events an
     * allocation of a mesh only changes through that mesh's own upload or free, which invalidate its cached slices
     * directly ({@code SectionSliceCache#optimized$invalidateSlices}).
     */
    private static final AtomicLong EPOCH = new AtomicLong();

    private TerrainBufferGeneration() {
    }

    public static long current() {
        return GENERATION.get();
    }

    public static void bump() {
        GENERATION.incrementAndGet();
    }

    public static long epoch() {
        return EPOCH.get();
    }

    public static void bumpEpoch() {
        EPOCH.incrementAndGet();
    }
}
