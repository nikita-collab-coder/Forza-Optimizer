package dev.optimized.mod.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.VertexSorting;
import dev.optimized.mod.access.SectionOpacityHolder;
import dev.optimized.mod.render.SectionOpacity;
import net.minecraft.client.renderer.SectionBufferBuilderPack;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import net.minecraft.core.SectionPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** Feature {@code occlusion_culling}: publishes the opacity bits of each finished compile ({@link SectionOpacity}). */
@Mixin(targets = "net.minecraft.client.renderer.chunk.SectionRenderDispatcher$RenderSection$CompileTask")
abstract class CompileTaskOpacityMixin {
    @Shadow
    @Final
    private long startTimeNs;

    @WrapOperation(method = "doTask", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/chunk/SectionCompiler;compile(Lnet/minecraft/core/SectionPos;Lnet/minecraft/client/renderer/chunk/RenderSectionRegion;Lcom/mojang/blaze3d/vertex/VertexSorting;Lnet/minecraft/client/renderer/SectionBufferBuilderPack;)Lnet/minecraft/client/renderer/chunk/SectionCompiler$Results;"))
    private SectionCompiler.Results optimized$publishOpacity(SectionCompiler compiler, SectionPos sectionPos, RenderSectionRegion region,
                                                            VertexSorting sorting, SectionBufferBuilderPack buffers,
                                                            Operation<SectionCompiler.Results> original) {
        SectionCompiler.Results results = original.call(compiler, sectionPos, region, sorting, buffers);
        long[] bits = ((SectionOpacityHolder) (Object) results).optimized$opacity();
        if (bits != null) {
            SectionOpacity.put(sectionPos.asLong(), this.startTimeNs, bits);
        }
        return results;
    }
}
