package dev.optimized.mod.mixin.common;

import dev.optimized.mod.config.Feature;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.Behavior;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.schedule.Activity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Feature {@code mob_ai} (idea from Lithium, own implementation): a mob's brain walks all its behaviours twice per
 * tick through a {@code TreeMap} of priorities, a {@code HashMap} of activities and a {@code LinkedHashSet} of
 * behaviours. The nesting never changes after the brain is set up, so it is flattened once into arrays in exactly
 * that iteration order (rebuilt whenever behaviours are added or removed). The loops then make the same calls, in the
 * same order, under the same conditions: the "is this activity active" test is still made once per
 * (priority, activity) group, right before its behaviours, as vanilla does.
 */
@Mixin(Brain.class)
abstract class BrainMixin<E extends LivingEntity> {
    @Shadow
    @Final
    private Map<Integer, Map<Activity, Set<BehaviorControl<? super E>>>> availableBehaviorsByPriority;

    @Shadow
    @Final
    private Set<Activity> activeActivities;

    /** Behaviours in vanilla iteration order; null until built or after a change. */
    @Unique
    private Object[] optimized$behaviors;
    /** Activity of each (priority, activity) group; group g covers behaviours groupStart[g]..groupStart[g+1]-1. */
    @Unique
    private Activity[] optimized$groupActivity;
    @Unique
    private int[] optimized$groupStart;

    @Unique
    private void optimized$flatten() {
        ObjectArrayList<BehaviorControl<? super E>> behaviors = new ObjectArrayList<>();
        ObjectArrayList<Activity> activities = new ObjectArrayList<>();
        it.unimi.dsi.fastutil.ints.IntArrayList starts = new it.unimi.dsi.fastutil.ints.IntArrayList();
        for (Map<Activity, Set<BehaviorControl<? super E>>> byActivity : this.availableBehaviorsByPriority.values()) {
            for (Map.Entry<Activity, Set<BehaviorControl<? super E>>> entry : byActivity.entrySet()) {
                activities.add(entry.getKey());
                starts.add(behaviors.size());
                behaviors.addAll(entry.getValue());
            }
        }
        starts.add(behaviors.size());
        this.optimized$behaviors = behaviors.toArray();
        this.optimized$groupActivity = activities.toArray(new Activity[0]);
        this.optimized$groupStart = starts.toIntArray();
    }

    @Inject(method = {"addActivity(Lnet/minecraft/world/entity/schedule/Activity;Lcom/google/common/collect/ImmutableList;Ljava/util/Set;Ljava/util/Set;)V",
            "removeAllBehaviors"}, at = @At("RETURN"))
    private void optimized$behaviorsChanged(CallbackInfo ci) {
        this.optimized$behaviors = null;
    }

    @Inject(method = "startEachNonRunningBehavior", at = @At("HEAD"), cancellable = true)
    private void optimized$startEachNonRunning(ServerLevel level, E body, CallbackInfo ci) {
        if (!Feature.MOB_AI.enabled()) {
            return;
        }
        ci.cancel();
        if (this.optimized$behaviors == null) {
            this.optimized$flatten();
        }
        Object[] behaviors = this.optimized$behaviors;
        Activity[] groupActivity = this.optimized$groupActivity;
        int[] groupStart = this.optimized$groupStart;
        long time = level.getGameTime();
        for (int group = 0; group < groupActivity.length; group++) {
            if (this.activeActivities.contains(groupActivity[group])) {
                for (int i = groupStart[group]; i < groupStart[group + 1]; i++) {
                    @SuppressWarnings("unchecked")
                    BehaviorControl<? super E> behavior = (BehaviorControl<? super E>) behaviors[i];
                    if (behavior.getStatus() == Behavior.Status.STOPPED) {
                        behavior.tryStart(level, body, time);
                    }
                }
            }
        }
    }

    @Inject(method = "getRunningBehaviors", at = @At("HEAD"), cancellable = true)
    private void optimized$runningBehaviors(CallbackInfoReturnable<List<BehaviorControl<? super E>>> cir) {
        if (!Feature.MOB_AI.enabled()) {
            return;
        }
        if (this.optimized$behaviors == null) {
            this.optimized$flatten();
        }
        List<BehaviorControl<? super E>> running = new ObjectArrayList<>();
        for (Object element : this.optimized$behaviors) {
            @SuppressWarnings("unchecked")
            BehaviorControl<? super E> behavior = (BehaviorControl<? super E>) element;
            if (behavior.getStatus() == Behavior.Status.RUNNING) {
                running.add(behavior);
            }
        }
        cir.setReturnValue(running);
    }
}
