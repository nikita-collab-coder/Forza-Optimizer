package dev.optimized.mod.mixin.client;

import net.minecraft.client.renderer.StagedVertexBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(StagedVertexBuffer.class)
interface StagedVertexBufferAccessor {
    @Invoker("finishLastVertexBuilder")
    void optimized$finishLastVertexBuilder();
}
