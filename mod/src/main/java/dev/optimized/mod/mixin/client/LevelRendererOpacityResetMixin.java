package dev.optimized.mod.mixin.client;

import dev.optimized.mod.render.SectionOpacity;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Feature {@code occlusion_culling}: forgets all section opacity when the compiled geometry is thrown away (F3+A, settings, level change) or the level is left. */
@Mixin(LevelRenderer.class)
abstract class LevelRendererOpacityResetMixin {
    @Inject(method = "invalidateCompiledGeometry", at = @At("HEAD"))
    private void optimized$resetOpacity(CallbackInfo ci) {
        SectionOpacity.clear();
    }

    @Inject(method = "resetLevelRenderData", at = @At("HEAD"))
    private void optimized$dropOpacity(CallbackInfo ci) {
        SectionOpacity.clear(); // leaving the level: free the memory
        dev.optimized.mod.chest.AnimatedChests.clear();
    }
}
