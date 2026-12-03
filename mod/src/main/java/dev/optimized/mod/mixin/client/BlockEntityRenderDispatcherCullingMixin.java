package dev.optimized.mod.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.optimized.mod.access.CullState;
import dev.optimized.mod.config.Feature;
import dev.optimized.mod.render.OcclusionCuller;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Feature {@code occlusion_culling} for block entities: tested only after vanilla's own {@code shouldRender}
 * (distance) accepted them, and never for renderers that draw off-screen (beacons, structure blocks). The block box is
 * grown by one block because banners, beds and bells reach beyond their block.
 */
@Mixin(BlockEntityRenderDispatcher.class)
abstract class BlockEntityRenderDispatcherCullingMixin {
    @WrapOperation(method = "tryExtractRenderState", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/blockentity/BlockEntityRenderer;shouldRender(Lnet/minecraft/world/level/block/entity/BlockEntity;Lnet/minecraft/world/phys/Vec3;)Z"))
    private boolean optimized$cullHiddenBlockEntity(BlockEntityRenderer<BlockEntity, ?> renderer, BlockEntity blockEntity, Vec3 cameraPosition,
                                                    Operation<Boolean> original) {
        if (!original.call(renderer, blockEntity, cameraPosition)) {
            return false;
        }
        if (!Feature.OCCLUSION_CULLING.enabled() || renderer.shouldRenderOffScreen()) {
            return true;
        }
        BlockPos pos = blockEntity.getBlockPos();
        return !OcclusionCuller.INSTANCE.isHidden((CullState) blockEntity, pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1.0,
                pos.getY() + 1.0, pos.getZ() + 1.0, 1.0);
    }
}
