package dev.optimized.mod.mixin.common;

import dev.optimized.mod.access.WirePowerCache;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * Feature {@code redstone}: caches the {@code POWER} property of redstone wire states. States never change, so the
 * value read once stays right; a racing first read only writes the same value twice.
 */
@Mixin(BlockBehaviour.BlockStateBase.class)
abstract class BlockStateWirePowerMixin implements WirePowerCache {
    /** {@code POWER + 1}, 0 until first read. */
    @Unique
    private int optimized$wirePowerPlusOne;

    @Override
    public int optimized$wirePower() {
        int cached = this.optimized$wirePowerPlusOne;
        if (cached == 0) {
            cached = ((BlockState) (Object) this).getValue(RedstoneWireBlock.POWER) + 1;
            this.optimized$wirePowerPlusOne = cached;
        }
        return cached - 1;
    }
}
