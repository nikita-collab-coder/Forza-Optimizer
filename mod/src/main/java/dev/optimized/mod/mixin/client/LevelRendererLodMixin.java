package dev.optimized.mod.mixin.client;

import com.mojang.renderpearl.api.commands.RenderPass;
import dev.optimized.mod.lod.LodRenderer;
import dev.optimized.mod.render.DebugTimings;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Feature {@code lod}: prepares the distant terrain while the frame is assembled and draws it in the main pass right
 * after the opaque chunk layers, before the solid entities and block entities.
 */
@Mixin(LevelRenderer.class)
abstract class LevelRendererLodMixin {
    @Shadow
    @Final
    private LevelRenderState levelRenderState;

    @Inject(method = "addMainPass", at = @At("HEAD"))
    private void optimized$prepareLod(CallbackInfo ci) {
        if (DebugTimings.ENABLED) {
            DebugTimings.begin(DebugTimings.Phase.LOD_PREPARE);
        }
        LodRenderer.INSTANCE.prepare(this.levelRenderState.cameraRenderState);
        if (DebugTimings.ENABLED) {
            DebugTimings.end(DebugTimings.Phase.LOD_PREPARE);
        }
    }

    @Inject(method = "executeSolid", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;executeSolid(Lcom/mojang/renderpearl/api/commands/RenderPass;)V"))
    private void optimized$drawLod(ChunkSectionsToRender chunkSectionsToRender, FeatureRenderDispatcher.PreparedFrame featureFrame,
                                   RenderPass renderPass, CallbackInfo ci) {
        LodRenderer.INSTANCE.draw(renderPass);
    }
}
