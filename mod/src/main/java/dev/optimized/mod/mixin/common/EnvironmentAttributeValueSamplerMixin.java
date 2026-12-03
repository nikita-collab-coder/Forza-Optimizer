package dev.optimized.mod.mixin.common;

import net.minecraft.world.attribute.EnvironmentAttribute;
import net.minecraft.world.attribute.EnvironmentAttributeLayer;
import net.minecraft.world.attribute.SpatialAttributeInterpolator;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

import java.util.List;
import java.util.Objects;

/**
 * A3 — no iterator per positional environment-attribute lookup.
 *
 * <p>{@code ClientLevel.animateTick} performs 1334 positional lookups per client tick; each one iterated the
 * layer list with an iterator. The layers are an immutable random-access list, so an indexed loop is
 * equivalent. The type dispatch keeps the order of the vanilla pattern switch (Constant, TimeBased,
 * Positional) because a layer may implement several of these non-sealed interfaces, and keeps its null
 * behaviour (NPE).
 */
@Mixin(targets = "net.minecraft.world.attribute.EnvironmentAttributeSystem$ValueSampler")
abstract class EnvironmentAttributeValueSamplerMixin<Value> {
    @Shadow
    @Final
    private EnvironmentAttribute<Value> attribute;

    @Shadow
    @Final
    private Value baseValue;

    @Shadow
    @Final
    private List<EnvironmentAttributeLayer<Value>> layers;

    @Shadow
    private int cacheTickId;

    /**
     * @author Optimized
     * @reason Indexed loop instead of an iterator allocation on a per-block hot path; identical semantics.
     */
    @Overwrite
    private Value computeValuePositional(final Vec3 pos, final @Nullable SpatialAttributeInterpolator biomeInterpolator) {
        Value result = this.baseValue;
        List<EnvironmentAttributeLayer<Value>> layers = this.layers;
        for (int i = 0, size = layers.size(); i < size; i++) {
            EnvironmentAttributeLayer<Value> layer = Objects.requireNonNull(layers.get(i));
            if (layer instanceof EnvironmentAttributeLayer.Constant<Value> constantLayer) {
                result = constantLayer.applyConstant(result);
            } else if (layer instanceof EnvironmentAttributeLayer.TimeBased<Value> timeBasedLayer) {
                result = timeBasedLayer.applyTimeBased(result, this.cacheTickId);
            } else if (layer instanceof EnvironmentAttributeLayer.Positional<Value> positionalLayer) {
                result = positionalLayer.applyPositional(result, Objects.requireNonNull(pos), biomeInterpolator);
            } else {
                throw new MatchException(null, null);
            }
        }
        return this.attribute.sanitizeValue(result);
    }
}
