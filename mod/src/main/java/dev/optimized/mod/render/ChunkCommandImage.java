package dev.optimized.mod.render;

/**
 * Hand-off between the chunk draw list cache and the chunk command buffer (feature {@code chunk_draw_lists}): which
 * version of the cached draw lists the current frame's chunk commands come from, or -1 if they were not taken from
 * (or captured into) the cache. While the version stays the same the command bytes are the same, so the command
 * buffer can copy the previous frame's bytes in one go instead of writing every command again. Render thread only.
 */
public final class ChunkCommandImage {
    private static long frameVersion = -1L;

    private ChunkCommandImage() {
    }

    public static void setFrameVersion(long version) {
        frameVersion = version;
    }

    public static long frameVersion() {
        return frameVersion;
    }
}
