package dev.optimized.mod.mixin.common;

import dev.optimized.mod.access.SleepingBlockEntity;
import net.minecraft.world.level.block.entity.CrafterBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Feature {@code block_entity_sleep}: a crafter's server tick only counts down the ticks it shows as "crafting"; with
 * nothing left to count it does nothing. Starting a craft sets the counter, which wakes it.
 */
@Mixin(CrafterBlockEntity.class)
public abstract class CrafterSleepMixin {
    @Accessor("craftingTicksRemaining")
    public abstract int optimized$craftingTicksRemaining();

    @Inject(method = "setCraftingTicksRemaining", at = @At("HEAD"))
    private void optimized$wake(CallbackInfo ci) {
        ((SleepingBlockEntity) this).optimized$setSleeping(false);
    }
}
