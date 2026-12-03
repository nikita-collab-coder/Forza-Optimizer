package dev.optimized.mod.server;

import dev.optimized.mod.mixin.common.CampfireAccessor;
import dev.optimized.mod.mixin.common.FurnaceAccessor;
import net.minecraft.core.NonNullList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;

/**
 * Feature {@code block_entity_sleep} (idea from Lithium, own implementation): states in which vanilla's server tick of
 * a block entity provably changes nothing. While a block entity stays in such a state it is not ticked at all (no
 * chunk lookups, block state read or ticker call); any change to it wakes it up.
 */
public final class BlockEntitySleep {
    private BlockEntitySleep() {
    }

    public static boolean isIdle(BlockEntity entity) {
        if (!(entity.getLevel() instanceof ServerLevel)) {
            return false; // client tickers (particles, lid animation) keep running
        }
        if (entity instanceof AbstractFurnaceBlockEntity) {
            // serverTick with nothing burning, no cooking progress and not both fuel and ingredient does nothing
            FurnaceAccessor furnace = (FurnaceAccessor) entity;
            NonNullList<ItemStack> items = furnace.optimized$items();
            return furnace.optimized$litTimeRemaining() <= 0 && furnace.optimized$cookingTimer() == 0
                    && (items.get(0).isEmpty() || items.get(1).isEmpty());
        }
        if (entity instanceof CampfireBlockEntity) {
            // cookTick (lit) with no food and cooldownTick (unlit) with no progress do nothing
            CampfireAccessor campfire = (CampfireAccessor) entity;
            for (ItemStack item : campfire.optimized$items()) {
                if (!item.isEmpty()) {
                    return false;
                }
            }
            for (int progress : campfire.optimized$cookingProgress()) {
                if (progress != 0) {
                    return false;
                }
            }
            return true;
        }
        return false;
    }
}
