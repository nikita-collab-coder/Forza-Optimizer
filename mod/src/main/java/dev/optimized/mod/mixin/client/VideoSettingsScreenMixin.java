package dev.optimized.mod.mixin.client;

import dev.optimized.mod.config.OptimizedConfig;
import dev.optimized.mod.lang.Lang;
import dev.optimized.mod.screen.OptimizedSettingsScreen;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.client.gui.screens.options.VideoSettingsScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Adds a "Forza Optimizer: <preset>" button at the top of Video Settings, opening {@link OptimizedSettingsScreen}. */
@Mixin(VideoSettingsScreen.class)
abstract class VideoSettingsScreenMixin extends OptionsSubScreen {
    private VideoSettingsScreenMixin(Screen lastScreen, Options options, Component title) {
        super(lastScreen, options, title);
    }

    @Inject(method = "addOptions", at = @At("HEAD"))
    private void optimized$addSettingsButton(CallbackInfo ci) {
        if (this.list != null) {
            Screen self = this;
            this.list.addBig(Button.builder(Lang.c("video.button", OptimizedConfig.preset().title()),
                    button -> this.minecraft.gui.setScreen(new OptimizedSettingsScreen(self))).width(310).build());
        }
    }
}
