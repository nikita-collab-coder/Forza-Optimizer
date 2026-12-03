package dev.optimized.mod.access;

import com.mojang.blaze3d.vertex.MeshData;

/** Implemented on {@code StagedVertexBuffer} by a mixin (feature {@code parallel_models}). */
public interface StagedDrawAppender {
    /**
     * Finishes whatever was written to the draw selected by the last {@code getVertexBuilder} call and returns that
     * draw (a {@code StagedVertexBuffer.Draw}), so that geometry built elsewhere can be appended to it after it.
     */
    Object optimized$takeCurrentDraw();

    /** Appends a mesh to a draw obtained from {@link #optimized$takeCurrentDraw()}. */
    void optimized$append(Object draw, MeshData mesh);
}
