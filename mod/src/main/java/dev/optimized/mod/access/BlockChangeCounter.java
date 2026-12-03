package dev.optimized.mod.access;

/** Implemented on {@code Level} by a mixin (feature {@code explosions}): counts block changes in loaded chunks. */
public interface BlockChangeCounter {
    long optimized$blockChanges();

    void optimized$countBlockChange();
}
