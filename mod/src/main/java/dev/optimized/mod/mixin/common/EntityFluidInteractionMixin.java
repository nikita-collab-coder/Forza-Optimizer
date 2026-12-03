package dev.optimized.mod.mixin.common;

import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityFluidInteraction;
import net.minecraft.world.level.material.Fluid;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

import java.util.List;

/**
 * A3 — fluid queries without iterator allocations.
 *
 * <p>{@code isInWater}/{@code isInLava}/{@code isEyeInFluid} run several times per entity per tick on both sides,
 * each iterating an {@code ArrayList} of trackers. The loop bodies only read tracker fields and fluid tags, so an
 * indexed loop over the same list visits the same elements in the same order with the same result.
 */
@Mixin(EntityFluidInteraction.class)
abstract class EntityFluidInteractionMixin {
    @Shadow
    @Final
    private List<TrackerAccessor> fluidTrackers;

    /**
     * @author Optimized
     * @reason Indexed loop instead of an iterator allocation; identical result.
     */
    @Overwrite
    public double getFluidHeight(final TagKey<Fluid> fluid) {
        double height = 0.0;
        List<TrackerAccessor> trackers = this.fluidTrackers;
        for (int i = 0, size = trackers.size(); i < size; i++) {
            TrackerAccessor tracker = trackers.get(i);
            if (tracker.optimized$height() > height && tracker.optimized$fluidType().is(fluid)) {
                height = tracker.optimized$height();
            }
        }
        return height;
    }

    /**
     * @author Optimized
     * @reason Indexed loop instead of an iterator allocation; identical result.
     */
    @Overwrite
    public boolean isEyeInFluid(final TagKey<Fluid> fluid) {
        List<TrackerAccessor> trackers = this.fluidTrackers;
        for (int i = 0, size = trackers.size(); i < size; i++) {
            TrackerAccessor tracker = trackers.get(i);
            if (tracker.optimized$eyesInside() && tracker.optimized$fluidType().is(fluid)) {
                return true;
            }
        }
        return false;
    }
}
