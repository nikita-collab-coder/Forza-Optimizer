package dev.optimized.mod.platform;

import dev.optimized.loader.api.LoaderEnvironment;
import dev.optimized.loader.api.ModInfo;
import dev.optimized.mod.ForzaOptimizer;

import java.nio.file.Path;

/** The standalone profile: the mod runs in the Optimized loader. */
final class OptimizedLoaderPlatform implements Platform {
    @Override
    public Path configDirectory() {
        return LoaderEnvironment.get().configDirectory();
    }

    @Override
    public boolean isModLoaded(String modId) {
        return LoaderEnvironment.get().mods().stream().anyMatch(mod -> mod.id().equals(modId));
    }

    @Override
    public String modName(String modId) {
        return LoaderEnvironment.get().mods().stream().filter(mod -> mod.id().equals(modId)).map(ModInfo::name).findFirst().orElse(modId);
    }

    @Override
    public String modVersion() {
        return LoaderEnvironment.get().mods().stream()
                .filter(mod -> mod.id().equals(ForzaOptimizer.MOD_ID))
                .map(ModInfo::version)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Mod '" + ForzaOptimizer.MOD_ID + "' is not registered with the loader"));
    }

    @Override
    public String name() {
        return "Optimized loader";
    }
}
