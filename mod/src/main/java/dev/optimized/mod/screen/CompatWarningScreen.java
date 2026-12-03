package dev.optimized.mod.screen;

import dev.optimized.mod.compat.ModCompat;
import dev.optimized.mod.config.Feature;
import dev.optimized.mod.lang.Lang;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.AlertScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.stream.Collectors;

/** Tells the player which other optimization mods were found and which of our features they replace. */
public final class CompatWarningScreen {
    private CompatWarningScreen() {
    }

    public static Screen create(Screen next) {
        String mods = String.join(", ", ModCompat.conflictingMods());
        String features = ModCompat.blockedFeatures().stream().map(Feature::title).collect(Collectors.joining(", "));
        return new AlertScreen(() -> Minecraft.getInstance().gui.setScreen(next), Lang.c("compat.title"),
                Lang.c("compat.message", mods, features), Lang.c("compat.ok"), true);
    }
}
