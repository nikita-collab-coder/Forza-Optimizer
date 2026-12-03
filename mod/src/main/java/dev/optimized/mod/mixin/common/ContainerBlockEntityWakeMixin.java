package dev.optimized.mod.mixin.common;

import dev.optimized.mod.access.SleepingBlockEntity;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Feature {@code block_entity_sleep}: every inventory change wakes the block entity, including the ones that do not
 * call {@code setChanged} (the furnace's fuel slot, {@code removeItemNoUpdate}, {@code clearContent}).
 */
@Mixin({BaseContainerBlockEntity.class, AbstractFurnaceBlockEntity.class, CampfireBlockEntity.class})
abstract class ContainerBlockEntityWakeMixin {
    @Inject(method = "setItem", at = @At("HEAD"), require = 0)
    private void optimized$wakeOnSet(CallbackInfo ci) {
        ((SleepingBlockEntity) this).optimized$setSleeping(false);
    }

    @Inject(method = {"removeItem", "removeItemNoUpdate"}, at = @At("HEAD"), require = 0)
    private void optimized$wakeOnRemove(CallbackInfoReturnable<?> cir) {
        ((SleepingBlockEntity) this).optimized$setSleeping(false);
    }

    @Inject(method = "clearContent", at = @At("HEAD"), require = 0)
    private void optimized$wakeOnClear(CallbackInfo ci) {
        ((SleepingBlockEntity) this).optimized$setSleeping(false);
    }
}
