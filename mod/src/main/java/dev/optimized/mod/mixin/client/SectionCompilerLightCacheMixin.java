package dev.optimized.mod.mixin.client;

import com.mojang.blaze3d.vertex.VertexSorting;
import dev.optimized.mod.access.SectionLightCache;
import dev.optimized.mod.config.Feature;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.client.renderer.SectionBufferBuilderPack;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import net.minecraft.core.SectionPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Feature {@code light_cache}: tells this thread's light cache which section is being built (see BlockModelLighterCacheMixin). */
@Mixin(SectionCompiler.class)
abstract class SectionCompilerLightCacheMixin {
    @Inject(method = "compile", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/block/BlockModelLighter;enableCaching()V", shift = At.Shift.AFTER))
    private void optimized$beginLightCache(SectionPos sectionPos, RenderSectionRegion region, VertexSorting vertexSorting,
                                           SectionBufferBuilderPack builders, CallbackInfoReturnable<SectionCompiler.Results> cir) {
        if (Feature.LIGHT_CACHE.enabled()) {
            ((SectionLightCache) BlockModelLighterAccessor.optimized$cache().get())
                    .optimized$beginSection(sectionPos.minBlockX(), sectionPos.minBlockY(), sectionPos.minBlockZ());
        }
    }
}
