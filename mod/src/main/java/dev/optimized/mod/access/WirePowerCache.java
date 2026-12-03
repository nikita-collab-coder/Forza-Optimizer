package dev.optimized.mod.access;

/** Implemented on block states by a mixin (feature {@code redstone}): the redstone wire {@code POWER}, cached. */
public interface WirePowerCache {
    /** The state's {@code POWER} value; only call on redstone wire states. */
    int optimized$wirePower();
}
