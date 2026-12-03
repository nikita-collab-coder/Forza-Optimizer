package dev.optimized.gradle;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.artifacts.component.ComponentIdentifier;
import org.gradle.api.artifacts.component.ModuleComponentIdentifier;
import org.gradle.api.artifacts.component.ProjectComponentIdentifier;
import org.gradle.api.artifacts.result.ResolvedArtifactResult;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Classpath;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.OutputDirectory;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/**
 * Builds the launcher installation bundle: a directory laid out exactly like the official launcher's game
 * directory (version JSON, libraries, mods) plus {@code bundle.json} describing it. Both
 * {@code installLauncherProfile} and the Windows installer install this same bundle.
 *
 * <p>The version JSON follows the launcher format: {@code inheritsFrom} vanilla, the loader's main class, and the
 * loader libraries first (the loader jar must precede sponge-mixin), then the mod jar — the loader finds mods on
 * the classpath, so the mod works whatever {@code --gameDir} a launcher passes. Maven Central libraries carry
 * download URLs and SHA-1 so the launcher can repair them; the loader and mod jars are local only.
 * {@code javaVersion} is written explicitly (some launchers do not inherit it) and {@code family} serves Legacy
 * Launcher's "Subfolders" feature. The installers add a copy of the vanilla client jar as
 * {@code versions/<id>/<id>.jar}, which Legacy Launcher requires to list the version.
 */
public abstract class LauncherBundleTask extends DefaultTask {
    static final String BUNDLE_MANIFEST = "bundle.json";
    private static final String MAVEN_CENTRAL = "https://repo1.maven.org/maven2/";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    @Input
    public abstract Property<String> getProfileId();

    @Input
    public abstract Property<String> getProfileName();

    @Input
    public abstract Property<String> getInheritsFrom();

    @Input
    public abstract Property<String> getVanillaJsonUrl();

    @Input
    public abstract Property<String> getVanillaJsonSha1();

    @Input
    public abstract Property<String> getMainClass();

    @Input
    public abstract Property<String> getLoaderCoordinates();

    /** Folder the loader scans for extra mods; older installers put the mod there, so it is cleaned up on install. */
    @Input
    public abstract Property<String> getModsDirectory();

    /** Maven coordinates under which the mod jar is installed as a library of the profile. */
    @Input
    public abstract Property<String> getModCoordinates();

    @Input
    public abstract Property<Integer> getJavaMajor();

    @Input
    public abstract Property<String> getJavaComponent();

    /** Legacy Launcher "Subfolders" (per family) groups game data by this name. */
    @Input
    public abstract Property<String> getFamily();

    @Input
    public abstract Property<String> getBundleVersion();

    /** Fabric Loader version whose launcher profile is bundled for the installer's "Fabric Mod" option. */
    @Input
    public abstract Property<String> getFabricLoaderVersion();

    /** Loader runtime classpath, loader jar first; the resolved artifacts carry the Maven coordinates. */
    @Internal
    public abstract ListProperty<ResolvedArtifactResult> getLoaderArtifacts();

    @Classpath
    public abstract ConfigurableFileCollection getLoaderClasspath();

    @InputFiles
    @PathSensitive(PathSensitivity.NAME_ONLY)
    public abstract ConfigurableFileCollection getModJars();

    @OutputDirectory
    public abstract DirectoryProperty getOutputDirectory();

    @TaskAction
    public void build() throws IOException {
        Path out = getOutputDirectory().get().getAsFile().toPath();
        deleteRecursively(out);
        Files.createDirectories(out);
        List<String> files = new ArrayList<>();

        JsonArray libraries = new JsonArray();
        for (ResolvedArtifactResult artifact : getLoaderArtifacts().get()) {
            libraries.add(addLibrary(out, artifact, files));
        }

        List<File> mods = List.copyOf(getModJars().getFiles());
        if (mods.size() != 1) {
            throw new GradleException("Expected exactly one mod jar, got " + mods);
        }
        String modPath = "libraries/" + mavenPath(getModCoordinates().get());
        copy(mods.getFirst().toPath(), out.resolve(modPath));
        files.add(modPath);
        JsonObject modLibrary = new JsonObject();
        modLibrary.addProperty("name", getModCoordinates().get());
        libraries.add(modLibrary);

        String profileId = getProfileId().get();
        // Fixed timestamps keep the bundle reproducible; the launcher only displays them.
        String time = "2026-01-01T00:00:00+00:00";
        JsonObject version = new JsonObject();
        version.addProperty("id", profileId);
        version.addProperty("inheritsFrom", getInheritsFrom().get());
        version.addProperty("type", "release");
        version.addProperty("mainClass", getMainClass().get());
        version.addProperty("time", time);
        version.addProperty("releaseTime", time);
        JsonObject javaVersion = new JsonObject();
        javaVersion.addProperty("component", getJavaComponent().get());
        javaVersion.addProperty("majorVersion", getJavaMajor().get());
        version.add("javaVersion", javaVersion);
        version.addProperty("family", getFamily().get());
        version.add("libraries", libraries);
        JsonObject arguments = new JsonObject();
        arguments.add("game", new JsonArray());
        arguments.add("jvm", new JsonArray());
        version.add("arguments", arguments);
        String versionPath = "versions/" + profileId + "/" + profileId + ".json";
        write(out.resolve(versionPath), GSON.toJson(version));
        files.add(versionPath);

        // Fabric option: the official Fabric Loader profile (what the Fabric installer writes) and the same mod jar
        String fabricId = "fabric-loader-" + getFabricLoaderVersion().get() + "-" + getInheritsFrom().get();
        String fabricProfilePath = "fabric/" + fabricId + ".json";
        URI fabricProfileUri = URI.create("https://meta.fabricmc.net/v2/versions/loader/" + getInheritsFrom().get() + "/"
                + getFabricLoaderVersion().get() + "/profile/json");
        Path fabricProfile = new Downloader(false).download(fabricProfileUri, out.resolve(fabricProfilePath), null, -1);
        JsonObject fabricJson = JsonParser.parseString(Files.readString(fabricProfile)).getAsJsonObject();
        if (!fabricId.equals(fabricJson.get("id").getAsString()) || !getInheritsFrom().get().equals(fabricJson.get("inheritsFrom").getAsString())) {
            throw new GradleException("Unexpected Fabric profile from " + fabricProfileUri + ": " + fabricJson.get("id"));
        }

        JsonObject manifest = new JsonObject();
        manifest.addProperty("bundleVersion", getBundleVersion().get());
        manifest.addProperty("profileId", profileId);
        manifest.addProperty("profileName", getProfileName().get());
        manifest.addProperty("modsDirectory", getModsDirectory().get());
        manifest.addProperty("family", getFamily().get());
        manifest.addProperty("loaderLibrary", mavenPath(getLoaderCoordinates().get()));
        manifest.addProperty("modLibrary", mavenPath(getModCoordinates().get()));
        JsonObject vanilla = new JsonObject();
        vanilla.addProperty("id", getInheritsFrom().get());
        vanilla.addProperty("url", getVanillaJsonUrl().get());
        vanilla.addProperty("sha1", getVanillaJsonSha1().get());
        manifest.add("vanilla", vanilla);
        JsonObject fabric = new JsonObject();
        fabric.addProperty("loaderVersion", getFabricLoaderVersion().get());
        fabric.addProperty("profileId", fabricId);
        fabric.addProperty("profilePath", fabricProfilePath);
        fabric.addProperty("profileSha1", Downloader.sha1(fabricProfile));
        fabric.addProperty("profileName", getProfileName().get().replace("Forza Optimizer", "Forza Optimizer (Fabric)"));
        fabric.addProperty("modJarName", "forza-optimizer-" + getBundleVersion().get() + ".jar");
        manifest.add("fabric", fabric);
        JsonArray fileList = new JsonArray();
        for (String file : files) {
            Path path = out.resolve(file);
            JsonObject entry = new JsonObject();
            entry.addProperty("path", file);
            entry.addProperty("sha1", Downloader.sha1(path));
            entry.addProperty("size", Files.size(path));
            fileList.add(entry);
        }
        manifest.add("files", fileList);
        write(out.resolve(BUNDLE_MANIFEST), GSON.toJson(manifest));
    }

    private JsonObject addLibrary(Path out, ResolvedArtifactResult artifact, List<String> files) throws IOException {
        ComponentIdentifier id = artifact.getId().getComponentIdentifier();
        String coordinates;
        boolean fromMavenCentral;
        if (id instanceof ProjectComponentIdentifier) {
            coordinates = getLoaderCoordinates().get();
            fromMavenCentral = false;
        } else if (id instanceof ModuleComponentIdentifier module) {
            coordinates = module.getGroup() + ":" + module.getModule() + ":" + module.getVersion();
            fromMavenCentral = true;
        } else {
            throw new GradleException("Unsupported loader dependency " + id.getDisplayName());
        }
        String path = "libraries/" + mavenPath(coordinates);
        Path target = out.resolve(path);
        copy(artifact.getFile().toPath(), target);
        files.add(path);

        JsonObject library = new JsonObject();
        library.addProperty("name", coordinates);
        if (fromMavenCentral) {
            String relative = mavenPath(coordinates);
            JsonObject download = new JsonObject();
            download.addProperty("path", relative);
            download.addProperty("sha1", Downloader.sha1(target));
            download.addProperty("size", Files.size(target));
            download.addProperty("url", MAVEN_CENTRAL + relative);
            JsonObject downloads = new JsonObject();
            downloads.add("artifact", download);
            library.add("downloads", downloads);
        }
        return library;
    }

    static String mavenPath(String coordinates) {
        String[] parts = coordinates.split(":");
        if (parts.length != 3) {
            throw new GradleException("Expected group:name:version, got " + coordinates);
        }
        return parts[0].replace('.', '/') + "/" + parts[1] + "/" + parts[2] + "/" + parts[1] + "-" + parts[2] + ".jar";
    }

    private static void deleteRecursively(Path dir) throws IOException {
        if (!Files.exists(dir)) {
            return;
        }
        try (java.util.stream.Stream<Path> paths = Files.walk(dir)) {
            for (Path path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
    }

    private static void copy(Path from, Path to) throws IOException {
        Files.createDirectories(to.getParent());
        Files.copy(from, to, StandardCopyOption.REPLACE_EXISTING);
    }

    private static void write(Path to, String content) throws IOException {
        Files.createDirectories(to.getParent());
        Files.writeString(to, content + "\n", StandardCharsets.UTF_8);
    }
}
