package dev.optimized.mod.mixin.client;

import dev.optimized.mod.access.SectionFacings;
import dev.optimized.mod.access.SectionSliceCache;
import dev.optimized.mod.render.FacingRanges;
import dev.optimized.mod.render.Layers;
import net.minecraft.client.renderer.chunk.CompiledSectionMesh;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.client.renderer.chunk.TranslucencyPointOfView;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Per-mesh data of the mod: the cache of the buffer slices of each layer, valid until this mesh's allocations change
 * (see {@link SectionSliceCache}; feature {@code chunk_draw_lists}), and the facing groups of each layer taken
 * over from the compile results (feature {@code face_culling}).
 */
@Mixin(CompiledSectionMesh.class)
abstract class CompiledSectionMeshMixin implements SectionSliceCache, SectionFacings {
    @Unique
    private Object[] optimized$slices;

    // No initialiser (see LevelRendererDrawListMixin): validity is decided by optimized$slices != null.
    @Unique
    private long optimized$sliceEpoch;

    @Unique
    private FacingRanges @Nullable [] optimized$facings;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void optimized$takeFacings(TranslucencyPointOfView pointOfView, SectionCompiler.Results results, long compileTaskStartTimeNs,
                                       CallbackInfo ci) {
        this.optimized$facings = ((SectionFacings) (Object) results).optimized$allFacings();
    }

    @Override
    public Object optimized$cachedSlice(int layer, long epoch) {
        Object[] slices = this.optimized$slices;
        return slices != null && this.optimized$sliceEpoch == epoch ? slices[layer] : null;
    }

    @Override
    public void optimized$cacheSlice(int layer, long epoch, SectionRenderDispatcher.RenderSectionBufferSlice slice) {
        if (this.optimized$slices == null || this.optimized$sliceEpoch != epoch) {
            this.optimized$slices = new Object[Layers.count()];
            this.optimized$sliceEpoch = epoch;
        }
        this.optimized$slices[layer] = slice != null ? slice : NO_SLICE;
    }

    @Override
    public void optimized$invalidateSlices() {
        this.optimized$slices = null;
    }

    @Override
    public @Nullable FacingRanges optimized$facings(int layer) {
        FacingRanges[] facings = this.optimized$facings;
        return facings != null ? facings[layer] : null;
    }

    @Override
    public FacingRanges @Nullable [] optimized$allFacings() {
        return this.optimized$facings;
    }

    @Override
    public void optimized$setFacings(FacingRanges @Nullable [] facings) {
        this.optimized$facings = facings;
    }
}
