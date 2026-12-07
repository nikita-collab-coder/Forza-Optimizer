package dev.optimized.mod.mixin.client;

import dev.optimized.mod.chest.AnimatedChests;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Feature {@code baked_chests}: after each client tick a shulker box whose lid is not shut (opening, open, closing) or
 * which is being broken is handed to the block entity renderer ({@link AnimatedChests}); a closed one is baked.
 */
@Mixin(ShulkerBoxBlockEntity.class)
abstract class ShulkerBoxAnimationMixin {
    @Inject(method = "tick", at = @At("RETURN"))
    private static void optimized$trackAnimation(Level level, BlockPos pos, BlockState state, ShulkerBoxBlockEntity entity, CallbackInfo ci) {
        if (level instanceof ClientLevel clientLevel) {
            AnimatedChests.update(pos, entity.getProgress(0.0F) > 0.0F || entity.getProgress(1.0F) > 0.0F
                    || clientLevel.destructionProgress().containsKey(pos.asLong()));
        }
    }
}
