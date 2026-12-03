package dev.optimized.mod.access;

/** Implemented on {@code BlockEntity} by a mixin (feature {@code block_entity_sleep}). */
public interface SleepingBlockEntity {
    boolean optimized$sleeping();

    void optimized$setSleeping(boolean sleeping);
}
