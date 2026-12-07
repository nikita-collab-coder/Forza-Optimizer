package dev.optimized.mod.mixin.common;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.optimized.mod.config.Feature;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Feature {@code fast_worldgen}: placing the ring structures (the 128 strongholds of a world) searches the biomes of
 * a 57 x 57 grid around each candidate position, on every world load. Vanilla samples the six climate noises point by
 * point there; the full-square search ({@code findClosest} false, every grid point visited) instead gets the resolver
 * vanilla uses for the biomes of a chunk ({@code createResolverForChunk}), which samples the same noises for the whole
 * grid at once. The search loop, its order and its random calls are vanilla's; only where the biome of a grid point
 * comes from changes. {@code -Doptimized.debug.verifyBiomeSearch} compares every grid point with the vanilla resolver.
 */
@Mixin(BiomeSource.class)
abstract class BiomeSourceGridSearchMixin {
    @Unique
    private static final boolean VERIFY = Boolean.getBoolean("optimized.debug.verifyBiomeSearch");
    @Unique
    private static final Logger LOGGER = LoggerFactory.getLogger("Optimized");

    @Shadow
    public abstract BiomeResolver createResolverForChunk(Climate.Sampler sampler, int minQuartX, int minQuartY, int minQuartZ,
                                                         int quartSizeX, int quartSizeY, int quartSizeZ);

    @WrapOperation(method = "findBiomeHorizontal(IIIIILjava/util/function/Predicate;Lnet/minecraft/util/RandomSource;ZLnet/minecraft/world/level/levelgen/RandomState;)Lcom/mojang/datafixers/util/Pair;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/biome/BiomeSource;createCachingResolver(Lnet/minecraft/world/level/levelgen/RandomState;)Lnet/minecraft/world/level/biome/BiomeResolver;"))
    private BiomeResolver optimized$gridResolver(BiomeSource source, RandomState randomState, Operation<BiomeResolver> original,
                                                 @Local(argsOnly = true, ordinal = 0) int originX, @Local(argsOnly = true, ordinal = 1) int originY,
                                                 @Local(argsOnly = true, ordinal = 2) int originZ, @Local(argsOnly = true, ordinal = 3) int searchRadius,
                                                 @Local(argsOnly = true, ordinal = 4) int skipSteps, @Local(argsOnly = true) boolean findClosest) {
        int radius = QuartPos.fromBlock(searchRadius);
        if (!Feature.FAST_WORLDGEN.enabled() || findClosest || skipSteps != 1 || radius < 0) {
            return original.call(source, randomState);
        }
        int size = 2 * radius + 1;
        int minX = QuartPos.fromBlock(originX) - radius;
        int quartY = QuartPos.fromBlock(originY);
        int minZ = QuartPos.fromBlock(originZ) - radius;
        Climate.Sampler sampler = randomState.createClimateSampler(SamplerContext.builder().enableCaches().build());
        BiomeResolver grid = this.createResolverForChunk(sampler, minX, quartY, minZ, size, 1, size);
        if (VERIFY) {
            optimized$verify(grid, original.call(source, randomState), minX, quartY, minZ, size);
        }
        return grid;
    }

    @Unique
    private static void optimized$verify(BiomeResolver grid, BiomeResolver vanilla, int minX, int quartY, int minZ, int size) {
        int differ = 0;
        for (int z = minZ; z < minZ + size; z++) {
            for (int x = minX; x < minX + size; x++) {
                Holder<Biome> expected = vanilla.getNoiseBiome(x, quartY, z);
                Holder<Biome> actual = grid.getNoiseBiome(x, quartY, z);
                if (!expected.equals(actual)) {
                    differ++;
                    LOGGER.error("Biome at quart {} {} {} differs from vanilla: {} instead of {}", x, quartY, z, actual.getRegisteredName(),
                            expected.getRegisteredName());
                }
            }
        }
        LOGGER.info("Biome search verified: {} points, {} differ", size * size, differ);
    }
}
