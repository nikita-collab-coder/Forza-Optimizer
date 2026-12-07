package dev.optimized.mod.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.optimized.mod.config.Feature;
import dev.optimized.mod.quit.BackgroundSaves;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Feature {@code fast_quit}: {@code disconnect} halts the integrated server and then draws the "Saving world" screen
 * until it has shut down. With the feature the client stops waiting right away and hands the server to
 * {@link BackgroundSaves}; quitting the game still waits for it before anything is closed.
 */
@Mixin(Minecraft.class)
abstract class MinecraftFastQuitMixin {
    @WrapOperation(method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/server/IntegratedServer;isShutdown()Z"))
    private boolean optimized$saveInBackground(IntegratedServer server, Operation<Boolean> original) {
        if (original.call(server)) {
            return true;
        }
        if (!Feature.FAST_QUIT.enabled()) {
            return false;
        }
        BackgroundSaves.add(server);
        return true;
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void optimized$finishSavesBeforeClosing(CallbackInfo ci) {
        BackgroundSaves.awaitAllWithoutRendering();
    }
}
