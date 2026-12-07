package dev.optimized.mod.mixin.common;

import net.minecraft.util.ThreadingDetector;
import net.minecraft.world.level.chunk.PalettedContainer;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.concurrent.atomic.AtomicReference;

/**
 * Feature {@code memory}: every block and biome container of every loaded section carries its own
 * {@code ThreadingDetector} — a semaphore, a lock and their sync objects, about 160 bytes, for about 127 000 containers
 * in a loaded world (~20 MB). Its only job is to crash with "Accessing PalettedContainer from multiple threads" when
 * two threads modify one container at once. Here the container records the thread holding it in one atomic reference instead;
 * a second thread trying to take it still crashes with the same report and both threads' stacks. The containers share
 * one detector object that is never used.
 */
@Mixin(PalettedContainer.class)
abstract class PalettedContainerOwnerMixin {
    /** Stands in for every container's own detector; never used, as {@code acquire}/{@code release} are replaced. */
    @Unique
    private static final ThreadingDetector optimized$UNUSED = new ThreadingDetector("PalettedContainer");

    @Unique
    private final AtomicReference<@Nullable Thread> optimized$owner = new AtomicReference<>();

    @Redirect(method = "<init>*", at = @At(value = "NEW", target = "(Ljava/lang/String;)Lnet/minecraft/util/ThreadingDetector;"))
    private ThreadingDetector optimized$sharedDetector(String name) {
        return optimized$UNUSED;
    }

    @Inject(method = "acquire", at = @At("HEAD"), cancellable = true)
    private void optimized$acquire(CallbackInfo ci) {
        Thread current = Thread.currentThread();
        Thread owner = this.optimized$owner.compareAndExchange(null, current);
        if (owner != null) {
            throw ThreadingDetector.makeThreadingException("PalettedContainer", owner);
        }
        ci.cancel();
    }

    @Inject(method = "release", at = @At("HEAD"), cancellable = true)
    private void optimized$release(CallbackInfo ci) {
        this.optimized$owner.set(null);
        ci.cancel();
    }
}
