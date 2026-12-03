package dev.optimized.mod.mixin.client;

import net.minecraft.client.gui.components.SplashRenderer;
import net.minecraft.client.resources.SplashManager;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Stage 1 smoke test: the title-screen splash is always "Forza Optimizer". Injecting at the head of
 * {@code getSplash()} replaces both the random pick and the date-based splashes, which live inside it.
 * The text goes through vanilla {@code literalSplash}, so it keeps the vanilla splash style.
 */
@Mixin(SplashManager.class)
abstract class SplashManagerMixin {
    @Shadow
    private static Component literalSplash(String text) {
        throw new AssertionError("Shadowed by Mixin");
    }

    @Inject(method = "getSplash", at = @At("HEAD"), cancellable = true)
    private void optimized$constantSplash(CallbackInfoReturnable<SplashRenderer> cir) {
        cir.setReturnValue(new SplashRenderer(literalSplash("Forza Optimizer")));
    }
}
