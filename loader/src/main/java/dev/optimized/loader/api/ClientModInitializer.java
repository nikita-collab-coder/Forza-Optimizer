package dev.optimized.loader.api;

/**
 * Client entrypoint of a mod, declared under {@code entrypoints.client} in {@code optimized.mod.json}.
 * Invoked once, after Mixin is ready and before the vanilla client main method runs.
 */
@FunctionalInterface
public interface ClientModInitializer {
    void onInitializeClient();
}
