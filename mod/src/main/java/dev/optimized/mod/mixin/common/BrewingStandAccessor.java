package dev.optimized.mod.mixin.common;

import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(BrewingStandBlockEntity.class)
public interface BrewingStandAccessor {
    @Accessor("brewTime")
    int optimized$brewTime();

    @Accessor("fuel")
    int optimized$fuel();

    @Accessor("lastPotionCount")
    boolean[] optimized$lastPotionCount();

    @Accessor("items")
    NonNullList<ItemStack> optimized$items();

    @Invoker("getPotionBits")
    boolean[] optimized$potionBits();
}
