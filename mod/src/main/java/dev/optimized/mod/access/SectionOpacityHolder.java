package dev.optimized.mod.access;

import org.jspecify.annotations.Nullable;

/** Implemented on {@code SectionCompiler.Results} by a mixin: the opacity bits captured during the compile. */
public interface SectionOpacityHolder {
    long @Nullable [] optimized$opacity();

    void optimized$setOpacity(long @Nullable [] bits);
}
