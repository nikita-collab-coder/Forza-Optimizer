package dev.optimized.mod.mixin.common;

import dev.optimized.mod.access.ChunkCachedReader;
import dev.optimized.mod.config.Feature;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.SignalGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * Feature {@code redstone}: the redstone signal queries every redstone component makes ({@code getSignal},
 * {@code getDirectSignalTo}, {@code getBestNeighborSignal}, {@code hasNeighborSignal}) with the same logic and order
 * as {@code SignalGetter}'s defaults, but block states are read through the chunk directly, keeping the last chunk for
 * the duration of one query instead of going through the chunk cache for each of up to 42 positions. Results are
 * identical; a query that reaches into another chunk loads it the same way {@code getBlockState} would.
 */
@Mixin(Level.class)
abstract class LevelSignalMixin implements SignalGetter, ChunkCachedReader {
    @Unique
    private static final Direction[] OPTIMIZED$DIRECTIONS = Direction.values();

    @Unique
    private int optimized$queryDepth;
    @Unique
    private int optimized$chunkX;
    @Unique
    private int optimized$chunkZ;
    @Unique
    private @Nullable LevelChunk optimized$chunk;

    @Unique
    private BlockState optimized$state(BlockPos pos) {
        Level self = (Level) (Object) this;
        if (!self.isInValidBounds(pos)) {
            return Blocks.VOID_AIR.defaultBlockState();
        }
        int chunkX = pos.getX() >> 4;
        int chunkZ = pos.getZ() >> 4;
        LevelChunk chunk = this.optimized$chunk;
        if (chunk == null || chunkX != this.optimized$chunkX || chunkZ != this.optimized$chunkZ) {
            chunk = self.getChunk(chunkX, chunkZ);
            this.optimized$chunk = chunk;
            this.optimized$chunkX = chunkX;
            this.optimized$chunkZ = chunkZ;
        }
        return chunk.getBlockState(pos);
    }

    /** Starts a query; the chunk remembered by an earlier query is never reused (chunks may unload between them). */
    @Unique
    private void optimized$enter() {
        if (this.optimized$queryDepth++ == 0) {
            this.optimized$chunk = null;
        }
    }

    @Unique
    private void optimized$exit() {
        if (--this.optimized$queryDepth == 0) {
            this.optimized$chunk = null;
        }
    }

    @Override
    public void optimized$beginQuery() {
        this.optimized$enter();
    }

    @Override
    public void optimized$endQuery() {
        this.optimized$exit();
    }

    @Override
    public BlockState optimized$cachedState(BlockPos pos) {
        return this.optimized$state(pos);
    }

    @Override
    public int getDirectSignal(BlockPos pos, Direction direction) {
        if (!Feature.REDSTONE.enabled()) {
            return this.getBlockState(pos).getDirectSignal(this, pos, direction);
        }
        this.optimized$enter();
        try {
            return this.optimized$state(pos).getDirectSignal(this, pos, direction);
        } finally {
            this.optimized$exit();
        }
    }

    @Override
    public int getDirectSignalTo(BlockPos pos) {
        this.optimized$enter();
        try {
            int result = this.getDirectSignal(pos.below(), Direction.DOWN);
            if (result >= 15) {
                return result;
            }
            result = Math.max(result, this.getDirectSignal(pos.above(), Direction.UP));
            if (result >= 15) {
                return result;
            }
            result = Math.max(result, this.getDirectSignal(pos.north(), Direction.NORTH));
            if (result >= 15) {
                return result;
            }
            result = Math.max(result, this.getDirectSignal(pos.south(), Direction.SOUTH));
            if (result >= 15) {
                return result;
            }
            result = Math.max(result, this.getDirectSignal(pos.west(), Direction.WEST));
            if (result >= 15) {
                return result;
            }
            return Math.max(result, this.getDirectSignal(pos.east(), Direction.EAST));
        } finally {
            this.optimized$exit();
        }
    }

    @Override
    public int getSignal(BlockPos pos, Direction direction) {
        this.optimized$enter();
        try {
            BlockState state = Feature.REDSTONE.enabled() ? this.optimized$state(pos) : this.getBlockState(pos);
            int signal = state.getSignal(this, pos, direction);
            return state.isRedstoneConductor(this, pos) ? Math.max(signal, this.getDirectSignalTo(pos)) : signal;
        } finally {
            this.optimized$exit();
        }
    }

    @Override
    public boolean hasNeighborSignal(BlockPos pos) {
        this.optimized$enter();
        try {
            return this.getSignal(pos.below(), Direction.DOWN) > 0
                    || this.getSignal(pos.above(), Direction.UP) > 0
                    || this.getSignal(pos.north(), Direction.NORTH) > 0
                    || this.getSignal(pos.south(), Direction.SOUTH) > 0
                    || this.getSignal(pos.west(), Direction.WEST) > 0
                    || this.getSignal(pos.east(), Direction.EAST) > 0;
        } finally {
            this.optimized$exit();
        }
    }

    @Override
    public int getBestNeighborSignal(BlockPos pos) {
        this.optimized$enter();
        try {
            int best = 0;
            for (Direction direction : OPTIMIZED$DIRECTIONS) {
                int signal = this.getSignal(pos.relative(direction), direction);
                if (signal >= 15) {
                    return 15;
                }
                if (signal > best) {
                    best = signal;
                }
            }
            return best;
        } finally {
            this.optimized$exit();
        }
    }
}
