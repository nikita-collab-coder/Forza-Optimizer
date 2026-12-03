package dev.optimized.mod.mixin.client;

import dev.optimized.mod.config.Feature;
import dev.optimized.mod.lod.LodStore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Feature {@code lod}: switches the distant terrain data with the world and dimension (and saves it on leaving). */
@Mixin(Minecraft.class)
abstract class MinecraftLodMixin {
    @Inject(method = "updateLevelInEngines(Lnet/minecraft/client/multiplayer/ClientLevel;Z)V", at = @At("HEAD"))
    private void optimized$switchLodStore(@Nullable ClientLevel level, boolean stopSound, CallbackInfo ci) {
        LodStore.switchTo(Feature.LOD.enabled() ? level : null);
    }
}
