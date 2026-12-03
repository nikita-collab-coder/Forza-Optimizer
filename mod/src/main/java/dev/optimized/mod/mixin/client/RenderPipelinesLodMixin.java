package dev.optimized.mod.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import dev.optimized.mod.lod.LodRenderer;
import net.minecraft.client.renderer.RenderPipelines;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.ArrayList;
import java.util.List;

/**
 * Feature {@code lod}: compiles the LOD pipelines (untextured and textured) with the game's shaders. It is optional: if it fails to compile, the
 * game only logs it and the LOD is not drawn.
 */
@Mixin(RenderPipelines.class)
abstract class RenderPipelinesLodMixin {
    @ModifyReturnValue(method = "optionalPipelines", at = @At("RETURN"))
    private static List<RenderPipeline> optimized$addLodPipeline(List<RenderPipeline> original) {
        List<RenderPipeline> pipelines = new ArrayList<>(original);
        pipelines.add(LodRenderer.PIPELINE);
        pipelines.add(LodRenderer.TEXTURED_PIPELINE);
        return pipelines;
    }
}
