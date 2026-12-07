package dev.optimized.mod.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.optimized.mod.config.Feature;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Feature {@code leaves_culling} (idea of Cull Leaves / MoreCulling "depth"): with see-through leaves every leaf block
 * draws all six faces, also deep inside a canopy where they are hidden behind other leaves. Here a leaf face is skipped
 * when the next three blocks in that direction are leaves as well; the outer three layers keep all their faces. (With
 * two layers, holes lining up in two layers of spruce leaves showed the sky through the crown.) Opaque leaves (the
 * vanilla option off) are unchanged.
 */
@Mixin(ModelBlockRenderer.class)
abstract class ModelBlockRendererLeavesMixin {
    @Unique
    private static final ThreadLocal<BlockPos.MutableBlockPos> optimized$BEHIND = ThreadLocal.withInitial(BlockPos.MutableBlockPos::new);

    @WrapOperation(method = "shouldRenderFace", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/Block;shouldRenderFace(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/Direction;)Z"))
    private boolean optimized$cullDeepLeaves(BlockState state, BlockState neighborState, Direction direction, Operation<Boolean> original,
                                             @Local(argsOnly = true) BlockAndTintGetter level, @Local(argsOnly = true) BlockPos neighborPos) {
        if (Feature.LEAVES_CULLING.enabled() && state.getBlock() instanceof LeavesBlock && neighborState.getBlock() instanceof LeavesBlock) {
            BlockPos.MutableBlockPos behind = optimized$BEHIND.get().setWithOffset(neighborPos, direction);
            if (level.getBlockState(behind).getBlock() instanceof LeavesBlock
                    && level.getBlockState(behind.move(direction)).getBlock() instanceof LeavesBlock) {
                return false;
            }
        }
        return original.call(state, neighborState, direction);
    }
}
