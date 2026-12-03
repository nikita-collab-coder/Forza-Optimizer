package dev.optimized.mod.mixin.common;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.optimized.mod.access.RandomBlockPosSource;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A2 (part 2) — random ticks allocate a position only when something actually ticks.
 *
 * <p>For every randomly ticking chunk section, vanilla allocates {@code tickSpeed} positions per tick, while most
 * sampled blocks (air, stone, ...) do not tick at all. The sampled position now goes into one reusable cursor that
 * is only used to read the block state; an immutable copy is made right before a block or fluid random tick, which
 * may keep the position (scheduled ticks, block events). Generator calls, their order and the {@code RandomSource}
 * usage are unchanged. The cursor is confined to the server thread that owns this level.
 *
 * <p>The first sample of each level per run is computed both ways and compared, so a change of the vanilla formula
 * cannot go unnoticed.
 */
@Mixin(ServerLevel.class)
abstract class ServerLevelMixin {
    @Unique
    private final BlockPos.MutableBlockPos optimized$randomTickPos = new BlockPos.MutableBlockPos();

    @Unique
    private boolean optimized$randomPosVerified;

    @WrapOperation(method = "tickChunk", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;getBlockRandomPos(IIII)Lnet/minecraft/core/BlockPos;", ordinal = 1))
    private BlockPos optimized$sampleIntoCursor(ServerLevel level, int xo, int yo, int zo, int yMask, Operation<BlockPos> original) {
        RandomBlockPosSource source = (RandomBlockPosSource) level;
        if (!this.optimized$randomPosVerified) {
            return this.optimized$verifyAgainstVanilla(level, source, xo, yo, zo, yMask, original);
        }
        source.optimized$nextBlockRandomPos(this.optimized$randomTickPos, xo, yo, zo, yMask);
        return this.optimized$randomTickPos;
    }

    @Unique
    private BlockPos optimized$verifyAgainstVanilla(ServerLevel level, RandomBlockPosSource source, int xo, int yo, int zo,
                                                    int yMask, Operation<BlockPos> original) {
        int stateBefore = source.optimized$randomPosState();
        BlockPos vanilla = original.call(level, xo, yo, zo, yMask);
        int stateAfter = source.optimized$randomPosState();
        // Recompute from the same starting state with the allocation-free variant; it must end in the same state.
        BlockPos.MutableBlockPos check = new BlockPos.MutableBlockPos();
        source.optimized$setRandomPosState(stateBefore);
        source.optimized$nextBlockRandomPos(check, xo, yo, zo, yMask);
        if (!check.equals(vanilla) || source.optimized$randomPosState() != stateAfter) {
            throw new IllegalStateException("Optimized random-tick position differs from vanilla getBlockRandomPos: "
                    + check + " vs " + vanilla + "; disable mixin.common.ServerLevelMixin and report this");
        }
        this.optimized$randomPosVerified = true;
        return vanilla;
    }

    @WrapOperation(method = "tickChunk", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;randomTick(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/util/RandomSource;)V"))
    private void optimized$immutableForBlockTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random,
                                                 Operation<Void> original) {
        original.call(state, level, pos.immutable(), random);
    }

    @WrapOperation(method = "tickChunk", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/material/FluidState;randomTick(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/util/RandomSource;)V"))
    private void optimized$immutableForFluidTick(FluidState state, ServerLevel level, BlockPos pos, RandomSource random,
                                                 Operation<Void> original) {
        original.call(state, level, pos.immutable(), random);
    }
}
