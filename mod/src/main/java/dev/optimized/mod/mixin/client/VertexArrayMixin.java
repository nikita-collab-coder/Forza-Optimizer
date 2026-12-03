package dev.optimized.mod.mixin.client;

import dev.optimized.mod.render.GlStateCache;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * D2 — keeps the VAO binding cache truthful: deleting the bound vertex array makes GL fall back to VAO 0, and the
 * deleted name may be handed out again by {@code glGenVertexArrays}.
 */
@Mixin(targets = "com.mojang.renderpearl.backend.opengl.VertexArray")
abstract class VertexArrayMixin {
    @Shadow
    @Final
    protected int vertexArrayId;

    @Inject(method = "close", at = @At("HEAD"))
    private void optimized$forgetDeletedBinding(CallbackInfo ci) {
        if (GlStateCache.vertexArray == this.vertexArrayId) {
            GlStateCache.vertexArray = 0;
        }
    }
}
