package dev.optimized.mod.mixin.common;

import dev.optimized.mod.access.HardEntityCount;
import dev.optimized.mod.entity.CollisionClasses;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntitySection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Feature {@code entity_collisions}: counts the entities in a section that may be solid for others. */
@Mixin(EntitySection.class)
abstract class EntitySectionCollisionMixin<T extends EntityAccess> implements HardEntityCount {
    @Unique
    private int optimized$hard;

    @Inject(method = "add", at = @At("RETURN"))
    private void optimized$countAdded(T entity, CallbackInfo ci) {
        if (entity instanceof Entity e && CollisionClasses.mayBeHard(e)) {
            this.optimized$hard++;
        }
    }

    @Inject(method = "remove", at = @At("RETURN"))
    private void optimized$countRemoved(T entity, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ() && entity instanceof Entity e && CollisionClasses.mayBeHard(e)) {
            this.optimized$hard--;
        }
    }

    @Override
    public int optimized$hardEntities() {
        return this.optimized$hard;
    }
}
