package dev.optimized.mod.mixin.client;

import dev.optimized.mod.render.DebugTimings;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Debug timings ({@code -Doptimized.debug.timing=true}): parts of the level extraction, marked by the game's own
 * profiler sections — section updates (block data copied for rebuilds) and entities with block entities.
 */
@Mixin(LevelExtractor.class)
abstract class DebugTimingExtractMixin {
    private static final String POP_PUSH = "Lnet/minecraft/util/profiling/ProfilerFiller;popPush(Ljava/lang/String;)V";

    /** The section update loop only runs while a level is loaded; its end is timed only if it began. */
    @Unique
    private boolean optimized$sectionUpdatesTimed;

    @Inject(method = "extract", at = @At(value = "INVOKE_STRING", target = POP_PUSH, args = "ldc=sectionUpdates"))
    private void optimized$sectionUpdatesStart(DeltaTracker deltaTracker, Camera camera, float worldPartialTicks, CallbackInfo ci) {
        if (DebugTimings.ENABLED) {
            DebugTimings.begin(DebugTimings.Phase.SECTION_UPDATES);
            this.optimized$sectionUpdatesTimed = true;
        }
    }

    @Inject(method = "extract", at = @At(value = "INVOKE_STRING", target = POP_PUSH, args = "ldc=entities"))
    private void optimized$entitiesStart(DeltaTracker deltaTracker, Camera camera, float worldPartialTicks, CallbackInfo ci) {
        if (DebugTimings.ENABLED) {
            if (this.optimized$sectionUpdatesTimed) {
                DebugTimings.end(DebugTimings.Phase.SECTION_UPDATES);
                this.optimized$sectionUpdatesTimed = false;
            }
            DebugTimings.begin(DebugTimings.Phase.EXTRACT_ENTITIES);
        }
    }

    @Inject(method = "extract", at = @At(value = "INVOKE_STRING", target = POP_PUSH, args = "ldc=blockOutline"))
    private void optimized$entitiesEnd(DeltaTracker deltaTracker, Camera camera, float worldPartialTicks, CallbackInfo ci) {
        if (DebugTimings.ENABLED) {
            DebugTimings.end(DebugTimings.Phase.EXTRACT_ENTITIES);
        }
    }
}
