package dev.optimized.mod.mixin.client;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.IndexType;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import dev.optimized.mod.config.Feature;
import dev.optimized.mod.nvidium.NvidiumRenderer;
import dev.optimized.mod.nvidium.NvidiumSupport;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.EnumMap;
import java.util.List;

/**
 * Feature {@code nvidium}: the opaque and cutout terrain layers are drawn by the mesh shader renderer
 * ({@link NvidiumRenderer}) from the same vertex buffers and draw commands vanilla would use.
 */
@Mixin(ChunkSectionsToRender.DrawIndirect.class)
abstract class DrawIndirectMixin {
    @Shadow
    @Final
    private EnumMap<ChunkSectionLayer, List<ChunkSectionsToRender.GpuMultiDrawIndexedIndirect>> drawGroupsPerLayer;

    @Shadow
    @Final
    private GpuBufferSlice chunkSectionInfos;

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void optimized$meshShaderTerrain(ChunkSectionLayer layer, RenderPass renderPass, @Nullable GpuBuffer defaultIndexBuffer,
                                             @Nullable IndexType defaultIndexType, @Nullable RenderPipeline renderPipelineOverride,
                                             @Nullable RenderPipeline renderPipelineOverrideMultidraw, CallbackInfo ci) {
        if (!Feature.NVIDIUM.enabled() || !NvidiumSupport.active() || layer.translucent() || renderPipelineOverrideMultidraw != null) {
            return;
        }
        if (NvidiumRenderer.get().render(layer, renderPass, this.drawGroupsPerLayer.get(layer), this.chunkSectionInfos)) {
            ci.cancel();
        }
    }
}
