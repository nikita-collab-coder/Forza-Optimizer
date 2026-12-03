package dev.optimized.mod.access;

/** Implemented by {@code BlockModelLighter.Cache}: feature {@code light_cache}. */
public interface SectionLightCache {
    /** Starts caching the section whose lowest block is (minX, minY, minZ), plus a one block border. */
    void optimized$beginSection(int minX, int minY, int minZ);
}
