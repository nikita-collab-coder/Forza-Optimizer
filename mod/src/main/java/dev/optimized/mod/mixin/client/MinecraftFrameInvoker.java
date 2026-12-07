package dev.optimized.mod.mixin.client;

import com.mojang.blaze3d.platform.SDLEventHandler;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Feature {@code fast_quit}: draws frames while waiting for a background save, like vanilla's own wait. */
@Mixin(Minecraft.class)
public interface MinecraftFrameInvoker {
    @Accessor("sdlEventHandler")
    SDLEventHandler optimized$sdlEventHandler();

    @Invoker("renderFrame")
    void optimized$renderFrame(boolean advanceGameTime);
}
