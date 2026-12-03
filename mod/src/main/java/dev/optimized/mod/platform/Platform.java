package dev.optimized.mod.platform;

import java.nio.file.Path;

/**
 * The mod loader the mod runs in: the Optimized loader (standalone launcher profile) or Fabric Loader. The same mod
 * jar works in both; only this interface and the two entrypoints know the difference.
 */
public interface Platform {
    /** {@code <game dir>/config}; may not exist yet. */
    Path configDirectory();

    /** True if a mod with this id is loaded (always false for foreign mods under the Optimized loader). */
    boolean isModLoaded(String modId);

    /** Display name of a loaded mod, or the id if unknown. */
    String modName(String modId);

    /** Version of this mod. */
    String modVersion();

    /** "Fabric" or "Optimized loader", for the log. */
    String name();

    static Platform get() {
        return Holder.INSTANCE;
    }

    final class Holder {
        private static final Platform INSTANCE = detect();

        private Holder() {
        }

        /**
         * Fabric is detected by the presence of its API on the mod's class loader. Each implementation is a separate
         * class, so the API of the loader that is not running is never loaded.
         */
        private static Platform detect() {
            try {
                Class.forName("net.fabricmc.loader.api.FabricLoader", false, Platform.class.getClassLoader());
            } catch (ClassNotFoundException e) {
                return new OptimizedLoaderPlatform();
            }
            return new FabricPlatform();
        }
    }
}
