package dev.optimized.mod.mixin.common;

import dev.optimized.mod.access.BlockChangeCounter;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Feature {@code explosions}: the level's block change counter (see {@link BlockChangeCounter}). */
@Mixin(Level.class)
abstract class LevelBlockChangeCounterMixin implements BlockChangeCounter {
    @Unique
    private long optimized$blockChanges;

    @Override
    public long optimized$blockChanges() {
        return this.optimized$blockChanges;
    }

    @Override
    public void optimized$countBlockChange() {
        this.optimized$blockChanges++;
    }
}
