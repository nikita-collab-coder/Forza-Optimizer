package dev.optimized.mod.mixin.client;

import com.mojang.blaze3d.vertex.MeshData;
import net.minecraft.client.renderer.StagedVertexBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(StagedVertexBuffer.Draw.class)
interface StagedDrawAccessor {
    @Invoker("append")
    void optimized$append(MeshData mesh);
}
