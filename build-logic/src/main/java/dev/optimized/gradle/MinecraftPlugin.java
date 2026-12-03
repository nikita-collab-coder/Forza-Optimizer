package dev.optimized.gradle;

import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.artifacts.Configuration;
import org.gradle.api.provider.Provider;

/**
 * Plugin {@code optimized.minecraft}. Resolves the game version named by the {@code minecraft_version}
 * Gradle property. For Java projects the game's libraries go on {@code compileOnly}; the client jar itself
 * is offered as the {@code minecraftClient} configuration, so only projects that opt in (the mod, not the
 * loader) can compile against game classes. Since 26.1 the game ships unobfuscated: no remapping exists.
 */
public final class MinecraftPlugin implements Plugin<Project> {
    @Override
    public void apply(Project project) {
        Provider<MinecraftRepositoryService> repository = project.getGradle().getSharedServices()
                .registerIfAbsent("optimizedMinecraftRepository", MinecraftRepositoryService.class, spec -> {
                    spec.getParameters().getCacheDir().set(
                            project.getGradle().getGradleUserHomeDir().toPath().resolve("caches/optimized-minecraft").toFile());
                    spec.getParameters().getOffline().set(project.getGradle().getStartParameter().isOffline());
                });

        String versionId = project.getProviders().gradleProperty("minecraft_version").get();
        ResolvedVersion version = repository.get().resolve(versionId);
        project.getExtensions().create("minecraft", MinecraftExtension.class, repository, version);

        Configuration client = project.getConfigurations().dependencyScope("minecraftClient").get();
        Configuration libraries = project.getConfigurations().dependencyScope("minecraftLibraries").get();
        project.getDependencies().add(client.getName(), project.files(version.clientJar()));
        project.getDependencies().add(libraries.getName(), project.files(version.libraries().toArray()));

        project.getPluginManager().withPlugin("java", java ->
                project.getConfigurations().getByName("compileOnly").extendsFrom(libraries));
    }
}
