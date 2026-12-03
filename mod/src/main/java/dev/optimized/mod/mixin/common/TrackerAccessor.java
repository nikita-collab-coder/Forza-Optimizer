package dev.optimized.mod.mixin.common;

import net.minecraft.core.Holder;
import net.minecraft.world.level.material.Fluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Read access to the private fields of {@code EntityFluidInteraction.Tracker}. */
@Mixin(targets = "net.minecraft.world.entity.EntityFluidInteraction$Tracker")
interface TrackerAccessor {
    @Accessor("fluidType")
    Holder<Fluid> optimized$fluidType();

    @Accessor("height")
    double optimized$height();

    @Accessor("eyesInside")
    boolean optimized$eyesInside();
}
