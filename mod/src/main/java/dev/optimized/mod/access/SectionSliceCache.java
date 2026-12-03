package dev.optimized.mod.access;

import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;

/** Implemented on {@code CompiledSectionMesh} by a mixin: per-layer buffer slices, valid for one buffer generation. */
public interface SectionSliceCache {
    /** Sentinel meaning "looked up, and there is no slice". */
    Object NO_SLICE = new Object();

    /** Returns the cached entry for the layer (a slice or {@link #NO_SLICE}), or null if not cached for this generation. */
    Object optimized$cachedSlice(int layer, long generation);

    void optimized$cacheSlice(int layer, long generation, SectionRenderDispatcher.RenderSectionBufferSlice slice);
}
