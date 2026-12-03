package dev.optimized.mod.mixin.client;

import dev.optimized.mod.compat.ModCompat;
import dev.optimized.mod.screen.CompatWarningScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Shows the warning about other optimization mods ({@link ModCompat}) once, when the title screen first opens. */
@Mixin(TitleScreen.class)
abstract class TitleScreenCompatMixin {
    @Inject(method = "init", at = @At("TAIL"))
    private void optimized$compatWarning(CallbackInfo ci) {
        if (ModCompat.takeWarning()) {
            TitleScreen self = (TitleScreen) (Object) this;
            // opened after this init has finished, not from inside it
            Minecraft.getInstance().execute(() -> Minecraft.getInstance().gui.setScreen(CompatWarningScreen.create(self)));
        }
    }
}
