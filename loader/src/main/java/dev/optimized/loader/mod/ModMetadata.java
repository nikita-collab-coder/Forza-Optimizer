package dev.optimized.loader.mod;

import dev.optimized.loader.api.ModInfo;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Contents of {@code optimized.mod.json}.
 *
 * @param schemaVersion format version, currently {@value #SCHEMA_VERSION}
 * @param id            unique lowercase identifier
 * @param name          display name
 * @param version       mod version
 * @param entrypoints   entrypoint classes by kind (only {@code client} exists today)
 * @param mixins        Mixin configuration resources
 */
public record ModMetadata(
        int schemaVersion,
        String id,
        String name,
        String version,
        Map<String, List<String>> entrypoints,
        List<String> mixins) {

    public static final String FILE_NAME = "optimized.mod.json";
    public static final int SCHEMA_VERSION = 1;
    private static final Pattern ID = Pattern.compile("[a-z][a-z0-9_-]{1,63}");

    /** Validates required fields and normalises optional ones; throws {@link ModDiscoveryException} on errors. */
    ModMetadata validated(String origin) {
        if (schemaVersion != SCHEMA_VERSION) {
            throw new ModDiscoveryException(origin + ": unsupported schemaVersion " + schemaVersion
                    + " (expected " + SCHEMA_VERSION + ")");
        }
        if (id == null || !ID.matcher(id).matches()) {
            throw new ModDiscoveryException(origin + ": id must match " + ID.pattern() + ", got " + id);
        }
        if (version == null || version.isBlank()) {
            throw new ModDiscoveryException(origin + ": version is required");
        }
        return new ModMetadata(schemaVersion, id, name == null || name.isBlank() ? id : name, version,
                entrypoints == null ? Map.of() : Map.copyOf(entrypoints),
                mixins == null ? List.of() : List.copyOf(mixins));
    }

    public List<String> entrypoints(String kind) {
        return entrypoints.getOrDefault(kind, List.of());
    }

    public ModInfo toInfo() {
        return new ModInfo(id, name, version);
    }
}
