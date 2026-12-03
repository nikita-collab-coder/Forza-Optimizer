package dev.optimized.mod.mixin.client;

import dev.optimized.mod.access.SectionFacings;
import dev.optimized.mod.access.SectionOpacityHolder;
import dev.optimized.mod.render.FacingRanges;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * Carries data of the mod out of a section compile: the facing groups to the {@code CompiledSectionMesh} (feature
 * {@code face_culling}) and the opacity bits to {@code SectionOpacity} (feature {@code occlusion_culling}).
 */
@Mixin(SectionCompiler.Results.class)
abstract class SectionCompilerResultsMixin implements SectionFacings, SectionOpacityHolder {
    @Unique
    private FacingRanges @Nullable [] optimized$facings;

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

    @Unique
    private long @Nullable [] optimized$opacity;

    @Override
    public long @Nullable [] optimized$opacity() {
        return this.optimized$opacity;
    }

    @Override
    public void optimized$setOpacity(long @Nullable [] bits) {
        this.optimized$opacity = bits;
    }
}
