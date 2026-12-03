package dev.optimized.gradle;

import org.gradle.api.GradleException;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.artifacts.VersionCatalogsExtension;
import org.gradle.api.artifacts.Configuration;
import org.gradle.api.artifacts.DependencyScopeConfiguration;
import org.gradle.api.artifacts.ResolvableConfiguration;
import org.gradle.api.artifacts.component.ProjectComponentIdentifier;
import org.gradle.api.artifacts.result.ResolvedArtifactResult;
import org.gradle.api.attributes.Bundling;
import org.gradle.api.attributes.Category;
import org.gradle.api.attributes.LibraryElements;
import org.gradle.api.attributes.Usage;
import org.gradle.api.file.Directory;
import org.gradle.api.model.ObjectFactory;
import org.gradle.api.provider.Provider;
import org.gradle.api.tasks.JavaExec;
import org.gradle.api.tasks.Sync;
import org.gradle.api.tasks.TaskProvider;
import org.gradle.jvm.toolchain.JavaLanguageVersion;
import org.gradle.jvm.toolchain.JavaToolchainService;

import javax.inject.Inject;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Plugin {@code optimized.client-run}. Declares {@code optimizedLoader} / {@code optimizedMods} dependency
 * scopes and registers {@code downloadAssets}, {@code runClient} and {@code installLauncherProfile}.
 */
public abstract class ClientRunPlugin implements Plugin<Project> {
    private static final String GROUP = "optimized";
    private static final String DEV_VERSION_NAME = "optimized-dev";
    /** Must match {@code OptimizedClientMain.MODS_DIRECTORY} in the loader. */
    static final String MODS_DIRECTORY = "optimized-mods";
    private static final Pattern PLACEHOLDER = Pattern.compile("\\$\\{([a-z_]+)}");

    @Inject
    protected abstract JavaToolchainService getToolchains();

    @Override
    public void apply(Project project) {
        project.getPluginManager().apply(MinecraftPlugin.class);
        MinecraftExtension minecraft = project.getExtensions().getByType(MinecraftExtension.class);
        ResolvedVersion version = minecraft.getVersion();

        ClientRunExtension extension = project.getExtensions().create("clientRun", ClientRunExtension.class);
        extension.getRunDirectory().convention(project.getLayout().getProjectDirectory().dir("run"));
        extension.getUsername().convention("Dev");
        extension.getWidth().convention(1280);
        extension.getHeight().convention(720);

        DependencyScopeConfiguration loaderScope = project.getConfigurations().dependencyScope("optimizedLoader").get();
        DependencyScopeConfiguration modsScope = project.getConfigurations().dependencyScope("optimizedMods").get();
        ObjectFactory objects = project.getObjects();
        Provider<ResolvableConfiguration> loaderClasspath = project.getConfigurations()
                .resolvable("optimizedLoaderClasspath", c -> {
                    c.extendsFrom(loaderScope);
                    requestRuntimeJars(c, objects);
                });
        Provider<ResolvableConfiguration> modJars = project.getConfigurations()
                .resolvable("optimizedModJars", c -> {
                    c.extendsFrom(modsScope);
                    c.setTransitive(false);
                    requestRuntimeJars(c, objects);
                });

        // The loader jar must precede sponge-mixin: both register Mixin services and the first one wins.
        Provider<List<ResolvedArtifactResult>> orderedLoaderArtifacts = loaderClasspath
                .flatMap(c -> c.getIncoming().getArtifacts().getResolvedArtifacts())
                .map(ClientRunPlugin::projectArtifactsFirst);
        Provider<List<File>> orderedLoaderFiles = orderedLoaderArtifacts
                .map(list -> list.stream().map(ResolvedArtifactResult::getFile).toList());

        Path assetsDir = minecraft.getRepository().get().assetsDir();
        boolean offline = project.getGradle().getStartParameter().isOffline();

        TaskProvider<DownloadAssetsTask> downloadAssets = project.getTasks().register("downloadAssets", DownloadAssetsTask.class, task -> {
            task.setGroup(GROUP);
            task.setDescription("Downloads the asset index and objects of Minecraft " + version.id());
            task.getIndexId().set(version.assetIndex().id());
            task.getIndexUrl().set(version.assetIndex().url());
            task.getIndexSha1().set(version.assetIndex().sha1());
            task.getIndexSize().set(version.assetIndex().size());
            task.getOffline().set(offline);
            task.getAssetsDirectory().set(assetsDir.toFile());
        });

        TaskProvider<Sync> prepareRunMods = project.getTasks().register("prepareRunMods", Sync.class, task -> {
            task.setGroup(GROUP);
            task.setDescription("Places the mod jars into the mods folder of the dev run directory");
            task.from(modJars);
            task.into(extension.getRunDirectory().dir(MODS_DIRECTORY));
        });

        JavaToolchainService toolchains = getToolchains();
        String launcherVersion = project.getVersion().toString();
        project.getTasks().register("runClient", JavaExec.class, task -> {
            task.setGroup(GROUP);
            task.setDescription("Starts the Minecraft " + version.id() + " client through the Optimized loader");
            task.dependsOn(downloadAssets, prepareRunMods);
            task.getMainClass().set(extension.getMainClass());
            task.classpath(orderedLoaderFiles, version.libraries(), version.clientJar());
            task.getJavaLauncher().set(toolchains.launcherFor(spec ->
                    spec.getLanguageVersion().set(JavaLanguageVersion.of(version.javaMajor()))));
            task.workingDir(extension.getRunDirectory());
            task.getJvmArgumentProviders().add(() -> {
                File runDir = extension.getRunDirectory().get().getAsFile();
                Map<String, String> values = Map.of(
                        "natives_directory", new File(runDir, "natives").getAbsolutePath(),
                        "launcher_name", DEV_VERSION_NAME,
                        "launcher_version", launcherVersion);
                List<String> args = substituteJvmArguments(version.jvmArguments(), values);
                args.add(substitute(version.loggingArgument(), Map.of("path", version.loggingConfig().toString())));
                return args;
            });
            task.getArgumentProviders().add(() -> {
                Directory runDir = extension.getRunDirectory().get();
                String username = extension.getUsername().get();
                UUID uuid = UUID.nameUUIDFromBytes(("OfflinePlayer:" + username).getBytes(StandardCharsets.UTF_8));
                return List.of(
                        "--username", username,
                        "--version", DEV_VERSION_NAME,
                        "--gameDir", runDir.getAsFile().getAbsolutePath(),
                        "--assetsDir", assetsDir.toString(),
                        "--assetIndex", version.assetIndex().id(),
                        "--uuid", uuid.toString().replace("-", ""),
                        "--accessToken", "0",
                        "--versionType", "release",
                        "--width", extension.getWidth().get().toString(),
                        "--height", extension.getHeight().get().toString());
            });
            task.doFirst(t -> {
                File runDir = extension.getRunDirectory().get().getAsFile();
                if (!runDir.isDirectory() && !runDir.mkdirs()) {
                    throw new GradleException("Cannot create run directory " + runDir);
                }
            });
        });

        project.getTasks().register("scanHotspots", ScanHotspotsTask.class, task -> {
            task.setGroup(GROUP);
            task.setDescription("Read-only audit of hot-path patterns in the Minecraft " + version.id() + " client jar");
            task.getClientJar().set(version.clientJar().toFile());
            task.getReport().set(project.getLayout().getBuildDirectory().file("reports/hotspots-" + version.id() + ".txt"));
        });

        TaskProvider<LauncherBundleTask> launcherBundle = project.getTasks().register("launcherBundle", LauncherBundleTask.class, task -> {
            task.setGroup(GROUP);
            task.setDescription("Builds the launcher installation bundle (profile, libraries, mods) for Minecraft " + version.id());
            task.getProfileId().set("optimized-" + version.id());
            task.getProfileName().set("Forza Optimizer " + version.id());
            task.getInheritsFrom().set(version.id());
            task.getVanillaJsonUrl().set(version.versionJsonUrl());
            task.getVanillaJsonSha1().set(version.versionJsonSha1());
            task.getMainClass().set(extension.getMainClass());
            task.getLoaderCoordinates().set(extension.getLoaderCoordinates());
            task.getModsDirectory().set(MODS_DIRECTORY);
            task.getModCoordinates().set(extension.getModCoordinates());
            task.getJavaMajor().set(version.javaMajor());
            task.getJavaComponent().set(version.javaComponent());
            task.getFamily().set("Optimized-" + version.id());
            task.getBundleVersion().set(project.getVersion().toString());
            task.getFabricLoaderVersion().set(project.getExtensions().getByType(VersionCatalogsExtension.class).named("libs")
                    .findVersion("fabric-loader").orElseThrow(() -> new GradleException("fabric-loader version missing in libs.versions.toml"))
                    .getRequiredVersion());
            task.getLoaderArtifacts().set(orderedLoaderArtifacts);
            task.getLoaderClasspath().from(loaderClasspath);
            task.getModJars().from(modJars);
            task.getOutputDirectory().set(project.getLayout().getBuildDirectory().dir("launcher-bundle"));
        });

        project.getTasks().register("installLauncherProfile", InstallLauncherProfileTask.class, task -> {
            task.setGroup(GROUP);
            task.setDescription("Installs the optimized-" + version.id() + " profile into the official launcher directory");
            Object explicitDir = project.findProperty("minecraftDir");
            task.getMinecraftDirectory().set(explicitDir != null
                    ? project.file(explicitDir)
                    : defaultMinecraftDirectory());
            task.getBundleDirectory().set(launcherBundle.flatMap(LauncherBundleTask::getOutputDirectory));
            task.getClientJar().set(version.clientJar().toFile());
        });
    }

    private static void requestRuntimeJars(Configuration configuration, ObjectFactory objects) {
        configuration.attributes(attributes -> {
            attributes.attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.class, Usage.JAVA_RUNTIME));
            attributes.attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.class, Category.LIBRARY));
            attributes.attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.class, LibraryElements.JAR));
            attributes.attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.class, Bundling.EXTERNAL));
        });
    }

    private static List<ResolvedArtifactResult> projectArtifactsFirst(Collection<ResolvedArtifactResult> artifacts) {
        return artifacts.stream()
                .sorted(Comparator.comparingInt(a ->
                        a.getId().getComponentIdentifier() instanceof ProjectComponentIdentifier ? 0 : 1))
                .toList();
    }

    /** Applies placeholders and drops the {@code -cp ${classpath}} pair, which JavaExec supplies itself. */
    static List<String> substituteJvmArguments(List<String> templates, Map<String, String> values) {
        List<String> result = new ArrayList<>();
        for (int i = 0; i < templates.size(); i++) {
            String argument = templates.get(i);
            boolean classpathFlag = argument.equals("-cp") || argument.equals("-classpath");
            if (classpathFlag && i + 1 < templates.size() && templates.get(i + 1).equals("${classpath}")) {
                i++;
                continue;
            }
            result.add(substitute(argument, values));
        }
        return result;
    }

    static String substitute(String template, Map<String, String> values) {
        Matcher matcher = PLACEHOLDER.matcher(template);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            String value = values.get(matcher.group(1));
            if (value == null) {
                throw new GradleException("No value for placeholder ${" + matcher.group(1) + "} in '" + template + "'");
            }
            matcher.appendReplacement(out, Matcher.quoteReplacement(value));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    private static File defaultMinecraftDirectory() {
        String home = System.getProperty("user.home");
        String os = System.getProperty("os.name").toLowerCase(Locale.ROOT);
        if (os.contains("win")) {
            String appData = System.getenv("APPDATA");
            return new File(appData != null ? appData : home, ".minecraft");
        }
        if (os.contains("mac")) {
            return new File(home, "Library/Application Support/minecraft");
        }
        return new File(home, ".minecraft");
    }
}
