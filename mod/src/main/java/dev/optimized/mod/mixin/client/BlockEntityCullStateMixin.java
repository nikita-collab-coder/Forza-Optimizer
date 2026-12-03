package dev.optimized.mod.mixin.client;

import dev.optimized.mod.access.CullState;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Occlusion state of a BlockEntity (feature {@code occlusion_culling}), shared with the culling thread. */
@Mixin(BlockEntity.class)
abstract class BlockEntityCullStateMixin implements CullState {
    @Unique
    private volatile long optimized$cullResult;

    @Unique
    private volatile boolean optimized$cullQueued;

    @Override
    public long optimized$cullResult() {
        return this.optimized$cullResult;
    }

    @Override
    public void optimized$setCullResult(long result) {
        this.optimized$cullResult = result;
    }

    @Override
    public boolean optimized$cullQueued() {
        return this.optimized$cullQueued;
    }

    @Override
    public void optimized$setCullQueued(boolean queued) {
        this.optimized$cullQueued = queued;
    }
}
