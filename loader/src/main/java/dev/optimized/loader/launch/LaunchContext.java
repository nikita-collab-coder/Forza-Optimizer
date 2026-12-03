package dev.optimized.loader.launch;

import dev.optimized.loader.api.LoaderEnvironment;
import dev.optimized.loader.api.ModInfo;
import dev.optimized.loader.classloading.GameClassLoader;

import java.nio.file.Path;
import java.util.List;

/** State of the current launch. Created once by {@link OptimizedClientMain}. */
public final class LaunchContext implements LoaderEnvironment {
    private static volatile LaunchContext current;

    private final String loaderVersion;
    private final Path gameDirectory;
    private final GameClassLoader classLoader;
    private final List<ModInfo> mods;

    private LaunchContext(String loaderVersion, Path gameDirectory, GameClassLoader classLoader, List<ModInfo> mods) {
        this.loaderVersion = loaderVersion;
        this.gameDirectory = gameDirectory;
        this.classLoader = classLoader;
        this.mods = List.copyOf(mods);
    }

    static synchronized LaunchContext install(String loaderVersion, Path gameDirectory, GameClassLoader classLoader,
                                              List<ModInfo> mods) {
        if (current != null) {
            throw new IllegalStateException("The loader was already launched in this JVM");
        }
        current = new LaunchContext(loaderVersion, gameDirectory, classLoader, mods);
        return current;
    }

    public static boolean isActive() {
        return current != null;
    }

    public static LaunchContext current() {
        LaunchContext context = current;
        if (context == null) {
            throw new IllegalStateException("The game was not started through the Optimized loader");
        }
        return context;
    }

    public GameClassLoader classLoader() {
        return classLoader;
    }

    @Override
    public String loaderVersion() {
        return loaderVersion;
    }

    @Override
    public Path gameDirectory() {
        return gameDirectory;
    }

    @Override
    public Path configDirectory() {
        return gameDirectory.resolve("config");
    }

    @Override
    public List<ModInfo> mods() {
        return mods;
    }
}
