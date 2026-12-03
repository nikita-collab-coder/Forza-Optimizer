package dev.optimized.mod.mixin.common;

import dev.optimized.mod.access.ChunkCachedReader;
import dev.optimized.mod.access.WirePowerCache;
import dev.optimized.mod.config.Feature;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.RedstoneWireEvaluator;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Feature {@code redstone}: the strongest signal arriving through neighbouring wire, computed like vanilla's
 * {@code getIncomingWireSignal} (same positions, same conditions, same result) with chunk-cached block reads, the
 * cached wire power, and the "is the block above a conductor" test made once instead of once per side (it does not
 * depend on the side).
 */
@Mixin(RedstoneWireEvaluator.class)
abstract class RedstoneWireEvaluatorMixin {
    @Shadow
    @Final
    protected RedstoneWireBlock wireBlock;

    @Unique
    private static final Direction[] OPTIMIZED$HORIZONTAL = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    @Inject(method = "getIncomingWireSignal", at = @At("HEAD"), cancellable = true)
    private void optimized$incomingWireSignal(Level level, BlockPos pos, CallbackInfoReturnable<Integer> cir) {
        if (!Feature.REDSTONE.enabled()) {
            return;
        }
        ChunkCachedReader reader = (ChunkCachedReader) level;
        reader.optimized$beginQuery();
        try {
            int wireSignal = 0;
            BlockPos abovePos = pos.above();
            int aboveConductor = -1; // computed on first need
            for (Direction direction : OPTIMIZED$HORIZONTAL) {
                BlockPos neighborPos = pos.relative(direction);
                BlockState neighborState = reader.optimized$cachedState(neighborPos);
                wireSignal = Math.max(wireSignal, this.optimized$wireSignal(neighborState));
                boolean neighborConductor = neighborState.isRedstoneConductor(level, neighborPos);
                if (neighborConductor) {
                    if (aboveConductor < 0) {
                        aboveConductor = reader.optimized$cachedState(abovePos).isRedstoneConductor(level, abovePos) ? 1 : 0;
                    }
                    if (aboveConductor == 0) {
                        wireSignal = Math.max(wireSignal, this.optimized$wireSignal(reader.optimized$cachedState(neighborPos.above())));
                    }
                } else {
                    wireSignal = Math.max(wireSignal, this.optimized$wireSignal(reader.optimized$cachedState(neighborPos.below())));
                }
            }
            cir.setReturnValue(Math.max(0, wireSignal - 1));
        } finally {
            reader.optimized$endQuery();
        }
    }

    @Unique
    private int optimized$wireSignal(BlockState state) {
        return state.is(this.wireBlock) ? ((WirePowerCache) state).optimized$wirePower() : 0;
    }
}
