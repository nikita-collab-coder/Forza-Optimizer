package dev.optimized.mod.mixin.client;

import com.llamalad7.mixinextras.sugar.Local;
import dev.optimized.mod.lang.Lang;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.server.packs.resources.ResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.Map;

/**
 * Adds the mod's texts that the game itself translates (the zoom key and its category in Controls) to the loaded
 * language. Needed because neither loader adds a mod's own language files to the game's resources.
 */
@Mixin(ClientLanguage.class)
abstract class ClientLanguageMixin {
    @Inject(method = "loadFrom", at = @At(value = "INVOKE", target = "Ljava/util/Map;copyOf(Ljava/util/Map;)Ljava/util/Map;"))
    private static void optimized$addModTexts(ResourceManager resourceManager, List<String> languageStack, boolean defaultRightToLeft,
                                              CallbackInfoReturnable<ClientLanguage> cir, @Local Map<String, String> translations) {
        for (String languageCode : languageStack) { // later languages override earlier ones, as for the game's own files
            Lang.gameTexts(languageCode).forEach(translations::put);
        }
    }
}
