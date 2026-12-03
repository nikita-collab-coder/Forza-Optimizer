package dev.optimized.mod.mixin.common;

import dev.optimized.mod.access.RandomBlockPosSource;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * A2 (part 1) — allocation-free random block positions. The arithmetic is the one of
 * {@code Level.getBlockRandomPos} in 26.3; {@link ServerLevelMixin} verifies it against vanilla on first use in
 * every run and fails loudly on any difference.
 */
@Mixin(Level.class)
abstract class LevelMixin implements RandomBlockPosSource {
    @Shadow
    protected int randValue;

    @Override
    public void optimized$nextBlockRandomPos(BlockPos.MutableBlockPos out, int xo, int yo, int zo, int yMask) {
        this.randValue = this.randValue * 3 + 1013904223;
        int val = this.randValue >> 2;
        out.set(xo + (val & 15), yo + (val >> 16 & yMask), zo + (val >> 8 & 15));
    }

    @Override
    public int optimized$randomPosState() {
        return this.randValue;
    }

    @Override
    public void optimized$setRandomPosState(int state) {
        this.randValue = state;
    }
}
