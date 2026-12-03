package dev.optimized.loader.mod;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.net.JarURLConnection;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLConnection;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Finds mod jars (those containing {@code optimized.mod.json}) on the classpath and in the mods directory. */
public final class ModDiscoverer {
    private static final Logger LOGGER = LoggerFactory.getLogger("Optimized Loader");
    private static final Gson GSON = new Gson();

    private final Path modsDirectory;

    public ModDiscoverer(Path modsDirectory) {
        this.modsDirectory = modsDirectory;
    }

    /**
     * Finds mods on the launch classpath (mods delivered as libraries of the launcher profile, independent of the
     * game directory — e.g. Legacy Launcher's "Subfolders" feature moves {@code --gameDir}) and in the mods
     * directory. A jar found both ways counts once. A mod on the classpath wins over a jar with the same id in the
     * mods directory (an old copy left there by an earlier installation; the profile's library is the installed
     * version) — that jar is skipped with a warning. Two jars with the same id in the same place are an error.
     */
    public List<ModCandidate> discover() {
        Map<Path, String> jars = new LinkedHashMap<>();
        for (Path jar : classpathModJars()) {
            jars.putIfAbsent(canonical(jar), "classpath");
        }
        for (Path jar : directoryJars()) {
            jars.putIfAbsent(canonical(jar), modsDirectory.getFileName().toString());
        }

        List<ModCandidate> mods = new ArrayList<>();
        Map<String, Path> byId = new HashMap<>();
        Map<String, String> origins = new HashMap<>();
        for (Map.Entry<Path, String> entry : jars.entrySet()) {
            Path jar = entry.getKey();
            ModMetadata metadata = readMetadata(jar);
            if (metadata == null) {
                LOGGER.debug("Skipping {}: no {}", jar.getFileName(), ModMetadata.FILE_NAME);
                continue;
            }
            Path previous = byId.get(metadata.id());
            if (previous != null) {
                if (origins.get(metadata.id()).equals("classpath") && !entry.getValue().equals("classpath")) {
                    LOGGER.warn("Ignoring {} ({} {}): mod '{}' is already installed in the launcher profile ({}); delete the old copy",
                            jar, metadata.name(), metadata.version(), metadata.id(), previous.getFileName());
                    continue;
                }
                throw new ModDiscoveryException("Mod id '" + metadata.id() + "' is provided by both "
                        + previous + " and " + jar + "; remove one of them");
            }
            byId.put(metadata.id(), jar);
            origins.put(metadata.id(), entry.getValue());
            mods.add(new ModCandidate(metadata, jar, entry.getValue()));
        }
        return List.copyOf(mods);
    }

    private List<Path> directoryJars() {
        if (!Files.isDirectory(modsDirectory)) {
            LOGGER.debug("No mods directory at {}", modsDirectory);
            return List.of();
        }
        try (Stream<Path> files = Files.list(modsDirectory)) {
            return files.filter(p -> p.getFileName().toString().endsWith(".jar") && Files.isRegularFile(p))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new ModDiscoveryException("Cannot list " + modsDirectory, e);
        }
    }

    private static List<Path> classpathModJars() {
        List<Path> jars = new ArrayList<>();
        try {
            Enumeration<URL> resources = ClassLoader.getSystemResources(ModMetadata.FILE_NAME);
            while (resources.hasMoreElements()) {
                URL url = resources.nextElement();
                URLConnection connection = url.openConnection();
                if (!(connection instanceof JarURLConnection jar)) {
                    throw new ModDiscoveryException("Mod on the classpath must be a jar, found " + url);
                }
                jars.add(Path.of(jar.getJarFileURL().toURI()));
            }
        } catch (IOException | URISyntaxException e) {
            throw new ModDiscoveryException("Cannot scan the classpath for " + ModMetadata.FILE_NAME, e);
        }
        return jars;
    }

    private static Path canonical(Path jar) {
        try {
            return jar.toRealPath();
        } catch (IOException e) {
            throw new ModDiscoveryException("Cannot resolve " + jar, e);
        }
    }

    private static ModMetadata readMetadata(Path jar) {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            ZipEntry entry = zip.getEntry(ModMetadata.FILE_NAME);
            if (entry == null) {
                return null;
            }
            try (Reader reader = new InputStreamReader(zip.getInputStream(entry), StandardCharsets.UTF_8)) {
                ModMetadata raw = GSON.fromJson(reader, ModMetadata.class);
                if (raw == null) {
                    throw new ModDiscoveryException(jar.getFileName() + ": " + ModMetadata.FILE_NAME + " is empty");
                }
                return raw.validated(jar.getFileName().toString());
            }
        } catch (IOException | JsonParseException e) {
            throw new ModDiscoveryException("Cannot read " + ModMetadata.FILE_NAME + " from " + jar, e);
        }
    }
}
