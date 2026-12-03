package dev.optimized.mod.mixin.common;

import dev.optimized.mod.config.Feature;
import dev.optimized.mod.redstone.WireUpdateOrder;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.DefaultRedstoneWireEvaluator;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.level.redstone.RedstoneWireEvaluator;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Feature {@code redstone}: the wire power update without the temporary {@code HashSet} of the seven positions to
 * notify. Same steps as vanilla; the notification order is vanilla's set order, reproduced by {@link WireUpdateOrder}.
 */
@Mixin(DefaultRedstoneWireEvaluator.class)
abstract class DefaultRedstoneWireEvaluatorMixin extends RedstoneWireEvaluator {
    @Shadow
    private int calculateTargetStrength(Level level, BlockPos pos) {
        throw new AssertionError("shadowed");
    }

    private DefaultRedstoneWireEvaluatorMixin(RedstoneWireBlock wireBlock) {
        super(wireBlock);
    }

    @Inject(method = "updatePowerStrength", at = @At("HEAD"), cancellable = true)
    private void optimized$updateWithoutSet(Level level, BlockPos pos, BlockState state, @Nullable Orientation orientation,
                                            boolean skipShapeUpdates, CallbackInfo ci) {
        if (!Feature.REDSTONE.enabled()) {
            return;
        }
        ci.cancel();
        int targetStrength = this.calculateTargetStrength(level, pos);
        if (state.getValue(RedstoneWireBlock.POWER) != targetStrength) {
            if (level.getBlockState(pos) == state) {
                level.setBlock(pos, state.setValue(RedstoneWireBlock.POWER, targetStrength), 2);
            }
            BlockPos[] toUpdate = new BlockPos[7];
            WireUpdateOrder.fill(pos, toUpdate);
            for (BlockPos blockPos : toUpdate) {
                level.updateNeighborsAt(blockPos, this.wireBlock);
            }
        }
    }
}
