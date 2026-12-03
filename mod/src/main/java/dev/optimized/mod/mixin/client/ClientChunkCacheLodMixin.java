package dev.optimized.mod.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.optimized.mod.config.Feature;
import dev.optimized.mod.lod.LodIngest;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Feature {@code lod}: every chunk the client receives is simplified for the distant terrain, and again when it is
 * unloaded if blocks changed while it was loaded (on the client only {@code setBlockState} marks a chunk unsaved), so
 * that those changes are kept.
 */
@Mixin(ClientChunkCache.class)
abstract class ClientChunkCacheLodMixin {
    @Shadow
    public abstract @Nullable LevelChunk getChunk(int x, int z, ChunkStatus targetStatus, boolean loadOrGenerate);

    @ModifyReturnValue(method = "replaceWithPacketData", at = @At("RETURN"))
    private @Nullable LevelChunk optimized$lodOnLoad(@Nullable LevelChunk chunk) {
        if (chunk != null && Feature.LOD.enabled()) {
            LodIngest.ingest(chunk);
        }
        return chunk;
    }

    @Inject(method = "drop", at = @At("HEAD"))
    private void optimized$lodOnUnload(ChunkPos pos, CallbackInfo ci) {
        if (Feature.LOD.enabled()) {
            LevelChunk chunk = this.getChunk(pos.x(), pos.z(), ChunkStatus.FULL, false);
            if (chunk != null && chunk.isUnsaved()) {
                LodIngest.ingest(chunk);
            }
        }
    }
}
