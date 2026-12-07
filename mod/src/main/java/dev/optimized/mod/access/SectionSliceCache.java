package dev.optimized.mod.access;

import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;

/**
 * Implemented on {@code CompiledSectionMesh} by a mixin: per-layer buffer slices of that mesh. They stay valid until
 * the mesh's own allocations change (its upload or free calls {@link #optimized$invalidateSlices()}) or a terrain buffer
 * is closed (a new {@code TerrainBufferGeneration#epoch()}). Uploads of other meshes do not affect them: allocations
 * never move.
 */
public interface SectionSliceCache {
    /** Sentinel meaning "looked up, and there is no slice". */
    Object NO_SLICE = new Object();

    /** Returns the cached entry for the layer (a slice or {@link #NO_SLICE}), or null if not cached for this epoch. */
    Object optimized$cachedSlice(int layer, long epoch);

    void optimized$cacheSlice(int layer, long epoch, SectionRenderDispatcher.RenderSectionBufferSlice slice);

    /** Drops the cached slices (render thread, called when an allocation of this mesh is freed or replaced). */
    void optimized$invalidateSlices();
}
