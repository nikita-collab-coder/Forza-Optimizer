package dev.optimized.loader.api;

import dev.optimized.loader.launch.LaunchContext;

import java.nio.file.Path;
import java.util.List;

/** Read-only view of the running loader for mods. */
public interface LoaderEnvironment {
    /** The environment of the current launch; throws if the game was not started through the loader. */
    static LoaderEnvironment get() {
        return LaunchContext.current();
    }

    String loaderVersion();

    Path gameDirectory();

    /** {@code <game dir>/config}; may not exist yet. */
    Path configDirectory();

    List<ModInfo> mods();
}
