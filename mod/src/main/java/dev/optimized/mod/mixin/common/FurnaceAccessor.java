package dev.optimized.mod.mixin.common;

import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(AbstractFurnaceBlockEntity.class)
public interface FurnaceAccessor {
    @Accessor("litTimeRemaining")
    int optimized$litTimeRemaining();

    @Accessor("cookingTimer")
    int optimized$cookingTimer();

    @Accessor("items")
    NonNullList<ItemStack> optimized$items();
}
