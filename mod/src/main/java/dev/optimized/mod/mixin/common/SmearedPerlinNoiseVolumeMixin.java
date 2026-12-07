package dev.optimized.mod.mixin.common;

import dev.optimized.mod.access.NoiseVolumeSampler;
import dev.optimized.mod.config.Feature;
import dev.optimized.mod.worldgen.NoiseRows;
import dev.optimized.mod.worldgen.NoiseVerifier;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;
import net.minecraft.world.level.levelgen.synth.SmearedPerlinNoise;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Feature {@code fast_worldgen}: the smeared octaves (the old-style terrain noise) differ from {@code PerlinNoise} only
 * in the relative Y they interpolate with ({@code relativeY - computeFudgeY(...)}), which also depends on the Y index
 * alone. It is computed once per call like the other per-row values and the shared loop of
 * {@link PerlinNoiseVolumeMixin} runs with it; the values are bit-identical to vanilla's. (The class is deprecated in
 * the game but still samples the overworld terrain noise.)
 */
@SuppressWarnings("deprecation")
@Mixin(SmearedPerlinNoise.class)
abstract class SmearedPerlinNoiseVolumeMixin extends PerlinNoise {
    private SmearedPerlinNoiseVolumeMixin(RandomSource random) {
        super(random);
    }

    @Shadow
    private double computeFudgeY(double originalY, double relativeY) {
        throw new AssertionError("shadowed");
    }

    @Inject(method = "addToVolume", at = @At("HEAD"), cancellable = true)
    private void optimized$addToVolume(DensityBuffer buffer, DensityVolume volume, double xzScale, double yScale, float amplitude, CallbackInfo ci) {
        if (!Feature.FAST_WORLDGEN.enabled()) {
            return;
        }
        NoiseRows rows = NoiseRows.get(volume.sizeY());
        for (int indexY = 0; indexY < volume.sizeY(); indexY++) {
            double originalY = volume.blockY(indexY) * yScale;
            double y = wrap(originalY) + this.offsetY;
            int floorY = Mth.floor(y);
            double relativeY = y - floorY;
            rows.floorY[indexY] = floorY;
            rows.alphaY[indexY] = Mth.smoothstep((float) relativeY);
            rows.lerpY[indexY] = (float) (relativeY - this.computeFudgeY(originalY, relativeY));
        }
        if (NoiseVerifier.ENABLED) {
            ((NoiseVolumeSampler) this).optimized$addRows(NoiseVerifier.expectFrom(buffer, volume), volume, xzScale, amplitude, rows);
            return; // vanilla fills the buffer, compared at RETURN
        }
        ((NoiseVolumeSampler) this).optimized$addRows(buffer, volume, xzScale, amplitude, rows);
        ci.cancel();
    }

    @Inject(method = "addToVolume", at = @At("RETURN"))
    private void optimized$verify(DensityBuffer buffer, DensityVolume volume, double xzScale, double yScale, float amplitude, CallbackInfo ci) {
        if (NoiseVerifier.ENABLED && Feature.FAST_WORLDGEN.enabled()) {
            NoiseVerifier.compare(buffer, volume);
        }
    }
}
