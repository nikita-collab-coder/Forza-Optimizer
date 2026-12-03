package dev.optimized.mod.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.optimized.mod.access.SectionOpacityHolder;
import dev.optimized.mod.config.Feature;
import dev.optimized.mod.render.SectionOpacity;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import net.minecraft.client.renderer.chunk.VisGraph;
import net.minecraft.client.renderer.chunk.VisibilitySet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Feature {@code occlusion_culling}: keeps a copy of the section's opaque-block bits, taken right before
 * {@code VisGraph.resolve} (its flood fill overwrites them).
 */
@Mixin(SectionCompiler.class)
abstract class SectionCompilerOpacityMixin {
    @WrapOperation(method = "compile", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/chunk/VisGraph;resolve()Lnet/minecraft/client/renderer/chunk/VisibilitySet;"))
    private VisibilitySet optimized$captureOpacity(VisGraph graph, Operation<VisibilitySet> original,
                                                   @Local SectionCompiler.Results results) {
        if (Feature.OCCLUSION_CULLING.enabled()) {
            VisGraphAccessor accessor = (VisGraphAccessor) graph;
            int opaque = 4096 - accessor.optimized$empty();
            long[] bits = opaque == 0 ? SectionOpacity.NONE : opaque == 4096 ? SectionOpacity.FULL : accessor.optimized$bitSet().toLongArray();
            ((SectionOpacityHolder) (Object) results).optimized$setOpacity(bits);
        }
        return original.call(graph);
    }
}
