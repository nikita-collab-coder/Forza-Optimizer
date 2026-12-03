package dev.optimized.mod.mixin.client;

import net.minecraft.world.level.biome.BiomeManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Feature {@code biome_blend}: the zoom seed, so the blend cache can keep each quart's fiddle offsets. */
@Mixin(BiomeManager.class)
public interface BiomeManagerAccessor {
    @Accessor("biomeZoomSeed")
    long optimized$zoomSeed();
}
