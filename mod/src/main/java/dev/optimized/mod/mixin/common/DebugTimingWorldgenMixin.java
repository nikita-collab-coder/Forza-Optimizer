package dev.optimized.mod.mixin.common;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.optimized.mod.server.ServerTimings;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.material.rule.MaterialRule;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

/**
 * {@code -Doptimized.debug.timing}: average processor time per chunk (of the generating thread, so other threads
 * competing for the cores do not count) of the terrain fill ({@code doFill}) and the surface rules
 * ({@code buildSurface}) of new chunks, logged every {@value #REPORT_EVERY} chunks.
 */
@Mixin(NoiseBasedChunkGenerator.class)
abstract class DebugTimingWorldgenMixin {
    @Unique
    private static final Logger optimized$LOGGER = LoggerFactory.getLogger("Optimized");
    @Unique
    private static final int REPORT_EVERY = 200;
    @Unique
    private static final AtomicLong optimized$fillNanos = new AtomicLong();
    @Unique
    private static final AtomicLong optimized$surfaceNanos = new AtomicLong();
    @Unique
    private static final AtomicLong optimized$chunks = new AtomicLong();
    @Unique
    private static final ThreadMXBean optimized$THREADS = ManagementFactory.getThreadMXBean();

    @WrapMethod(method = "doFill")
    private void optimized$timeFill(NoiseChunk noiseChunk, ChunkAccess chunk, Operation<Void> original) {
        long start = optimized$THREADS.getCurrentThreadCpuTime();
        original.call(noiseChunk, chunk);
        if (ServerTimings.ENABLED) {
            optimized$fillNanos.addAndGet(optimized$THREADS.getCurrentThreadCpuTime() - start);
        }
    }

    @WrapMethod(method = "buildSurface(Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/world/level/levelgen/NoiseChunk;Lnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/biome/BiomeManager;Ljava/util/Set;Lnet/minecraft/world/level/levelgen/material/rule/MaterialRule;)V")
    private void optimized$timeSurface(ChunkAccess chunk, NoiseChunk noiseChunk, RandomState randomState, BiomeManager biomeManager,
                                       Set<Holder<Biome>> possibleBiomes, MaterialRule materialRule, Operation<Void> original) {
        long start = optimized$THREADS.getCurrentThreadCpuTime();
        original.call(chunk, noiseChunk, randomState, biomeManager, possibleBiomes, materialRule);
        if (!ServerTimings.ENABLED) {
            return;
        }
        long surface = optimized$surfaceNanos.addAndGet(optimized$THREADS.getCurrentThreadCpuTime() - start);
        long chunks = optimized$chunks.incrementAndGet();
        if (chunks % REPORT_EVERY == 0) {
            optimized$LOGGER.info("Worldgen over {} chunks: doFill {} ms/chunk, buildSurface {} ms/chunk", chunks,
                    String.format("%.2f", optimized$fillNanos.get() / 1e6 / chunks), String.format("%.2f", surface / 1e6 / chunks));
        }
    }
}
