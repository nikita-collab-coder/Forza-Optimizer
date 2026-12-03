package dev.optimized.mod.mixin.common;

import dev.optimized.mod.access.SleepingBlockEntity;
import dev.optimized.mod.config.Feature;
import dev.optimized.mod.server.BlockEntitySleep;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Feature {@code block_entity_sleep}: idle block entities fall asleep after their tick and are skipped while asleep. */
@Mixin(targets = "net.minecraft.world.level.chunk.LevelChunk$BoundTickingBlockEntity")
abstract class BoundTickingBlockEntityMixin {
    @Shadow
    @Final
    private BlockEntity blockEntity;

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void optimized$skipSleeping(CallbackInfo ci) {
        if (Feature.BLOCK_ENTITY_SLEEP.enabled() && ((SleepingBlockEntity) this.blockEntity).optimized$sleeping()) {
            ci.cancel();
        }
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void optimized$fallAsleep(CallbackInfo ci) {
        if (Feature.BLOCK_ENTITY_SLEEP.enabled() && !this.blockEntity.isRemoved() && BlockEntitySleep.isIdle(this.blockEntity)) {
            ((SleepingBlockEntity) this.blockEntity).optimized$setSleeping(true);
        }
    }
}
