package dev.optimized.mod.mixin.client;

import com.mojang.blaze3d.vertex.MeshData;
import dev.optimized.mod.access.SectionFacings;
import dev.optimized.mod.config.Feature;
import dev.optimized.mod.render.FaceSorter;
import dev.optimized.mod.render.FacingRanges;
import dev.optimized.mod.render.Layers;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

/**
 * Feature {@code face_culling}: after a section is meshed (on a compile thread, before the buffers are uploaded),
 * the quads of the opaque and cutout layers are grouped by facing ({@link FaceSorter}).
 */
@Mixin(SectionCompiler.class)
abstract class SectionCompilerFacingMixin {
    @Inject(method = "compile", at = @At("RETURN"))
    private void optimized$groupByFacing(CallbackInfoReturnable<SectionCompiler.Results> cir) {
        if (!Feature.FACE_CULLING.enabled()) {
            return;
        }
        SectionCompiler.Results results = cir.getReturnValue();
        FacingRanges[] facings = null;
        for (Map.Entry<ChunkSectionLayer, MeshData> entry : results.renderedLayers.entrySet()) {
            ChunkSectionLayer layer = entry.getKey();
            if (layer.translucent()) {
                continue;
            }
            FacingRanges ranges = FaceSorter.sort(entry.getValue());
            if (ranges != null) {
                if (facings == null) {
                    facings = new FacingRanges[Layers.count()];
                }
                facings[layer.ordinal()] = ranges;
            }
        }
        // Results is final: the mixin interface is only visible to javac through Object.
        ((SectionFacings) (Object) results).optimized$setFacings(facings);
    }
}
