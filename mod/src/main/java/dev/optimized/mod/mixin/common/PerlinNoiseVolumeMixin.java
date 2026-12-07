package dev.optimized.mod.mixin.common;

import dev.optimized.mod.access.NoiseVolumeSampler;
import dev.optimized.mod.config.Feature;
import dev.optimized.mod.worldgen.NoiseRows;
import dev.optimized.mod.worldgen.NoiseVerifier;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.synth.GradientNoise;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Feature {@code fast_worldgen}: {@code PerlinNoise.addToVolume}, the octave loop behind most of the terrain noise,
 * computes {@code wrap(blockY * yScale) + offsetY}, its floor, the relative Y and its smoothstep for every sample,
 * although they only depend on the Y index; a volume of 5 x 49 x 5 corners repeats them 25 times. Here they are
 * computed once per call ({@link NoiseRows}) and the loop below is vanilla's with those values read from the arrays:
 * the same float operations on the same operands, so the density values are bit-identical.
 */
@Mixin(PerlinNoise.class)
abstract class PerlinNoiseVolumeMixin extends GradientNoise implements NoiseVolumeSampler {
    private PerlinNoiseVolumeMixin(RandomSource random) {
        super(random);
    }

    @Inject(method = "addToVolume", at = @At("HEAD"), cancellable = true)
    private void optimized$addToVolume(DensityBuffer buffer, DensityVolume volume, double xzScale, double yScale, float amplitude, CallbackInfo ci) {
        if (!Feature.FAST_WORLDGEN.enabled()) {
            return;
        }
        NoiseRows rows = NoiseRows.get(volume.sizeY());
        for (int indexY = 0; indexY < volume.sizeY(); indexY++) {
            double y = wrap(volume.blockY(indexY) * yScale) + this.offsetY;
            int floorY = Mth.floor(y);
            float relativeY = (float) (y - floorY);
            rows.floorY[indexY] = floorY;
            rows.alphaY[indexY] = Mth.smoothstep(relativeY);
            rows.lerpY[indexY] = relativeY;
        }
        if (NoiseVerifier.ENABLED) {
            this.optimized$addRows(NoiseVerifier.expectFrom(buffer, volume), volume, xzScale, amplitude, rows);
            return; // vanilla fills the buffer, compared at RETURN
        }
        this.optimized$addRows(buffer, volume, xzScale, amplitude, rows);
        ci.cancel();
    }

    @Inject(method = "addToVolume", at = @At("RETURN"))
    private void optimized$verify(DensityBuffer buffer, DensityVolume volume, double xzScale, double yScale, float amplitude, CallbackInfo ci) {
        if (NoiseVerifier.ENABLED && Feature.FAST_WORLDGEN.enabled()) {
            NoiseVerifier.compare(buffer, volume);
        }
    }

    @Override
    public void optimized$addRows(DensityBuffer buffer, DensityVolume volume, double xzScale, float amplitude, NoiseRows rows) {
        int[] floorYs = rows.floorY;
        float[] alphaYs = rows.alphaY;
        float[] lerpYs = rows.lerpY;
        int sizeY = volume.sizeY();
        float d000xz = 0.0F;
        float d100xz = 0.0F;
        float d010xz = 0.0F;
        float d110xz = 0.0F;
        float d001xz = 0.0F;
        float d101xz = 0.0F;
        float d011xz = 0.0F;
        float d111xz = 0.0F;
        float g000y = 0.0F;
        float g100y = 0.0F;
        float g010y = 0.0F;
        float g110y = 0.0F;
        float g001y = 0.0F;
        float g101y = 0.0F;
        float g011y = 0.0F;
        float g111y = 0.0F;
        int index = 0;

        for (int indexZ = 0; indexZ < volume.sizeZ(); indexZ++) {
            double z = wrap(volume.blockZ(indexZ) * xzScale) + this.offsetZ;
            int floorZ = Mth.floor(z);
            float relativeZ = (float) (z - floorZ);
            float alphaZ = Mth.smoothstep(relativeZ);

            for (int indexX = 0; indexX < volume.sizeX(); indexX++) {
                double x = wrap(volume.blockX(indexX) * xzScale) + this.offsetX;
                int floorX = Mth.floor(x);
                float relativeX = (float) (x - floorX);
                int x0 = this.permute(floorX);
                int x1 = this.permute(floorX + 1);
                float alphaX = Mth.smoothstep(relativeX);
                int lastFloorY = Integer.MIN_VALUE;

                for (int indexY = 0; indexY < sizeY; indexY++) {
                    int floorY = floorYs[indexY];
                    float relativeY = lerpYs[indexY];
                    if (lastFloorY != floorY) {
                        int xy00 = this.permute(x0 + floorY);
                        int xy01 = this.permute(x0 + floorY + 1);
                        int xy10 = this.permute(x1 + floorY);
                        int xy11 = this.permute(x1 + floorY + 1);
                        Gradient g000 = this.permuteToGrad(xy00 + floorZ);
                        d000xz = g000.dotXz(relativeX, relativeZ);
                        g000y = g000.y();
                        Gradient g100 = this.permuteToGrad(xy10 + floorZ);
                        d100xz = g100.dotXz(relativeX - 1.0F, relativeZ);
                        g100y = g100.y();
                        Gradient g010 = this.permuteToGrad(xy01 + floorZ);
                        d010xz = g010.dotXz(relativeX, relativeZ);
                        g010y = g010.y();
                        Gradient g110 = this.permuteToGrad(xy11 + floorZ);
                        d110xz = g110.dotXz(relativeX - 1.0F, relativeZ);
                        g110y = g110.y();
                        Gradient g001 = this.permuteToGrad(xy00 + floorZ + 1);
                        d001xz = g001.dotXz(relativeX, relativeZ - 1.0F);
                        g001y = g001.y();
                        Gradient g101 = this.permuteToGrad(xy10 + floorZ + 1);
                        d101xz = g101.dotXz(relativeX - 1.0F, relativeZ - 1.0F);
                        g101y = g101.y();
                        Gradient g011 = this.permuteToGrad(xy01 + floorZ + 1);
                        d011xz = g011.dotXz(relativeX, relativeZ - 1.0F);
                        g011y = g011.y();
                        Gradient g111 = this.permuteToGrad(xy11 + floorZ + 1);
                        d111xz = g111.dotXz(relativeX - 1.0F, relativeZ - 1.0F);
                        g111y = g111.y();
                        lastFloorY = floorY;
                    }

                    buffer.addTo(
                            index,
                            amplitude
                                    * Mth.lerp3(
                                    alphaX,
                                    alphaYs[indexY],
                                    alphaZ,
                                    d000xz + g000y * relativeY,
                                    d100xz + g100y * relativeY,
                                    d010xz + g010y * (relativeY - 1.0F),
                                    d110xz + g110y * (relativeY - 1.0F),
                                    d001xz + g001y * relativeY,
                                    d101xz + g101y * relativeY,
                                    d011xz + g011y * (relativeY - 1.0F),
                                    d111xz + g111y * (relativeY - 1.0F)
                            )
                    );
                    index++;
                }
            }
        }
    }
}
