package dev.optimized.mod.access;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Implemented on {@code Level} by a mixin (feature {@code redstone}): block reads that keep the last chunk during a
 * query bracketed by {@link #optimized$beginQuery()} / {@link #optimized$endQuery()}. Same result as
 * {@code getBlockState}.
 */
public interface ChunkCachedReader {
    void optimized$beginQuery();

    void optimized$endQuery();

    BlockState optimized$cachedState(BlockPos pos);
}
