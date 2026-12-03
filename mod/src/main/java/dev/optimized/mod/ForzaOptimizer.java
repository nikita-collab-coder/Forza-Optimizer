package dev.optimized.mod;

import dev.optimized.mod.compat.ModCompat;
import dev.optimized.mod.platform.Platform;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Start-up shared by both entrypoints ({@link OptimizedMod} for the Optimized loader, the Fabric one). It references
 * no loader API, so loading it never needs the other loader's classes.
 */
public final class ForzaOptimizer {
    /** The mod id under the Optimized loader. */
    public static final String MOD_ID = "optimized";
    /** The mod id under Fabric ("optimized" is too generic among Fabric mods). */
    public static final String FABRIC_MOD_ID = "forza_optimizer";
    private static final Logger LOGGER = LoggerFactory.getLogger("Optimized");

    private ForzaOptimizer() {
    }

    public static void initialize() {
        Platform platform = Platform.get();
        LOGGER.info("Forza Optimizer {} loaded ({})", platform.modVersion(), platform.name());
        ModCompat.logConflicts();
    }
}
