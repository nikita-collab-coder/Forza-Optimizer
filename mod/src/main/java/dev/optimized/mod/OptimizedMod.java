package dev.optimized.mod;

import dev.optimized.loader.api.ClientModInitializer;

/** Client entrypoint under the Optimized loader (optimized.mod.json). */
public final class OptimizedMod implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ForzaOptimizer.initialize();
    }
}
