package dev.optimized.mod.mixin.common;

import dev.optimized.mod.access.SleepingBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Feature {@code block_entity_sleep}: the sleep flag, and the generic wake-ups — any change the block entity reports
 * ({@code setChanged}), a new block state, loaded data or components, removal and re-adding.
 */
@Mixin(BlockEntity.class)
abstract class BlockEntitySleepMixin implements SleepingBlockEntity {
    @Unique
    private boolean optimized$sleeping;

    @Override
    public boolean optimized$sleeping() {
        return this.optimized$sleeping;
    }

    @Override
    public void optimized$setSleeping(boolean sleeping) {
        this.optimized$sleeping = sleeping;
    }

    @Inject(method = {"setChanged()V", "setBlockState", "loadWithComponents", "loadCustomOnly", "applyComponents", "setRemoved", "clearRemoved"},
            at = @At("HEAD"))
    private void optimized$wake(CallbackInfo ci) {
        this.optimized$sleeping = false;
    }
}
