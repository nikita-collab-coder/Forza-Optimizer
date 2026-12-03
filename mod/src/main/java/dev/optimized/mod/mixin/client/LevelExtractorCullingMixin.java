package dev.optimized.mod.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.optimized.mod.access.CullState;
import dev.optimized.mod.config.Feature;
import dev.optimized.mod.render.OcclusionCuller;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Feature {@code occlusion_culling}: skips entities and block entities that are completely hidden behind opaque
 * blocks (see {@link OcclusionCuller}). Never culled: players (name tags show through walls), glowing entities,
 * named entities, vehicles and passengers, leashed entities and entities whose renderer opts out of culling. Block
 * entities are handled in {@link BlockEntityRenderDispatcherCullingMixin}.
 */
@Mixin(LevelExtractor.class)
abstract class LevelExtractorCullingMixin {
    @Shadow
    private @Nullable ClientLevel level;

    @Shadow
    @Final
    private Minecraft minecraft;

    @Shadow
    @Final
    private LevelRenderer levelRenderer;

    @Inject(method = "extract", at = @At("HEAD"))
    private void optimized$beginCullingFrame(DeltaTracker deltaTracker, Camera camera, float worldPartialTicks, CallbackInfo ci) {
        if (Feature.OCCLUSION_CULLING.enabled() && this.level != null) {
            Vec3 pos = camera.position();
            OcclusionCuller.INSTANCE.beginFrame(this.level, pos.x(), pos.y(), pos.z());
        }
    }

    @ModifyReturnValue(method = "isEntityVisible", at = @At("RETURN"))
    private boolean optimized$cullHiddenEntity(boolean visible, Entity entity, Frustum frustum, double camX, double camY,
                                               double camZ, float partialTicks, long chunkFadeDuration) {
        if (!visible || !Feature.OCCLUSION_CULLING.enabled() || !this.optimized$mayCull(entity)) {
            return visible;
        }
        return !OcclusionCuller.INSTANCE.isHidden((CullState) entity, entity.getBoundingBox(), 0.5);
    }

    private boolean optimized$mayCull(Entity entity) {
        if (entity instanceof Player || entity.isCurrentlyGlowing() || this.minecraft.shouldEntityAppearGlowing(entity)
                || entity.hasCustomName() || entity.isVehicle() || entity.isPassenger()
                || entity == this.minecraft.getCameraEntity()) {
            return false;
        }
        if (entity instanceof Leashable leashable && leashable.isLeashed()) {
            return false;
        }
        return ((EntityRendererAccessor) this.levelRenderer.entityRenderDispatcher().getRenderer(entity)).optimized$affectedByCulling(entity);
    }

}
