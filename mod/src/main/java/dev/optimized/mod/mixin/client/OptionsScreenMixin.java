package dev.optimized.mod.mixin.client;

import com.llamalad7.mixinextras.sugar.Local;
import dev.optimized.mod.lang.Lang;
import dev.optimized.mod.screen.OptimizedSettingsScreen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Puts an "Optimizer…" button across the top of the Options grid, opening {@link OptimizedSettingsScreen}. */
@Mixin(OptionsScreen.class)
abstract class OptionsScreenMixin extends Screen {
    /** Two grid cells of 150 px plus the 4 px padding on each side of the gap between them. */
    private static final int FULL_ROW_WIDTH = 308;

    private OptionsScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/client/gui/screens/options/OptionsScreen;openScreenButton(Lnet/minecraft/network/chat/Component;Ljava/util/function/Supplier;)Lnet/minecraft/client/gui/components/Button;"))
    private void optimized$addOptimizerButton(CallbackInfo ci, @Local GridLayout.RowHelper helper) {
        Screen self = this;
        helper.addChild(Button.builder(Lang.c("options.button"),
                button -> this.minecraft.gui.setScreen(new OptimizedSettingsScreen(self))).width(FULL_ROW_WIDTH).build(), 2);
    }
}
