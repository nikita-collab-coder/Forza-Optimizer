package dev.optimized.mod.mixin.client;

import dev.optimized.mod.light.DynamicLights;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Feature {@code dynamic_lights}: collects the light sources once per client tick. */
@Mixin(Minecraft.class)
abstract class MinecraftDynamicLightsMixin {
    @Inject(method = "tick", at = @At("RETURN"))
    private void optimized$tickDynamicLights(CallbackInfo ci) {
        DynamicLights.tick((Minecraft) (Object) this);
    }
}
