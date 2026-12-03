package dev.optimized.mod.access;

import org.jspecify.annotations.Nullable;

import java.util.List;

/** Implemented on {@code SectionStorage} by a mixin (feature {@code poi_index}). */
public interface PresentSections {
    /**
     * The present sections of a loaded chunk column, bottom to top (exactly the ones {@code getOrLoad} would return
     * present, in that order), or null if the column is not completely loaded (then the caller must use the vanilla
     * path, which loads it).
     */
    @Nullable List<Object> optimized$presentSections(int chunkX, int chunkZ);
}
