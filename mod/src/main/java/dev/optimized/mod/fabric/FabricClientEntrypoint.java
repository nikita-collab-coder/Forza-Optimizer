package dev.optimized.mod.fabric;

import dev.optimized.mod.ForzaOptimizer;
import net.fabricmc.api.ClientModInitializer;

/** Client entrypoint when the mod runs under Fabric Loader (declared in fabric.mod.json). */
public final class FabricClientEntrypoint implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ForzaOptimizer.initialize();
    }
}
