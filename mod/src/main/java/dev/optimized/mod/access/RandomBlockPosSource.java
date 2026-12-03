package dev.optimized.mod.access;

import net.minecraft.core.BlockPos;

/** Implemented on {@code Level} by a mixin: allocation-free variant of {@code Level.getBlockRandomPos}. */
public interface RandomBlockPosSource {
    /**
     * Advances the level's random-position generator exactly like {@code getBlockRandomPos(xo, yo, zo, yMask)} and
     * writes the position into {@code out} instead of allocating it.
     */
    void optimized$nextBlockRandomPos(BlockPos.MutableBlockPos out, int xo, int yo, int zo, int yMask);

    /** Current generator state, for verifying the variant against vanilla. */
    int optimized$randomPosState();

    /** Restores a generator state captured with {@link #optimized$randomPosState()} (verification only). */
    void optimized$setRandomPosState(int state);
}
