package dev.optimized.mod.render;

import net.minecraft.client.renderer.chunk.ChunkSectionLayer;

/**
 * Lazily initialised copy of {@code ChunkSectionLayer.values()}. Must only be touched while rendering: initialising
 * {@code ChunkSectionLayer} earlier (e.g. from a static initializer of {@code LevelRenderer}) runs before
 * {@code RenderPipelines} is ready and leaves the layers without pipelines.
 */
public final class Layers {
    private Layers() {
    }

    public static ChunkSectionLayer[] all() {
        return Holder.ALL;
    }

    public static int count() {
        return Holder.ALL.length;
    }

    private static final class Holder {
        static final ChunkSectionLayer[] ALL = ChunkSectionLayer.values();
    }
}
