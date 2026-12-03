package dev.optimized.mod.access;

import dev.optimized.mod.render.FacingRanges;
import org.jspecify.annotations.Nullable;

/**
 * Implemented by mixins on {@code SectionCompiler.Results} (filled by the compile thread) and on
 * {@code CompiledSectionMesh} (copied from the results): per-layer facing groups, indexed by layer ordinal.
 */
public interface SectionFacings {
    /** Facing groups of the layer, or null if its quads were not grouped. */
    @Nullable FacingRanges optimized$facings(int layer);

    /** All layers at once (array indexed by layer ordinal, or null for none). */
    FacingRanges @Nullable [] optimized$allFacings();

    void optimized$setFacings(FacingRanges @Nullable [] facings);
}
