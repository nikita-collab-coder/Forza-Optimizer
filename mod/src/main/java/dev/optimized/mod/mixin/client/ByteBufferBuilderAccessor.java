package dev.optimized.mod.mixin.client;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ByteBufferBuilder.class)
public interface ByteBufferBuilderAccessor {
    @Accessor("capacity")
    long optimized$capacity();

    @Accessor("resultCount")
    int optimized$resultCount();
}
