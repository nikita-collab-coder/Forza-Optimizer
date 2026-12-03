package dev.optimized.mod.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.optimized.mod.config.Feature;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.AbstractSignRenderer;
import net.minecraft.client.renderer.blockentity.state.SignRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.FormattedCharSink;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * C3 — early exit for sign lines that have nothing to draw.
 *
 * <p>Vanilla submits all 4 lines of both sign sides every frame, also when they are empty (the back side of a
 * sign almost always is). Each submission copies the pose matrix and later runs the font pipeline only to
 * produce zero glyphs. A line is skipped only when it emits no characters at all; width is deliberately not
 * used, since zero-width characters (combining marks) can still be visible. The background colour passed here
 * is always 0 and outlines are drawn around glyphs, so an empty line renders nothing in vanilla either.
 */
@Mixin(AbstractSignRenderer.class)
abstract class AbstractSignRendererMixin {
    @Unique
    private static final FormattedCharSink optimized$stopAtFirstChar = (index, style, codepoint) -> false;

    /** Feature {@code sign_text_distance}: beyond this distance sign text is only a pixel or two tall. */
    @Unique
    private static final double OPTIMIZED$TEXT_DISTANCE_SQ = 32.0 * 32.0;

    @WrapOperation(method = "submit(Lnet/minecraft/client/renderer/blockentity/state/SignRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/blockentity/AbstractSignRenderer;submitSignText(Lnet/minecraft/client/renderer/blockentity/state/SignRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/world/level/block/entity/SignText;)V"))
    private void optimized$skipFarText(AbstractSignRenderer<?> renderer, SignRenderState state, PoseStack poseStack,
                                       SubmitNodeCollector collector, SignText text, Operation<Void> original,
                                       @Local(argsOnly = true) CameraRenderState camera) {
        if (Feature.SIGN_TEXT_DISTANCE.enabled()
                && camera.pos.distanceToSqr(state.blockPos.getX() + 0.5, state.blockPos.getY() + 0.5, state.blockPos.getZ() + 0.5) > OPTIMIZED$TEXT_DISTANCE_SQ) {
            return;
        }
        original.call(renderer, state, poseStack, collector, text);
    }

    @WrapOperation(method = "submitSignText", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitText(Lcom/mojang/blaze3d/vertex/PoseStack;FFLnet/minecraft/util/FormattedCharSequence;ZLnet/minecraft/client/gui/Font$DisplayMode;IIII)V"))
    private void optimized$skipEmptyLine(SubmitNodeCollector collector, PoseStack poseStack, float x, float y,
                                         FormattedCharSequence text, boolean dropShadow, Font.DisplayMode displayMode,
                                         int lightCoords, int color, int backgroundColor, int outlineColor,
                                         Operation<Void> original) {
        // accept(...) returns true only if the sink was never stopped, i.e. the line has no characters.
        if (!Feature.SIGN_TEXT.enabled() || !text.accept(optimized$stopAtFirstChar)) {
            original.call(collector, poseStack, x, y, text, dropShadow, displayMode, lightCoords, color, backgroundColor, outlineColor);
        }
    }
}
