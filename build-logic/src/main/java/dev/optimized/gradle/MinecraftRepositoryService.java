package dev.optimized.gradle;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.gradle.api.GradleException;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.services.BuildService;
import org.gradle.api.services.BuildServiceParameters;

import java.io.IOException;
import java.io.Reader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Build-wide cache of Mojang version metadata, client jars and libraries.
 * Everything lands in {@code <gradle user home>/caches/optimized-minecraft} and is verified by SHA-1.
 */
public abstract class MinecraftRepositoryService implements BuildService<MinecraftRepositoryService.Params> {
    static final String MANIFEST_URL = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";

    public interface Params extends BuildServiceParameters {
        DirectoryProperty getCacheDir();

        Property<Boolean> getOffline();
    }

    private final Map<String, ResolvedVersion> resolved = new ConcurrentHashMap<>();

    public Path cacheDir() {
        return getParameters().getCacheDir().get().getAsFile().toPath();
    }

    public Path assetsDir() {
        return cacheDir().resolve("assets");
    }

    Downloader downloader() {
        return new Downloader(getParameters().getOffline().get());
    }

    public ResolvedVersion resolve(String versionId) {
        return resolved.computeIfAbsent(versionId, this::doResolve);
    }

    private ResolvedVersion doResolve(String versionId) {
        Downloader downloader = downloader();
        Path cache = cacheDir();
        JsonObject manifestEntry = manifestEntry(downloader, cache, versionId);
        JsonObject version = readJson(downloader.download(URI.create(manifestEntry.get("url").getAsString()),
                cache.resolve("versions").resolve(versionId).resolve(versionId + ".json"),
                manifestEntry.get("sha1").getAsString(), -1));

        JsonObject client = version.getAsJsonObject("downloads").getAsJsonObject("client");
        Path clientJar = downloader.download(URI.create(client.get("url").getAsString()),
                cache.resolve("versions").resolve(versionId).resolve(versionId + "-client.jar"),
                client.get("sha1").getAsString(), client.get("size").getAsLong());

        List<Path> libraries = new ArrayList<>();
        for (JsonElement element : version.getAsJsonArray("libraries")) {
            JsonObject library = element.getAsJsonObject();
            if (!Rules.allows(library) || !library.has("downloads")) {
                continue;
            }
            JsonObject artifact = library.getAsJsonObject("downloads").getAsJsonObject("artifact");
            if (artifact == null) {
                continue;
            }
            libraries.add(downloader.download(URI.create(artifact.get("url").getAsString()),
                    cache.resolve("libraries").resolve(artifact.get("path").getAsString()),
                    artifact.get("sha1").getAsString(), artifact.get("size").getAsLong()));
        }

        List<String> jvmArguments = new ArrayList<>();
        JsonArray jvm = version.getAsJsonObject("arguments").getAsJsonArray("jvm");
        for (JsonElement element : jvm) {
            if (element.isJsonPrimitive()) {
                jvmArguments.add(element.getAsString());
                continue;
            }
            JsonObject conditional = element.getAsJsonObject();
            if (!Rules.allows(conditional)) {
                continue;
            }
            JsonElement value = conditional.get("value");
            if (value.isJsonArray()) {
                value.getAsJsonArray().forEach(v -> jvmArguments.add(v.getAsString()));
            } else {
                jvmArguments.add(value.getAsString());
            }
        }

        JsonObject logging = version.getAsJsonObject("logging").getAsJsonObject("client");
        JsonObject loggingFile = logging.getAsJsonObject("file");
        Path loggingConfig = downloader.download(URI.create(loggingFile.get("url").getAsString()),
                cache.resolve("logging").resolve(loggingFile.get("id").getAsString()),
                loggingFile.get("sha1").getAsString(), loggingFile.get("size").getAsLong());

        JsonObject index = version.getAsJsonObject("assetIndex");
        ResolvedVersion.AssetIndex assetIndex = new ResolvedVersion.AssetIndex(
                index.get("id").getAsString(), index.get("url").getAsString(),
                index.get("sha1").getAsString(), index.get("size").getAsLong());

        return new ResolvedVersion(versionId,
                manifestEntry.get("url").getAsString(), manifestEntry.get("sha1").getAsString(),
                version.getAsJsonObject("javaVersion").get("majorVersion").getAsInt(),
                version.getAsJsonObject("javaVersion").get("component").getAsString(),
                version.get("mainClass").getAsString(),
                clientJar, List.copyOf(libraries), List.copyOf(jvmArguments),
                logging.get("argument").getAsString(), loggingConfig, assetIndex);
    }

    private static JsonObject manifestEntry(Downloader downloader, Path cache, String versionId) {
        Path manifestPath = cache.resolve("version_manifest_v2.json");
        JsonObject entry = Files.isRegularFile(manifestPath) ? findVersion(readJson(manifestPath), versionId) : null;
        if (entry == null) {
            // Unknown locally: refresh the manifest (new releases appear there first).
            deleteForRefresh(manifestPath);
            downloader.download(URI.create(MANIFEST_URL), manifestPath, null, -1);
            entry = findVersion(readJson(manifestPath), versionId);
        }
        if (entry == null) {
            throw new GradleException("Minecraft version '" + versionId + "' does not exist in the Mojang manifest");
        }
        return entry;
    }

    private static void deleteForRefresh(Path manifest) {
        try {
            Files.deleteIfExists(manifest);
        } catch (IOException e) {
            throw new GradleException("Cannot refresh " + manifest, e);
        }
    }

    private static JsonObject findVersion(JsonObject manifest, String versionId) {
        for (JsonElement element : manifest.getAsJsonArray("versions")) {
            JsonObject version = element.getAsJsonObject();
            if (versionId.equals(version.get("id").getAsString())) {
                return version;
            }
        }
        return null;
    }

    static JsonObject readJson(Path path) {
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        } catch (IOException e) {
            throw new GradleException("Cannot read " + path, e);
        }
    }
}
