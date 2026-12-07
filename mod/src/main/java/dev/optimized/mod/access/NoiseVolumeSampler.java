package dev.optimized.mod.access;

import dev.optimized.mod.worldgen.NoiseRows;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;

/**
 * Implemented on {@code PerlinNoise} by a mixin (feature {@code fast_worldgen}): the volume loop of
 * {@code PerlinNoise.addToVolume} with the per-row values given in {@code rows}, so that {@code SmearedPerlinNoise}
 * (which only differs in those values) shares it.
 */
public interface NoiseVolumeSampler {
    void optimized$addRows(DensityBuffer buffer, DensityVolume volume, double xzScale, float amplitude, NoiseRows rows);
}
