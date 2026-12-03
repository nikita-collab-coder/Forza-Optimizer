package dev.optimized.mod.entity;

import net.minecraft.world.entity.Entity;

/**
 * Feature {@code entity_collisions} (idea from Lithium, own implementation): which entity classes can be solid for
 * other entities. Only classes that override {@link Entity#canBeCollidedWith} can ever return true (boats, shulkers,
 * happy ghasts in vanilla; mod entities alike), and only classes that override {@link Entity#canCollideWith} collide
 * with more than those (boats bump into everything pushable). Decided once per class by looking at which class
 * declares the method, so entities added by other mods are handled the same way.
 */
public final class CollisionClasses {
    private static final ClassValue<Boolean> HARD = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            return overrides(type, "canBeCollidedWith");
        }
    };
    private static final ClassValue<Boolean> CUSTOM_SOURCE = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            return overrides(type, "canCollideWith");
        }
    };

    private CollisionClasses() {
    }

    /** True if entities of this class may be solid for others. */
    public static boolean mayBeHard(Entity entity) {
        return HARD.get(entity.getClass());
    }

    /** True if this entity decides itself what it collides with (then the shortcut does not apply). */
    public static boolean hasCustomCollisionRule(Entity entity) {
        return CUSTOM_SOURCE.get(entity.getClass());
    }

    private static boolean overrides(Class<?> type, String method) {
        try {
            return type.getMethod(method, Entity.class).getDeclaringClass() != Entity.class;
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException("Entity." + method + "(Entity) not found", e);
        }
    }
}
