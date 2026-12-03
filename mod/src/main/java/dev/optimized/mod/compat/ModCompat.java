package dev.optimized.mod.compat;

import dev.optimized.mod.config.Feature;
import dev.optimized.mod.platform.Platform;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Other optimization mods (Fabric) that do what some of our features do and change the same code. When one is
 * installed, our version of those features stays out entirely — its mixins are not applied, the switch is greyed out —
 * and the player is told once on the title screen. Under the Optimized loader no foreign mods run, so nothing is
 * blocked there.
 */
public final class ModCompat {
    private static final Logger LOGGER = LoggerFactory.getLogger("Optimized");

    /** Fabric mod id → the features it replaces. */
    private static final Map<String, Set<Feature>> CONFLICTS = new LinkedHashMap<>();

    static {
        Set<Feature> renderer = EnumSet.of(Feature.CHUNK_DRAW_LISTS, Feature.FACE_CULLING, Feature.NVIDIUM, Feature.LOD,
                Feature.BAKED_CHESTS, Feature.OCCLUSION_CULLING, Feature.GL_STATE_CACHE, Feature.FAST_MODELS, Feature.PARALLEL_MODELS, Feature.BIOME_BLEND,
                Feature.LIGHT_CACHE, Feature.AMBIENT_PARTICLES);
        CONFLICTS.put("sodium", renderer);
        CONFLICTS.put("iris", renderer);
        CONFLICTS.put("embeddium", renderer);
        CONFLICTS.put("nvidium", EnumSet.of(Feature.NVIDIUM));
        CONFLICTS.put("voxy", EnumSet.of(Feature.LOD));
        CONFLICTS.put("distanthorizons", EnumSet.of(Feature.LOD));
        CONFLICTS.put("entityculling", EnumSet.of(Feature.OCCLUSION_CULLING));
        CONFLICTS.put("moreculling", EnumSet.of(Feature.FACE_CULLING));
        CONFLICTS.put("enhancedblockentities", EnumSet.of(Feature.BAKED_CHESTS));
        CONFLICTS.put("immediatelyfast", EnumSet.of(Feature.SIGN_TEXT, Feature.GL_STATE_CACHE));
        CONFLICTS.put("lithium", EnumSet.of(Feature.REDSTONE, Feature.MOB_AI, Feature.EXPLOSIONS, Feature.BLOCK_ENTITY_SLEEP,
                Feature.POI_INDEX, Feature.MEMORY, Feature.ENTITY_COLLISIONS, Feature.BLOCK_COLLISIONS, Feature.CHUNK_SAVING));
        CONFLICTS.put("alternate_current", EnumSet.of(Feature.REDSTONE));
        CONFLICTS.put("ferritecore", EnumSet.of(Feature.MEMORY));
        CONFLICTS.put("modernfix", EnumSet.of(Feature.MEMORY));
        CONFLICTS.put("dynamic_fps", EnumSet.of(Feature.BACKGROUND_FPS));
        CONFLICTS.put("c2me", EnumSet.of(Feature.FAST_CHUNK_LOADING));
        CONFLICTS.put("moonrise", EnumSet.of(Feature.FAST_CHUNK_LOADING));
    }

    /** Feature → name of the (first) installed mod that replaces it. */
    private static final Map<Feature, String> BLOCKED = new EnumMap<>(Feature.class);
    /** Installed conflicting mods, by name. */
    private static final Map<String, Set<Feature>> FOUND = new LinkedHashMap<>();
    private static volatile boolean detected;
    private static boolean warningShown;

    private ModCompat() {
    }

    /** Looks for the conflicting mods; called once, before any mixin is applied. */
    public static synchronized void detect() {
        if (detected) {
            return;
        }
        Platform platform = Platform.get();
        for (Map.Entry<String, Set<Feature>> entry : CONFLICTS.entrySet()) {
            if (platform.isModLoaded(entry.getKey())) {
                String name = platform.modName(entry.getKey());
                FOUND.put(name, entry.getValue());
                for (Feature feature : entry.getValue()) {
                    BLOCKED.putIfAbsent(feature, name);
                }
            }
        }
        detected = true;
    }

    public static boolean isBlocked(Feature feature) {
        return BLOCKED.containsKey(feature);
    }

    /** Name of the mod that replaces a blocked feature. */
    public static String blockedBy(Feature feature) {
        return BLOCKED.get(feature);
    }

    public static boolean hasConflicts() {
        return !FOUND.isEmpty();
    }

    public static List<String> conflictingMods() {
        return List.copyOf(FOUND.keySet());
    }

    public static List<Feature> blockedFeatures() {
        return List.copyOf(BLOCKED.keySet());
    }

    public static void logConflicts() {
        for (Map.Entry<String, Set<Feature>> entry : FOUND.entrySet()) {
            LOGGER.warn("{} is installed: Forza Optimizer leaves these features to it: {}", entry.getKey(), entry.getValue());
        }
    }

    /** True the first time it is asked while there are conflicts: the title screen shows the warning once per launch. */
    public static synchronized boolean takeWarning() {
        if (warningShown || FOUND.isEmpty()) {
            return false;
        }
        warningShown = true;
        return true;
    }
}
