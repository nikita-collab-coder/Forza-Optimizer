package dev.optimized.mod.platform;

import dev.optimized.mod.ForzaOptimizer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;

import java.nio.file.Path;

/** The mod runs as a Fabric mod (id {@value ForzaOptimizer#FABRIC_MOD_ID}). */
final class FabricPlatform implements Platform {
    @Override
    public Path configDirectory() {
        return FabricLoader.getInstance().getConfigDir();
    }

    @Override
    public boolean isModLoaded(String modId) {
        return FabricLoader.getInstance().isModLoaded(modId);
    }

    @Override
    public String modName(String modId) {
        return FabricLoader.getInstance().getModContainer(modId).map(c -> c.getMetadata().getName()).orElse(modId);
    }

    @Override
    public String modVersion() {
        return FabricLoader.getInstance().getModContainer(ForzaOptimizer.FABRIC_MOD_ID)
                .map(ModContainer::getMetadata)
                .map(m -> m.getVersion().getFriendlyString())
                .orElseThrow(() -> new IllegalStateException("Mod '" + ForzaOptimizer.FABRIC_MOD_ID + "' is not loaded by Fabric"));
    }

    @Override
    public String name() {
        return "Fabric";
    }
}
