package dev.optimized.gradle;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.tasks.InputDirectory;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;
import org.gradle.api.tasks.UntrackedTask;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * Installs the launcher bundle into an official-launcher Minecraft directory (the same steps as the Windows
 * installer, minus downloading vanilla): copies the bundle files, adds the vanilla client jar as the profile's jar,
 * removes mod jars left in the mods folder by older versions and registers the profile in
 * {@code launcher_profiles.json} / {@code launcher_profiles_microsoft_store.json}.
 */
@UntrackedTask(because = "Writes into the user's Minecraft directory outside the build")
public abstract class InstallLauncherProfileTask extends DefaultTask {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final String[] PROFILE_FILES = {"launcher_profiles.json", "launcher_profiles_microsoft_store.json"};

    @Internal
    public abstract DirectoryProperty getMinecraftDirectory();

    @InputDirectory
    @PathSensitive(PathSensitivity.RELATIVE)
    public abstract DirectoryProperty getBundleDirectory();

    /** Vanilla client jar; copied as the profile's own jar, which Legacy Launcher needs to list the version. */
    @InputFile
    @PathSensitive(PathSensitivity.NONE)
    public abstract RegularFileProperty getClientJar();

    @TaskAction
    public void install() throws IOException {
        Path mcDir = getMinecraftDirectory().get().getAsFile().toPath();
        if (!Files.isDirectory(mcDir)) {
            throw new GradleException("Minecraft directory " + mcDir + " does not exist; pass -PminecraftDir=<path>");
        }
        Path bundle = getBundleDirectory().get().getAsFile().toPath();
        JsonObject manifest = MinecraftRepositoryService.readJson(bundle.resolve(LauncherBundleTask.BUNDLE_MANIFEST));

        Path mods = mcDir.resolve(manifest.get("modsDirectory").getAsString());
        if (Files.isDirectory(mods)) {
            try (DirectoryStream<Path> old = Files.newDirectoryStream(mods, "optimized-*.jar")) {
                for (Path jar : old) {
                    Files.delete(jar);
                }
            }
        }
        for (JsonElement element : manifest.getAsJsonArray("files")) {
            String path = element.getAsJsonObject().get("path").getAsString();
            Path target = mcDir.resolve(path);
            Files.createDirectories(target.getParent());
            Files.copy(bundle.resolve(path), target, StandardCopyOption.REPLACE_EXISTING);
        }

        String profileId = manifest.get("profileId").getAsString();
        Path versionJar = mcDir.resolve("versions").resolve(profileId).resolve(profileId + ".jar");
        Files.copy(getClientJar().get().getAsFile().toPath(), versionJar, StandardCopyOption.REPLACE_EXISTING);
        boolean registered = false;
        for (String name : PROFILE_FILES) {
            Path file = mcDir.resolve(name);
            if (Files.isRegularFile(file)) {
                registerProfile(file, profileId, manifest.get("profileName").getAsString());
                registered = true;
            }
        }
        if (!registered) {
            getLogger().lifecycle("No launcher profile file in {}; select version {} manually in the launcher", mcDir, profileId);
        }
        getLogger().lifecycle("Installed {} into {}", profileId, mcDir);
    }

    private static void registerProfile(Path file, String profileId, String profileName) throws IOException {
        JsonObject root = MinecraftRepositoryService.readJson(file);
        JsonObject profiles = root.has("profiles") ? root.getAsJsonObject("profiles") : new JsonObject();
        String now = OffsetDateTime.now(ZoneOffset.UTC).format(DateTimeFormatter.ISO_INSTANT);
        JsonObject profile = profiles.has(profileId) ? profiles.getAsJsonObject(profileId) : new JsonObject();
        if (!profile.has("created")) {
            profile.addProperty("created", now);
        }
        profile.addProperty("name", profileName);
        profile.addProperty("type", "custom");
        profile.addProperty("lastVersionId", profileId);
        profile.addProperty("icon", "Furnace");
        profile.addProperty("lastUsed", now);
        profiles.add(profileId, profile);
        root.add("profiles", profiles);
        Files.writeString(file, GSON.toJson(root), StandardCharsets.UTF_8);
    }
}
