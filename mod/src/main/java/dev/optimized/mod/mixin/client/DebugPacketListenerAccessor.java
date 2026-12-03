package dev.optimized.mod.mixin.client;

import net.minecraft.client.multiplayer.ChunkBatchSizeCalculator;
import net.minecraft.client.multiplayer.ClientPacketListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Debug chunk-loading statistics (see {@link dev.optimized.mod.render.DebugTimings}). */
@Mixin(ClientPacketListener.class)
public interface DebugPacketListenerAccessor {
    @Accessor("chunkBatchSizeCalculator")
    ChunkBatchSizeCalculator optimized$chunkBatchSizeCalculator();
}
