package dev.optimized.gradle;

import org.gradle.api.provider.Provider;

/** Project extension {@code minecraft}: exposes the resolved game version to build scripts and tasks. */
public abstract class MinecraftExtension {
    private final Provider<MinecraftRepositoryService> repository;
    private final ResolvedVersion version;

    public MinecraftExtension(Provider<MinecraftRepositoryService> repository, ResolvedVersion version) {
        this.repository = repository;
        this.version = version;
    }

    public ResolvedVersion getVersion() {
        return version;
    }

    public Provider<MinecraftRepositoryService> getRepository() {
        return repository;
    }
}
