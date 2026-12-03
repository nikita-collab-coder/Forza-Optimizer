package dev.optimized.mod.mixin.client;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.optimized.mod.access.SectionLightCache;
import net.minecraft.client.renderer.block.BlockModelLighter;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Arrays;

/**
 * Feature {@code light_cache}: while a section is built, vanilla caches light and shade per position in two LRU hash
 * maps of 100 entries. Blocks are visited x-first, so the neighbours of the previous z row (256 blocks back) are
 * always evicted and every light value is looked up in the light engine several times, plus the map upkeep. Here the
 * section and a one block border (18³) get flat arrays: each position is computed once per build, with the vanilla
 * getters, and only while vanilla caching is enabled. Positions outside that box keep the vanilla maps.
 */
@Mixin(BlockModelLighter.Cache.class)
abstract class BlockModelLighterCacheMixin implements SectionLightCache {
    @Unique
    private static final int SIZE = 18;
    /** {@code -Doptimized.debug.verifyLight}: compare every cached answer with a fresh vanilla lookup. */
    @Unique
    private static final boolean VERIFY = Boolean.getBoolean("optimized.debug.verifyLight");
    @Unique
    private static final Logger LOGGER = LoggerFactory.getLogger("Optimized");

    @Shadow
    private boolean enabled;
    @Shadow
    @Final
    private LightCoordsUtil.BrightnessGetter cachedBrightnessGetter;

    @Unique
    private boolean optimized$active;
    @Unique
    private int optimized$originX;
    @Unique
    private int optimized$originY;
    @Unique
    private int optimized$originZ;
    @Unique
    private int optimized$stamp;
    @Unique
    private int[] optimized$light;
    @Unique
    private int[] optimized$lightStamps;
    @Unique
    private float[] optimized$shade;
    @Unique
    private int[] optimized$shadeStamps;
    @Unique
    private LightCoordsUtil.BrightnessGetter optimized$sectionGetter;

    @Override
    public void optimized$beginSection(int minX, int minY, int minZ) {
        if (this.optimized$light == null) {
            int volume = SIZE * SIZE * SIZE;
            this.optimized$light = new int[volume];
            this.optimized$lightStamps = new int[volume];
            this.optimized$shade = new float[volume];
            this.optimized$shadeStamps = new int[volume];
            this.optimized$sectionGetter = this::optimized$packedBrightness;
        }
        if (this.optimized$stamp == Integer.MAX_VALUE) {
            Arrays.fill(this.optimized$lightStamps, 0);
            Arrays.fill(this.optimized$shadeStamps, 0);
            this.optimized$stamp = 0;
        }
        this.optimized$stamp++;
        this.optimized$originX = minX - 1;
        this.optimized$originY = minY - 1;
        this.optimized$originZ = minZ - 1;
        this.optimized$active = true;
    }

    @Inject(method = "disable", at = @At("HEAD"))
    private void optimized$endSection(CallbackInfo ci) {
        this.optimized$active = false;
    }

    @ModifyArg(method = "getLightCoords", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/util/LightCoordsUtil;getLightCoords(Lnet/minecraft/util/LightCoordsUtil$BrightnessGetter;Lnet/minecraft/world/level/BlockAndLightGetter;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;)I"),
            index = 0)
    private LightCoordsUtil.BrightnessGetter optimized$useSectionGetter(LightCoordsUtil.BrightnessGetter getter) {
        return this.optimized$active && this.enabled ? this.optimized$sectionGetter : getter;
    }

    @WrapMethod(method = "getShadeBrightness")
    private float optimized$sectionShade(BlockState state, BlockAndTintGetter level, BlockPos pos, Operation<Float> original) {
        int index = this.optimized$active && this.enabled ? this.optimized$index(pos) : -1;
        if (index < 0) {
            return original.call(state, level, pos);
        }
        if (this.optimized$shadeStamps[index] == this.optimized$stamp) {
            float cached = this.optimized$shade[index];
            if (VERIFY && Float.compare(cached, state.getShadeBrightness(level, pos)) != 0) {
                LOGGER.error("Section shade cache mismatch at {}", pos);
            }
            return cached;
        }
        float brightness = state.getShadeBrightness(level, pos);
        this.optimized$shade[index] = brightness;
        this.optimized$shadeStamps[index] = this.optimized$stamp;
        return brightness;
    }

    @Unique
    private int optimized$packedBrightness(net.minecraft.world.level.BlockAndLightGetter level, BlockPos pos) {
        int index = this.optimized$index(pos);
        if (index < 0) {
            return this.cachedBrightnessGetter.packedBrightness(level, pos);
        }
        if (this.optimized$lightStamps[index] == this.optimized$stamp) {
            int cached = this.optimized$light[index];
            if (VERIFY && cached != LightCoordsUtil.BrightnessGetter.DEFAULT.packedBrightness(level, pos)) {
                LOGGER.error("Section light cache mismatch at {}", pos);
            }
            return cached;
        }
        int value = LightCoordsUtil.BrightnessGetter.DEFAULT.packedBrightness(level, pos);
        this.optimized$light[index] = value;
        this.optimized$lightStamps[index] = this.optimized$stamp;
        return value;
    }

    /** Array index of a position in the section box, or -1 outside it. */
    @Unique
    private int optimized$index(BlockPos pos) {
        int x = pos.getX() - this.optimized$originX;
        int y = pos.getY() - this.optimized$originY;
        int z = pos.getZ() - this.optimized$originZ;
        if ((x | y | z) < 0 || x >= SIZE || y >= SIZE || z >= SIZE) {
            return -1;
        }
        return (z * SIZE + y) * SIZE + x;
    }
}
