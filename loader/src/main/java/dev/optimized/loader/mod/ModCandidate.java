package dev.optimized.loader.mod;

import java.nio.file.Path;

/**
 * A discovered mod jar with its validated metadata.
 *
 * @param origin where it was found: {@code classpath} or the mods directory name
 */
public record ModCandidate(ModMetadata metadata, Path jar, String origin) {
}
