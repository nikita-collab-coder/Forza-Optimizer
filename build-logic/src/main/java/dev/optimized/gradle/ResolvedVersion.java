package dev.optimized.gradle;

import java.nio.file.Path;
import java.util.List;

/**
 * A Minecraft client version with every file needed to compile against and launch it.
 *
 * @param id               version id, e.g. {@code 26.3}
 * @param versionJsonUrl   URL of the version metadata in the Mojang manifest
 * @param versionJsonSha1  SHA-1 of the version metadata
 * @param javaMajor        Java major version required by the game
 * @param javaComponent    Mojang Java runtime component, e.g. {@code java-runtime-epsilon}
 * @param mainClass        vanilla main class
 * @param clientJar        verified client jar
 * @param libraries        verified library jars allowed on the current OS, in metadata order
 * @param jvmArguments     rule-filtered JVM argument templates (may contain {@code ${...}} placeholders)
 * @param loggingArgument  logging JVM argument template with {@code ${path}}
 * @param loggingConfig    verified log4j2 configuration file
 * @param assetIndex       asset index reference
 */
public record ResolvedVersion(
        String id,
        String versionJsonUrl,
        String versionJsonSha1,
        int javaMajor,
        String javaComponent,
        String mainClass,
        Path clientJar,
        List<Path> libraries,
        List<String> jvmArguments,
        String loggingArgument,
        Path loggingConfig,
        AssetIndex assetIndex) {

    /** Reference to the asset index file of a version. */
    public record AssetIndex(String id, String url, String sha1, long size) {
    }
}
