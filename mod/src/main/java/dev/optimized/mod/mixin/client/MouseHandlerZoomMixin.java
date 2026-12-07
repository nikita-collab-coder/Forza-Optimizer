package dev.optimized.mod.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.optimized.mod.zoom.Zoom;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Zoom input: slower turning and optionally the smooth camera while zoomed, the mouse wheel changes the magnification. */
@Mixin(MouseHandler.class)
abstract class MouseHandlerZoomMixin {
    @ModifyExpressionValue(method = "turnPlayer", at = @At(value = "FIELD", target = "Lnet/minecraft/client/Options;smoothCamera:Z"))
    private boolean optimized$zoomSmoothCamera(boolean smoothCamera) {
        return smoothCamera || Zoom.smoothCamera();
    }

    @ModifyArg(method = "turnPlayer", index = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
    private double optimized$zoomTurnX(double xo) {
        return xo * Zoom.turnScale();
    }

    @ModifyArg(method = "turnPlayer", index = 1,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
    private double optimized$zoomTurnY(double yo) {
        return yo * Zoom.turnScale();
    }

    @Inject(method = "onScroll", cancellable = true,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/ScrollWheelHandler;onMouseScroll(DD)Lorg/joml/Vector2i;"))
    private void optimized$zoomScroll(long handle, double xoffset, double yoffset, CallbackInfo ci, @Local(name = "scaledYOffset") double scaledYOffset) {
        if (Zoom.onScroll(scaledYOffset)) {
            ci.cancel();
        }
    }
}
