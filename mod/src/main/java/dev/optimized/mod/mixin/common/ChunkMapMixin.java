package dev.optimized.mod.mixin.common;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.world.level.entity.EntityAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A2 — entity tracking without a new SectionPos per tracked entity per tick.
 *
 * <p>{@code ChunkMap.tick} computes {@code SectionPos.of(entity)} for every tracked entity every tick and only
 * compares it with the previous one. When the section coordinates are unchanged (almost always), the previous,
 * equal instance is returned instead: {@code Objects.equals} yields the same result, the stored
 * {@code lastSectionPos} is only replaced when it changed (as before), and all later reads see equal values.
 * The coordinates are computed with the same formula as {@code SectionPos.of(entity.blockPosition())}.
 */
@Mixin(ChunkMap.class)
abstract class ChunkMapMixin {
    @WrapOperation(method = "tick()V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/core/SectionPos;of(Lnet/minecraft/world/level/entity/EntityAccess;)Lnet/minecraft/core/SectionPos;"))
    private SectionPos optimized$reuseUnchangedSection(EntityAccess entity, Operation<SectionPos> original,
                                                       @Local(ordinal = 0) SectionPos oldPos) {
        if (oldPos != null) {
            BlockPos blockPos = entity.blockPosition();
            if (SectionPos.blockToSectionCoord(blockPos.getX()) == oldPos.x()
                    && SectionPos.blockToSectionCoord(blockPos.getY()) == oldPos.y()
                    && SectionPos.blockToSectionCoord(blockPos.getZ()) == oldPos.z()) {
                return oldPos;
            }
        }
        return original.call(entity);
    }
}
