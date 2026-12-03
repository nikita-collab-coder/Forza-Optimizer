package dev.optimized.mod.mixin.common;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;

/**
 * A3 — no allocations for the (usually empty) per-entity block-effect lists.
 *
 * <p>Every moving entity flushes these lists each tick. {@code ArrayList.addAll} copies its argument through
 * {@code toArray()}, which allocates even for an empty list, and iterating an empty {@code finalEffects} list
 * allocates an iterator. Skipping both for empty lists leaves the observable behaviour unchanged: adding nothing
 * and iterating nothing are no-ops, and {@code lastStep} is reset exactly as vanilla does at the end.
 */
@Mixin(targets = "net.minecraft.world.entity.InsideBlockEffectApplier$StepBasedCollector")
abstract class InsideBlockEffectCollectorMixin {
    @Shadow
    @Final
    private List<Consumer<Entity>> finalEffects;

    @Shadow
    private int lastStep;

    @WrapOperation(method = "flushStep", at = @At(value = "INVOKE", target = "Ljava/util/List;addAll(Ljava/util/Collection;)Z"))
    private boolean optimized$skipEmptyAddAll(List<Consumer<Entity>> target, Collection<Consumer<Entity>> source,
                                              Operation<Boolean> original) {
        return !source.isEmpty() && original.call(target, source);
    }

    @Inject(method = "applyAndClear", cancellable = true, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/InsideBlockEffectApplier$StepBasedCollector;flushStep()V", shift = At.Shift.AFTER))
    private void optimized$nothingToApply(Entity entity, CallbackInfo ci) {
        if (this.finalEffects.isEmpty()) {
            this.lastStep = -1;
            ci.cancel();
        }
    }
}
