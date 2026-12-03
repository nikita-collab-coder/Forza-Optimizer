package dev.optimized.mod.mixin.client;

import dev.optimized.mod.chest.AnimatedChests;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Feature {@code baked_chests}: after each client lid tick, a chest (or ender chest) whose lid is moving or open, or
 * which is being broken, is handed to the block entity renderer ({@link AnimatedChests}); for a double chest the
 * openness of both halves counts, as in {@code ChestRenderer}.
 */
@Mixin({ChestBlockEntity.class, EnderChestBlockEntity.class})
abstract class ChestLidTickMixin {
    @Inject(method = "lidAnimateTick", at = @At("RETURN"))
    private static void optimized$trackAnimation(Level level, BlockPos pos, BlockState state, @Coerce BlockEntity entity, CallbackInfo ci) {
        if (!(level instanceof ClientLevel clientLevel)) {
            return;
        }
        boolean animated = optimized$moving(entity) || clientLevel.destructionProgress().containsKey(pos.asLong());
        if (!animated && state.hasProperty(ChestBlock.TYPE) && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            BlockEntity other = level.getBlockEntity(pos.relative(ChestBlock.getConnectedDirection(state)));
            animated = other != null && optimized$moving(other);
        }
        AnimatedChests.update(pos, animated);
    }

    @org.spongepowered.asm.mixin.Unique
    private static boolean optimized$moving(BlockEntity entity) {
        if (entity instanceof ChestBlockEntity chest) {
            return chest.getOpenNess(0.0F) > 0.0F || chest.getOpenNess(1.0F) > 0.0F;
        }
        if (entity instanceof EnderChestBlockEntity chest) {
            return chest.getOpenNess(0.0F) > 0.0F || chest.getOpenNess(1.0F) > 0.0F;
        }
        return false;
    }
}
