package dev.optimized.mod.render;

/**
 * D1/D2 — GL bindings that vanilla's {@code GlStateManager} does not track. Render-thread confined, like the
 * vanilla caches next to it. Correct because the game uses a single GL context and every bind of these kinds
 * goes through {@code GlStateManager} (verified for 26.3: no direct {@code glUseProgram}, {@code glPolygonMode}
 * or {@code glBindVertexArray} calls exist elsewhere).
 */
public final class GlStateCache {
    /** Value meaning "unknown": the next call always reaches GL. */
    public static final int UNKNOWN = -1;

    /** Program made current with {@code glUseProgram}. */
    public static int program = UNKNOWN;

    /** {@code glPolygonMode} for {@code GL_FRONT_AND_BACK}. */
    public static int polygonModeFrontAndBack = UNKNOWN;

    /** Bound vertex array object. */
    public static int vertexArray = UNKNOWN;

    private GlStateCache() {
    }
}
