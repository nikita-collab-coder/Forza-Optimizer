package dev.optimized.mod.mixin.common;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.optimized.mod.collision.OffsetFullBlockShape;
import dev.optimized.mod.config.Feature;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.BlockCollisions;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Feature {@code block_collisions}: solid full blocks around a moving entity become {@link OffsetFullBlockShape}s
 * instead of moved copies of the full-block shape (one object instead of five, faster collision tests).
 */
@Mixin(BlockCollisions.class)
abstract class BlockCollisionsShapeMixin {
    @WrapOperation(method = "computeNext", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/shapes/VoxelShape;move(Lnet/minecraft/core/Vec3i;)Lnet/minecraft/world/phys/shapes/VoxelShape;"))
    private VoxelShape optimized$fullBlockShape(VoxelShape shape, Vec3i pos, Operation<VoxelShape> original) {
        if (shape == Shapes.block() && Feature.BLOCK_COLLISIONS.enabled()) {
            return new OffsetFullBlockShape(pos.getX(), pos.getY(), pos.getZ());
        }
        return original.call(shape, pos);
    }
}
