package dev.optimized.mod.mixin.client;

import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Debug chunk-loading statistics (see {@link dev.optimized.mod.render.DebugTimings}). */
@Mixin(LevelRenderer.class)
public interface DebugLevelRendererAccessor {
    @Accessor("sectionRenderDispatcher")
    @Nullable SectionRenderDispatcher optimized$sectionRenderDispatcher();
}
