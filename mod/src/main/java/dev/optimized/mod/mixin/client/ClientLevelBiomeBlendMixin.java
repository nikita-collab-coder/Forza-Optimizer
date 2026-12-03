package dev.optimized.mod.mixin.client;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.optimized.mod.color.BiomeBlendCache;
import dev.optimized.mod.config.Feature;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.chunk.LevelChunk;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Feature {@code biome_blend}: see {@link BiomeBlendCache}. The epoch changes whenever the biomes a blend reads may
 * have changed: a level is created, a chunk arrives or gets new biomes (both end in {@code onChunkLoaded}, which
 * vanilla uses to drop its tint caches), a chunk is unloaded, or all tint caches are cleared (blend radius change).
 * The epoch and the per-thread caches are static: the constructor already loads chunks before instance fields of a
 * mixin would be initialised, and one counter for all levels also keeps a cache from serving another level.
 */
@Mixin(ClientLevel.class)
abstract class ClientLevelBiomeBlendMixin {
    /** {@code -Doptimized.debug.verifyTint}: compare every blended colour with the vanilla computation. */
    @Unique
    private static final boolean VERIFY = Boolean.getBoolean("optimized.debug.verifyTint");
    @Unique
    private static final Logger LOGGER = LoggerFactory.getLogger("Optimized");

    @Unique
    private static final AtomicInteger BIOME_EPOCH = new AtomicInteger();
    @Unique
    private static final ThreadLocal<BiomeBlendCache> BLEND_CACHE = ThreadLocal.withInitial(BiomeBlendCache::new);

    @WrapMethod(method = "calculateBlockTint")
    private int optimized$blendOnce(BlockPos pos, ColorResolver resolver, Operation<Integer> original) {
        int radius = Minecraft.getInstance().options.biomeBlendRadius().get();
        if (!Feature.BIOME_BLEND.enabled() || radius == 0) {
            return original.call(pos, resolver);
        }
        int color = BLEND_CACHE.get().blend((ClientLevel) (Object) this, pos, resolver, radius, BIOME_EPOCH.get());
        if (VERIFY) {
            int expected = original.call(pos, resolver);
            if (expected != color) {
                LOGGER.error("Biome blend mismatch at {}: {} instead of {}", pos, Integer.toHexString(color), Integer.toHexString(expected));
            }
        }
        return color;
    }

    @Inject(method = "<init>", at = @At("TAIL"))
    private void optimized$levelCreated(CallbackInfo ci) {
        BIOME_EPOCH.incrementAndGet();
    }

    @Inject(method = "onChunkLoaded", at = @At("HEAD"))
    private void optimized$biomesLoaded(ChunkPos pos, CallbackInfo ci) {
        BIOME_EPOCH.incrementAndGet();
    }

    @Inject(method = "unload", at = @At("HEAD"))
    private void optimized$biomesUnloaded(LevelChunk chunk, CallbackInfo ci) {
        BIOME_EPOCH.incrementAndGet();
    }

    @Inject(method = "clearTintCaches", at = @At("HEAD"))
    private void optimized$biomesCleared(CallbackInfo ci) {
        BIOME_EPOCH.incrementAndGet();
    }
}
