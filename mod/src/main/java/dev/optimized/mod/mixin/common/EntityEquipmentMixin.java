package dev.optimized.mod.mixin.common;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEquipment;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import java.util.EnumMap;

/**
 * A1 — equipment ticking without an EnumMap entry iterator.
 *
 * <p>Runs for every living entity every tick on both sides. Iterating a cached slot array in ordinal order and
 * reading the map live visits exactly what the EnumMap iterator visits (present, non-null slots in ordinal
 * order, reading values at visit time), including when an item tick changes the equipment.
 */
@Mixin(EntityEquipment.class)
abstract class EntityEquipmentMixin {
    @Unique
    private static final EquipmentSlot[] OPTIMIZED$SLOTS = EquipmentSlot.values();

    @Shadow
    @Final
    private EnumMap<EquipmentSlot, ItemStack> items;

    /**
     * @author Optimized
     * @reason Cached slot array instead of an entry-iterator allocation per entity per tick; identical order.
     */
    @Overwrite
    public void tick(final Entity owner) {
        for (EquipmentSlot slot : OPTIMIZED$SLOTS) {
            ItemStack item = this.items.get(slot);
            if (item != null && !item.isEmpty()) {
                item.inventoryTick(owner.level(), owner, slot);
            }
        }
    }
}
