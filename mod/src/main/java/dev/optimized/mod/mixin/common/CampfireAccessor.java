package dev.optimized.mod.mixin.common;

import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(CampfireBlockEntity.class)
public interface CampfireAccessor {
    @Accessor("items")
    NonNullList<ItemStack> optimized$items();

    @Accessor("cookingProgress")
    int[] optimized$cookingProgress();
}
