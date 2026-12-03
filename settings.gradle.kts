pluginManagement {
    includeBuild("build-logic")
    repositories {
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        mavenCentral()
        // Fabric Loader's API (compile-only: the mod jar also runs under Fabric); nothing else is taken from there.
        exclusiveContent {
            forRepository { maven("https://maven.fabricmc.net/") { name = "Fabric" } }
            filter { includeModule("net.fabricmc", "fabric-loader") }
        }
    }
}

rootProject.name = "optimized"

include("loader", "mod")
