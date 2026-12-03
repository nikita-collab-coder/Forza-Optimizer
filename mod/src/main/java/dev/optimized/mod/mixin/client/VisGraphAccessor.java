package dev.optimized.mod.mixin.client;

import net.minecraft.client.renderer.chunk.VisGraph;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.BitSet;

@Mixin(VisGraph.class)
interface VisGraphAccessor {
    @Accessor("bitSet")
    BitSet optimized$bitSet();

    @Accessor("empty")
    int optimized$empty();
}
