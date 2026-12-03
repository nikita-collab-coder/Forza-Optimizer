package dev.optimized.mod.mixin.common;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * A3 — {@code isInWall} without a Stream.
 *
 * <p>Called for every living entity every tick (server and client). Vanilla builds a Stream pipeline, a capturing
 * lambda and a spliterator over the eye box just to run {@code anyMatch}. The predicate is pure (block reads only),
 * so a plain loop over the same block range with one mutable cursor returns the same boolean; the eye-box shape is
 * created lazily once instead of once per candidate block. Vanilla's iterable also hands a mutable position to the
 * predicate, so no code path receives a different kind of position than before.
 */
@Mixin(Entity.class)
abstract class EntityMixin {
    @Shadow
    public boolean noPhysics;

    @Shadow
    private EntityDimensions dimensions;

    @Shadow
    public abstract Vec3 getEyePosition();

    @Shadow
    public abstract Level level();

    /**
     * @author Optimized
     * @reason Loop instead of Stream/lambda allocations on a per-entity per-tick path; identical result.
     */
    @Overwrite
    public boolean isInWall() {
        if (this.noPhysics) {
            return false;
        }

        float checkWidth = this.dimensions.width() * 0.8F;
        AABB eyeBb = AABB.ofSize(this.getEyePosition(), checkWidth, 1.0E-6, checkWidth);
        int minX = Mth.floor(eyeBb.minX);
        int minY = Mth.floor(eyeBb.minY);
        int minZ = Mth.floor(eyeBb.minZ);
        int maxX = Mth.floor(eyeBb.maxX);
        int maxY = Mth.floor(eyeBb.maxY);
        int maxZ = Mth.floor(eyeBb.maxZ);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        VoxelShape eyeShape = null;
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    pos.set(x, y, z);
                    Level level = this.level();
                    BlockState state = level.getBlockState(pos);
                    if (!state.isAir() && state.isSuffocating(level, pos)) {
                        if (eyeShape == null) {
                            eyeShape = Shapes.create(eyeBb);
                        }
                        if (Shapes.joinIsNotEmpty(state.getCollisionShape(level, pos).move(pos), eyeShape, BooleanOp.AND)) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }
}
