package dev.optimized.mod.mixin.client;

import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Deque;

/** Debug chunk-loading statistics (see {@link dev.optimized.mod.render.DebugTimings}). */
@Mixin(ClientLevel.class)
public interface DebugClientLevelAccessor {
    @Accessor("lightUpdateQueue")
    Deque<Runnable> optimized$lightUpdateQueue();
}
