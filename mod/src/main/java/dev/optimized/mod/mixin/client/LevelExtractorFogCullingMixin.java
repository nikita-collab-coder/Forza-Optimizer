package dev.optimized.mod.mixin.client;

import dev.optimized.mod.render.FogCulling;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Feature {@code fog_culling}: drops the sections hidden by fog from the visible section list (see {@link FogCulling}).
 * The game rebuilds that list only when the view changes, so a change of the fog distances (leaving the water, blindness
 * ending, the feature switched off) requests a rebuild itself; the fog of this frame is known here (the camera is
 * extracted first).
 */
@Mixin(LevelExtractor.class)
abstract class LevelExtractorFogCullingMixin {
    @Shadow
    @Final
    private LevelRenderer levelRenderer;

    @Shadow
    @Final
    private LevelRenderState levelRenderState;

    /** The cull distances the current visible section list was filtered with. */
    @Unique
    private float optimized$appliedSpherical = Float.POSITIVE_INFINITY;
    @Unique
    private float optimized$appliedCylindrical = Float.POSITIVE_INFINITY;

    @Inject(method = "extract", at = @At("HEAD"))
    private void optimized$refreshOnFogChange(DeltaTracker deltaTracker, Camera camera, float worldPartialTicks, CallbackInfo ci) {
        FogData fog = this.levelRenderState.cameraRenderState.fogData;
        if (FogCulling.cullDistance(fog) != this.optimized$appliedSpherical || FogCulling.renderDistanceCull(fog) != this.optimized$appliedCylindrical) {
            ((SectionOcclusionGraphAccessor) this.levelRenderer.sectionOcclusionGraph()).optimized$needsFrustumUpdate().set(true);
        }
    }

    @Inject(method = "applyFrustum", at = @At("TAIL"))
    private void optimized$cullFoggedSections(Frustum frustum, CallbackInfo ci) {
        CameraRenderState camera = this.levelRenderState.cameraRenderState;
        float spherical = FogCulling.cullDistance(camera.fogData);
        float cylindrical = FogCulling.renderDistanceCull(camera.fogData);
        this.optimized$appliedSpherical = spherical;
        this.optimized$appliedCylindrical = cylindrical;
        if (spherical != Float.POSITIVE_INFINITY || cylindrical != Float.POSITIVE_INFINITY) {
            this.levelRenderer.visibleSections().removeIf(section -> FogCulling.isHidden(section.getSectionNode(), camera.pos, spherical, cylindrical));
            this.levelRenderer.nearbyVisibleSections().removeIf(section -> FogCulling.isHidden(section.getSectionNode(), camera.pos, spherical, cylindrical));
        }
    }
}
