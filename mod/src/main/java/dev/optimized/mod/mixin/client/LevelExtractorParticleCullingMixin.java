package dev.optimized.mod.mixin.client;

import dev.optimized.mod.config.Feature;
import dev.optimized.mod.render.ParticleCulling;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Feature {@code occlusion_culling}: hands the frame's visible section list to {@link ParticleCulling} right before the
 * particles are extracted (after the frustum and fog culling have filtered it).
 */
@Mixin(LevelExtractor.class)
abstract class LevelExtractorParticleCullingMixin {
    @Shadow
    @Final
    private LevelRenderer levelRenderer;

    @Shadow
    private @Nullable ClientLevel level;

    @Inject(method = "applyFrustum", at = @At("HEAD"))
    private void optimized$listChanges(Frustum frustum, CallbackInfo ci) {
        ParticleCulling.markStale();
    }

    @Inject(method = "extract", at = @At(value = "INVOKE_STRING", target = "Lnet/minecraft/util/profiling/ProfilerFiller;popPush(Ljava/lang/String;)V",
            args = "ldc=particles"))
    private void optimized$prepareParticles(DeltaTracker deltaTracker, Camera camera, float worldPartialTicks, CallbackInfo ci) {
        if (Feature.OCCLUSION_CULLING.enabled() && this.level != null) {
            ParticleCulling.prepare(this.levelRenderer.visibleSections(), this.level.getMinSectionY(), this.level.getMaxSectionY());
        } else {
            ParticleCulling.reset();
        }
    }
}
