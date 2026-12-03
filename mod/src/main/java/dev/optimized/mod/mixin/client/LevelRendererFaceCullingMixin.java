package dev.optimized.mod.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.optimized.mod.access.SectionFacings;
import dev.optimized.mod.config.Feature;
import dev.optimized.mod.render.FacingRanges;
import net.minecraft.client.renderer.DynamicGpuData;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.chunk.SectionMesh;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Slice;

import java.util.List;

/**
 * Feature {@code face_culling} (Sodium's main GPU-side saving, own implementation): instead of one draw over all
 * quads of an opaque or cutout section layer, only the facing groups that can face the camera are drawn
 * ({@link FacingRanges#visibleMask}), merged into as few contiguous ranges as possible. The skipped quads are back
 * faces the GPU would cull anyway, so the picture is the same while the vertex work drops by roughly a third to a half.
 */
@Mixin(LevelRenderer.class)
abstract class LevelRendererFaceCullingMixin {
    @Shadow
    @Final
    private LevelRenderState levelRenderState;

    /** Debug statistics ({@code -Doptimized.debug.faceCulling=true}): quads submitted vs. quads in the grouped layers. */
    @Unique
    private static final boolean OPTIMIZED$DEBUG = Boolean.getBoolean("optimized.debug.faceCulling");
    @Unique
    private static long optimized$quadsTotal;
    @Unique
    private static long optimized$quadsDrawn;
    @Unique
    private static long optimized$drawCommands;
    @Unique
    private static long optimized$layersSeen;

    @WrapOperation(method = "extractSectionDrawGroups",
            slice = @Slice(from = @At(value = "NEW", target = "Lnet/minecraft/client/renderer/DynamicGpuData$IndexedDraw;")),
            at = @At(value = "INVOKE", target = "Ljava/util/List;add(Ljava/lang/Object;)Z", ordinal = 0))
    private boolean optimized$drawVisibleFacings(List<DynamicGpuData.IndexedDraw> draws, Object element, Operation<Boolean> original,
                                                 @Local SectionMesh sectionMesh, @Local ChunkSectionLayer layer,
                                                 @Local BlockPos renderOffset) {
        if (!Feature.FACE_CULLING.enabled() || layer.translucent() || !(sectionMesh instanceof SectionFacings facings)) {
            return original.call(draws, element);
        }
        FacingRanges ranges = facings.optimized$facings(layer.ordinal());
        DynamicGpuData.IndexedDraw draw = (DynamicGpuData.IndexedDraw) element;
        if (ranges == null || draw.firstIndex() != 0 || draw.indexCount() != ranges.quadCount() * 6) {
            return original.call(draws, element);
        }
        Vec3 camera = this.levelRenderState.cameraRenderState.pos;
        int mask = ranges.visibleMask(Mth.floor(camera.x) - renderOffset.getX(), Mth.floor(camera.y) - renderOffset.getY(),
                Mth.floor(camera.z) - renderOffset.getZ());
        int runStart = -1;
        int runEnd = -1;
        boolean emitted = false;
        for (int group = 0; group < FacingRanges.GROUPS; group++) {
            int start = ranges.start(group);
            int end = ranges.start(group + 1);
            if (start == end) {
                continue; // empty groups neither extend nor break a run
            }
            if ((mask & (1 << group)) != 0) {
                if (runStart < 0) {
                    runStart = start;
                }
                runEnd = end;
            } else if (runStart >= 0) {
                original.call(draws, optimized$range(draw, runStart, runEnd));
                emitted = true;
                runStart = -1;
            }
        }
        if (runStart >= 0) {
            original.call(draws, optimized$range(draw, runStart, runEnd));
            emitted = true;
        }
        if (!emitted) {
            // Everything faces away: keep one empty draw so the per-group command lists are never empty.
            original.call(draws, optimized$range(draw, 0, 0));
        }
        if (OPTIMIZED$DEBUG) {
            optimized$count(ranges, mask);
        }
        return true;
    }

    @Unique
    private static void optimized$count(FacingRanges ranges, int mask) {
        optimized$quadsTotal += ranges.quadCount();
        optimized$layersSeen++;
        boolean inRun = false;
        for (int group = 0; group < FacingRanges.GROUPS; group++) {
            int quads = ranges.start(group + 1) - ranges.start(group);
            if (quads == 0) {
                continue;
            }
            boolean visible = (mask & (1 << group)) != 0;
            if (visible) {
                optimized$quadsDrawn += quads;
                if (!inRun) {
                    optimized$drawCommands++;
                }
            }
            inRun = visible;
        }
        if (optimized$layersSeen % 20000 == 0) {
            OPTIMIZED$LOGGER.info("Face culling: {} of {} quads drawn ({}%), {} draws for {} section layers",
                    optimized$quadsDrawn, optimized$quadsTotal, optimized$quadsDrawn * 100 / Math.max(1, optimized$quadsTotal),
                    optimized$drawCommands, optimized$layersSeen);
        }
    }

    @Unique
    private static final org.slf4j.Logger OPTIMIZED$LOGGER = org.slf4j.LoggerFactory.getLogger("Optimized");

    @Unique
    private static DynamicGpuData.IndexedDraw optimized$range(DynamicGpuData.IndexedDraw draw, int firstQuad, int endQuad) {
        return new DynamicGpuData.IndexedDraw((endQuad - firstQuad) * 6, draw.instanceCount(), firstQuad * 6, draw.baseVertex(),
                draw.baseInstance());
    }
}
