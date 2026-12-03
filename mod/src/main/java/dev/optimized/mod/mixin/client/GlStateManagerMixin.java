package dev.optimized.mod.mixin.client;

import com.mojang.renderpearl.backend.opengl.GlStateManager;
import dev.optimized.mod.render.GlStateCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * D1 — skip GL state changes whose target state is already active.
 *
 * <p>{@code GlRenderPipeline.bind()} runs on every pipeline switch and unconditionally calls {@code glUseProgram}
 * and {@code glPolygonMode(GL_FRONT_AND_BACK, ...)} (practically always {@code GL_FILL}); vertex arrays are rebound
 * for every draw whose vertex buffers changed, usually with the same VAO. Vanilla already caches its other state
 * (blend, depth, textures, framebuffers) the same way. The checks run after vanilla's render-thread assertion.
 * Invalidation: a deleted program stays current in GL until replaced, so the program cache stays valid; deleting a
 * bound VAO resets the binding to 0, handled in {@link VertexArrayMixin}; a polygon mode set for a single face makes
 * the FRONT_AND_BACK value unknown.
 */
@Mixin(GlStateManager.class)
abstract class GlStateManagerMixin {
    @Unique
    private static final int GL_FRONT_AND_BACK = 0x0408;

    @Inject(method = "_glUseProgram", cancellable = true, at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/systems/RenderSystem;assertOnRenderThread()V", shift = At.Shift.AFTER))
    private static void optimized$skipCurrentProgram(int program, CallbackInfo ci) {
        if (GlStateCache.program == program) {
            ci.cancel();
        } else {
            GlStateCache.program = program;
        }
    }

    @Inject(method = "_polygonMode", cancellable = true, at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/systems/RenderSystem;assertOnRenderThread()V", shift = At.Shift.AFTER))
    private static void optimized$skipCurrentPolygonMode(int face, int mode, CallbackInfo ci) {
        if (face != GL_FRONT_AND_BACK) {
            GlStateCache.polygonModeFrontAndBack = GlStateCache.UNKNOWN;
        } else if (GlStateCache.polygonModeFrontAndBack == mode) {
            ci.cancel();
        } else {
            GlStateCache.polygonModeFrontAndBack = mode;
        }
    }

    @Inject(method = "_glBindVertexArray", cancellable = true, at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/systems/RenderSystem;assertOnRenderThread()V", shift = At.Shift.AFTER))
    private static void optimized$skipBoundVertexArray(int arrayId, CallbackInfo ci) {
        if (GlStateCache.vertexArray == arrayId) {
            ci.cancel();
        } else {
            GlStateCache.vertexArray = arrayId;
        }
    }
}
