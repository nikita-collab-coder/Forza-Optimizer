package dev.optimized.mod.mixin.common;

import com.google.common.collect.ImmutableList;
import dev.optimized.mod.access.HardEntityCount;
import dev.optimized.mod.config.Feature;
import dev.optimized.mod.entity.CollisionClasses;
import net.minecraft.util.Continuation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.LevelEntityGetter;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.function.Predicate;

/**
 * Feature {@code entity_collisions}: every moving mob and item asks for the entities it could bump into, and the game
 * walks all entities around it to find the few that can be solid (boats, shulkers, happy ghasts). Sections now count
 * those, so when none is near the answer is "none" without looking at a single entity. The result is exactly the
 * vanilla one; boats (which collide with every pushable entity) always take the vanilla path.
 */
@Mixin(Level.class)
abstract class LevelEntityCollisionMixin {
    /** {@code -Doptimized.debug.verifyCollisions}: compare every shortcut answer with the vanilla lookup. */
    @Unique
    private static final boolean VERIFY = Boolean.getBoolean("optimized.debug.verifyCollisions");
    @Unique
    private static final Logger LOGGER = LoggerFactory.getLogger("Optimized");

    @Shadow
    protected abstract LevelEntityGetter<Entity> getEntities();

    @Shadow
    public abstract List<Entity> getEntities(@Nullable Entity except, AABB bb, Predicate<? super Entity> selector);

    /** Overrides CommonLevelAccessor/EntityGetter#getEntityCollisions for every level; same body as vanilla otherwise. */
    public List<VoxelShape> getEntityCollisions(@Nullable Entity source, AABB testArea) {
        if (testArea.getSize() < 1.0E-7) {
            return List.of();
        }
        AABB area = testArea.inflate(1.0E-7);
        Predicate<Entity> canCollide = source == null ? EntitySelector.CAN_BE_COLLIDED_WITH : EntitySelector.NO_SPECTATORS.and(source::canCollideWith);
        if (Feature.ENTITY_COLLISIONS.enabled() && (source == null || !CollisionClasses.hasCustomCollisionRule(source))
                && !this.optimized$anyHardEntity(area)) {
            if (VERIFY && !this.getEntities(source, area, canCollide).isEmpty()) {
                LOGGER.error("Entity collision shortcut missed solid entities near {} in {}", source, area);
            }
            return List.of();
        }
        List<Entity> collidingEntities = this.getEntities(source, area, canCollide);
        if (collidingEntities.isEmpty()) {
            return List.of();
        }
        ImmutableList.Builder<VoxelShape> shapes = ImmutableList.builderWithExpectedSize(collidingEntities.size());
        for (Entity entity : collidingEntities) {
            shapes.add(Shapes.create(entity.getBoundingBox()));
        }
        return shapes.build();
    }

    /** True if a section the vanilla lookup would visit holds an entity that may be solid. */
    @Unique
    private boolean optimized$anyHardEntity(AABB area) {
        boolean[] found = {false};
        @SuppressWarnings("unchecked")
        LevelEntityGetterAdapterAccessor<Entity> getter = (LevelEntityGetterAdapterAccessor<Entity>) this.getEntities();
        getter.optimized$sectionStorage().forEachAccessibleNonEmptySection(area, section -> {
            if (((HardEntityCount) section).optimized$hardEntities() > 0) {
                found[0] = true;
                return Continuation.ABORT;
            }
            return Continuation.CONTINUE;
        });
        return found[0];
    }
}
