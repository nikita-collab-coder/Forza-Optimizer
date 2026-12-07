package dev.optimized.mod.mixin.client;

import dev.optimized.mod.config.OptimizedConfig;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Screen shaders: the selected effect is requested every frame, first, so the game's own effects (spectating a creeper,
 * effects sent by a server) are drawn over it. The game draws post effects over the world, before the HUD and menus.
 */
@Mixin(GameRenderer.class)
abstract class GameRendererShaderMixin {
    @Shadow
    @Final
    private List<Identifier> requestedPostEffects;

    @Inject(method = "update", at = @At("RETURN"))
    private void optimized$requestShader(DeltaTracker deltaTracker, CallbackInfo ci) {
        Identifier shader = OptimizedConfig.shader();
        if (shader != null) {
            this.requestedPostEffects.add(0, shader);
        }
    }
}
