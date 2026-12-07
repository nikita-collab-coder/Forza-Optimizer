package dev.optimized.mod.mixin.client;

import dev.optimized.mod.zoom.Zoom;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Arrays;

/** Adds the zoom key to the game's key list before the options file is read, so it shows in Controls and is saved. */
@Mixin(Options.class)
abstract class OptionsZoomKeyMixin {
    @Shadow
    @Final
    @Mutable
    public KeyMapping[] keyMappings;

    @Inject(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Options;load()V"))
    private void optimized$addZoomKey(CallbackInfo ci) {
        KeyMapping[] keys = Arrays.copyOf(this.keyMappings, this.keyMappings.length + 1);
        keys[keys.length - 1] = Zoom.KEY;
        this.keyMappings = keys;
    }
}
