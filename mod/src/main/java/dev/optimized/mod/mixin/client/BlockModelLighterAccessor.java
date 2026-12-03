package dev.optimized.mod.mixin.client;

import net.minecraft.client.renderer.block.BlockModelLighter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(BlockModelLighter.class)
public interface BlockModelLighterAccessor {
    @Accessor("CACHE")
    static ThreadLocal<BlockModelLighter.Cache> optimized$cache() {
        throw new AssertionError();
    }
}
