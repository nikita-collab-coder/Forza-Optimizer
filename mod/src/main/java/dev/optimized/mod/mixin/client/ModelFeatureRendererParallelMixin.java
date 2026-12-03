package dev.optimized.mod.mixin.client;

import com.mojang.blaze3d.vertex.MeshData;
import dev.optimized.mod.access.StagedDrawAppender;
import dev.optimized.mod.config.Feature;
import dev.optimized.mod.render.DebugTimings;
import dev.optimized.mod.render.ParallelModelBuilder;
import net.minecraft.client.renderer.feature.FeatureFrameContext;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.feature.RenderTypeFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Feature {@code parallel_models}: entity model vertices are built on several threads ({@link ParallelModelBuilder}),
 * then each submit's geometry goes to the draw that vanilla's own {@code getVertexBuilder} selects for it.
 */
@Mixin(ModelFeatureRenderer.class)
abstract class ModelFeatureRendererParallelMixin extends RenderTypeFeatureRenderer<ModelFeatureRenderer.Submit<?>> {
    @Inject(method = "buildGroup", at = @At("HEAD"), cancellable = true)
    private void optimized$buildInParallel(FeatureFrameContext context, List<ModelFeatureRenderer.Submit<?>> submits, CallbackInfo ci) {
        if (!Feature.PARALLEL_MODELS.enabled() || submits.size() < 2 || !ParallelModelBuilder.available()) {
            return;
        }
        ParallelModelBuilder builder = ParallelModelBuilder.get();
        if (!builder.build(submits)) {
            return;
        }
        if (DebugTimings.ENABLED) {
            DebugTimings.begin(DebugTimings.Phase.MODEL_MERGE);
        }
        StagedDrawAppender staged = (StagedDrawAppender) context.stagedVertexBuffer();
        Object draw = null;
        RenderType lastType = null;
        for (int i = 0; i < submits.size(); i++) {
            RenderType type = submits.get(i).renderType();
            // Vanilla keeps writing to the same draw while the render type repeats and can be consolidated; otherwise
            // its own getVertexBuilder selects (or creates) the draw.
            if (draw == null || type != lastType || !type.canConsolidateConsecutiveGeometry()) {
                this.getVertexBuilder(type);
                draw = staged.optimized$takeCurrentDraw();
                lastType = type;
            }
            MeshData mesh = builder.mesh(i);
            if (mesh != null) {
                staged.optimized$append(draw, mesh);
            }
        }
        builder.release(submits.size());
        if (DebugTimings.ENABLED) {
            DebugTimings.end(DebugTimings.Phase.MODEL_MERGE);
        }
        ci.cancel();
    }
}
