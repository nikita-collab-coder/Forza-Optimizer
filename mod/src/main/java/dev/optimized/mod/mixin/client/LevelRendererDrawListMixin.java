package dev.optimized.mod.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.optimized.mod.access.SectionSliceCache;
import dev.optimized.mod.config.Feature;
import dev.optimized.mod.render.ChunkCommandImage;
import dev.optimized.mod.render.ChunkDrawListCache;
import dev.optimized.mod.render.Layers;
import dev.optimized.mod.render.TerrainBufferGeneration;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.client.renderer.DynamicGpuData;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.chunk.SectionMesh;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.client.renderer.state.OptionsRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.Map;

/**
 * Chunk draw lists (Sodium-style render list reuse), feature {@code chunk_draw_lists}:
 * <ul>
 *   <li>if visible sections, their meshes and the terrain buffers are unchanged since the last frame, the previous
 *       lists are reused ({@link ChunkDrawListCache});</li>
 *   <li>when they must be rebuilt, layers without geometry skip the two buffer-map lookups (vanilla discards them
 *       anyway), slices are cached per mesh, and the layer array is not cloned per section.</li>
 * </ul>
 * The produced lists are identical to vanilla's.
 */
@Mixin(LevelRenderer.class)
abstract class LevelRendererDrawListMixin {
    @Shadow
    @Final
    private ObjectArrayList<SectionRenderDispatcher.RenderSection> visibleSections;

    @Shadow
    private @Nullable SectionRenderDispatcher sectionRenderDispatcher;

    @Shadow
    @Final
    private OptionsRenderState optionsRenderState;

    @Shadow
    @Final
    private LevelRenderState levelRenderState;

    // Created lazily: Mixin does not merge field initialisers into LevelRenderer's constructor (verified with
    // -Dmixin.debug.export), so no mixin field here relies on an initialiser.
    @Unique
    private ChunkDrawListCache optimized$drawLists;

    @Unique
    private long optimized$generationAtStart;

    @Unique
    private boolean optimized$verifyThisFrame;

    @Unique
    private long optimized$frames;

    @Unique
    private static final org.slf4j.Logger OPTIMIZED$LOGGER = org.slf4j.LoggerFactory.getLogger("Optimized");

    @Unique
    private ChunkDrawListCache optimized$cache() {
        ChunkDrawListCache cache = this.optimized$drawLists;
        if (cache == null) {
            cache = new ChunkDrawListCache();
            this.optimized$drawLists = cache;
        }
        return cache;
    }

    @Inject(method = "extractSectionDrawGroups", at = @At("HEAD"), cancellable = true)
    private void optimized$reuseDrawLists(boolean respectTranslucentOrder, List<DynamicGpuData.ChunkSectionInfo> sectionInfos,
                                          Map<ChunkSectionLayer, List<Object>> drawGroups, CallbackInfoReturnable<Integer> cir) {
        SectionRenderDispatcher dispatcher = this.sectionRenderDispatcher;
        if (dispatcher == null || !Feature.CHUNK_DRAW_LISTS.enabled()) {
            this.optimized$cache().invalidate();
            ChunkCommandImage.setFrameVersion(-1L);
            return;
        }
        dispatcher.lock();
        try {
            long generation = TerrainBufferGeneration.current();
            this.optimized$generationAtStart = generation;
            this.optimized$verifyThisFrame = false;
            if (ChunkDrawListCache.VERIFY && ++this.optimized$frames % 100 == 0) {
                StringBuilder misses = new StringBuilder();
                for (int i = 0; i < ChunkDrawListCache.MISS_REASONS.length; i++) {
                    misses.append(ChunkDrawListCache.MISS_REASONS[i]).append('=').append(this.optimized$cache().missReasons[i]).append(' ');
                }
                OPTIMIZED$LOGGER.info("Chunk draw list cache after {} frames: hits={} misses: {}", this.optimized$frames,
                        this.optimized$cache().verifiedHits(), misses);
            }
            if (this.optimized$cache().matches(respectTranslucentOrder, this.visibleSections, generation,
                    ChunkDrawListCache.cameraKey(this.levelRenderState.cameraRenderState.pos))) {
                if (ChunkDrawListCache.VERIFY) {
                    this.optimized$verifyThisFrame = true; // let vanilla build it, compare at RETURN
                    return;
                }
                long fadeDuration = Util.toMillis(this.optionsRenderState.chunkSectionFadeInTime);
                cir.setReturnValue(this.optimized$cache().fill(sectionInfos, drawGroups, Util.getMillis(), fadeDuration));
                ChunkCommandImage.setFrameVersion(this.optimized$cache().version());
            }
        } finally {
            dispatcher.unlock();
        }
    }

    @Inject(method = "extractSectionDrawGroups", at = @At("RETURN"))
    private void optimized$captureDrawLists(boolean respectTranslucentOrder, List<DynamicGpuData.ChunkSectionInfo> sectionInfos,
                                            Map<ChunkSectionLayer, List<Object>> drawGroups, CallbackInfoReturnable<Integer> cir) {
        SectionRenderDispatcher dispatcher = this.sectionRenderDispatcher;
        if (dispatcher == null || !Feature.CHUNK_DRAW_LISTS.enabled()) {
            return;
        }
        dispatcher.lock();
        try {
            if (this.optimized$verifyThisFrame) {
                long fadeDuration = Util.toMillis(this.optionsRenderState.chunkSectionFadeInTime);
                String problem = this.optimized$cache().verify(sectionInfos, drawGroups, cir.getReturnValueI(), Util.getMillis(), fadeDuration);
                if (problem != null) {
                    OPTIMIZED$LOGGER.error("Chunk draw list cache mismatch: {}", problem);
                }
                long hits = this.optimized$cache().verifiedHits();
                if (hits % 100 == 0) {
                    OPTIMIZED$LOGGER.info("Chunk draw list cache verified {} hits, {} mismatches", hits, this.optimized$cache().mismatches());
                }
            }
            this.optimized$cache().capture(respectTranslucentOrder, this.visibleSections, this.optimized$generationAtStart,
                    ChunkDrawListCache.cameraKey(this.levelRenderState.cameraRenderState.pos),
                    TerrainBufferGeneration.current(), sectionInfos, drawGroups, cir.getReturnValueI());
            ChunkCommandImage.setFrameVersion(this.optimized$cache().version());
        } finally {
            dispatcher.unlock();
        }
    }

    @WrapOperation(method = "extractSectionDrawGroups", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/chunk/ChunkSectionLayer;values()[Lnet/minecraft/client/renderer/chunk/ChunkSectionLayer;"))
    private ChunkSectionLayer[] optimized$sharedLayers(Operation<ChunkSectionLayer[]> original) {
        return Feature.CHUNK_DRAW_LISTS.enabled() ? Layers.all() : original.call();
    }

    @WrapOperation(method = "extractSectionDrawGroups", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher;getRenderSectionSlice(Lnet/minecraft/client/renderer/chunk/SectionMesh;Lnet/minecraft/client/renderer/chunk/ChunkSectionLayer;)Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher$RenderSectionBufferSlice;"))
    private SectionRenderDispatcher.@Nullable RenderSectionBufferSlice optimized$cachedSlice(
            SectionRenderDispatcher dispatcher, SectionMesh mesh, ChunkSectionLayer layer,
            Operation<SectionRenderDispatcher.RenderSectionBufferSlice> original) {
        if (!Feature.CHUNK_DRAW_LISTS.enabled()) {
            return original.call(dispatcher, mesh, layer);
        }
        if (mesh.getSectionDraw(layer) == null) {
            return null; // vanilla skips layers without a draw, whatever the slice is
        }
        if (!(mesh instanceof SectionSliceCache cache)) {
            return original.call(dispatcher, mesh, layer);
        }
        long epoch = TerrainBufferGeneration.epoch();
        Object cached = cache.optimized$cachedSlice(layer.ordinal(), epoch);
        if (cached != null) {
            SectionRenderDispatcher.RenderSectionBufferSlice slice = cached == SectionSliceCache.NO_SLICE ? null : (SectionRenderDispatcher.RenderSectionBufferSlice) cached;
            if (ChunkDrawListCache.VERIFY) {
                SectionRenderDispatcher.RenderSectionBufferSlice fresh = original.call(dispatcher, mesh, layer);
                if (!java.util.Objects.equals(fresh, slice)) {
                    OPTIMIZED$LOGGER.error("Cached section slice differs: layer {}, cached {}, actual {}", layer, slice, fresh);
                }
            }
            return slice;
        }
        SectionRenderDispatcher.RenderSectionBufferSlice slice = original.call(dispatcher, mesh, layer);
        cache.optimized$cacheSlice(layer.ordinal(), epoch, slice);
        return slice;
    }
}
