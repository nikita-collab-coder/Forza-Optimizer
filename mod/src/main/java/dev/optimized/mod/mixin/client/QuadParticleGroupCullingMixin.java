package dev.optimized.mod.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.optimized.mod.render.ParticleCulling;
import net.minecraft.client.particle.QuadParticleGroup;
import net.minecraft.client.renderer.culling.Frustum;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Feature {@code occlusion_culling}: particles in hidden sections are skipped like those outside the frustum. */
@Mixin(QuadParticleGroup.class)
abstract class QuadParticleGroupCullingMixin {
    @WrapOperation(method = "extractRenderState", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/culling/Frustum;pointInFrustum(DDD)Z"))
    private boolean optimized$skipHidden(Frustum frustum, double x, double y, double z, Operation<Boolean> original) {
        return original.call(frustum, x, y, z) && !ParticleCulling.isHidden(x, y, z);
    }
}
