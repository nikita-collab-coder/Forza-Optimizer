plugins {
    base
    id("optimized.minecraft")
    id("optimized.client-run")
}

allprojects {
    group = "dev.optimized"
    version = providers.gradleProperty("project_version").get()
}

subprojects {
    plugins.withType<JavaPlugin> {
        extensions.configure<JavaPluginExtension> {
            toolchain.languageVersion = JavaLanguageVersion.of(25)
        }
        tasks.withType<JavaCompile>().configureEach {
            options.release = 25
            options.encoding = "UTF-8"
            options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror"))
        }
        tasks.withType<Jar>().configureEach {
            manifest.attributes(
                "Implementation-Title" to project.name,
                "Implementation-Version" to project.version,
            )
        }
    }
}

dependencies {
    optimizedLoader(project(":loader"))
    optimizedMods(project(":mod"))
}

clientRun {
    mainClass = "dev.optimized.loader.launch.OptimizedClientMain"
    loaderCoordinates = "dev.optimized:optimized-loader:${project.version}"
    modCoordinates = "dev.optimized:optimized:${project.version}"
}

// ---- Windows installer (.exe) and distribution (.zip) -------------------------------------------------------
// Requires Go on PATH. The installer is a single self-contained executable (no Java needed) that embeds the
// launcher bundle and installs it into the official launcher's directory.

val installerExeName = "ForzaOptimizer-Setup-${project.version}.exe"
val installerSrc = layout.buildDirectory.dir("installer-src")
// Resolved at configuration time: filters run at execution time and must not touch `project`.
val projectVersion = project.version.toString()
val minecraftVersion = providers.gradleProperty("minecraft_version").get()
val projectVersion4 = (projectVersion.split(".", "-").mapNotNull { it.toIntOrNull() } + listOf(0, 0, 0, 0))
    .take(4).joinToString(".")

fun expandTokens(line: String) = line
    .replace("@VERSION4@", projectVersion4)
    .replace("@VERSION@", projectVersion)
    .replace("@MC@", minecraftVersion)
    .replace("@EXE@", installerExeName)

val prepareInstallerSources = tasks.register<Sync>("prepareInstallerSources") {
    group = "optimized"
    description = "Stages the installer sources together with the launcher bundle"
    inputs.property("version", projectVersion)
    from("installer") {
        exclude("dist/**")
        filesMatching("winres/winres.json") {
            filter { line: String -> expandTokens(line) }
        }
    }
    from(tasks.named("launcherBundle")) {
        into("bundle")
    }
    // features_test.go checks the installer's feature table against the mod
    from(files("mod/src/main/java/dev/optimized/mod/config/Feature.java", "mod/src/main/java/dev/optimized/mod/compat/ModCompat.java")) {
        into("testdata")
    }
    into(installerSrc)
}

val installerResources = tasks.register<Exec>("installerResources") {
    group = "optimized"
    description = "Generates the Windows resources (icon, version info, manifest) of the installer"
    dependsOn(prepareInstallerSources)
    workingDir(installerSrc)
    commandLine("go", "run", "github.com/tc-hib/go-winres@v0.3.3", "make",
        "--in", "winres/winres.json", "--out", "rsrc", "--arch", "amd64")
    inputs.dir(installerSrc.map { it.dir("winres") })
    outputs.file(installerSrc.map { it.file("rsrc_windows_amd64.syso") })
}

val installerTest = tasks.register<Exec>("installerTest") {
    group = "optimized"
    description = "Runs the installer's Go unit tests"
    dependsOn(prepareInstallerSources)
    workingDir(installerSrc)
    commandLine("go", "test", "./...")
}

val windowsInstaller = tasks.register<Exec>("windowsInstaller") {
    group = "optimized"
    description = "Builds the self-contained Windows installer"
    dependsOn(installerResources, installerTest)
    val output = layout.buildDirectory.file("installer/$installerExeName")
    workingDir(installerSrc)
    environment("GOOS", "windows")
    environment("GOARCH", "amd64")
    environment("CGO_ENABLED", "0")
    commandLine("go", "build", "-trimpath",
        "-ldflags", "-s -w -H windowsgui -X main.version=$projectVersion",
        "-o", output.get().asFile.absolutePath, ".")
    inputs.dir(installerSrc)
    outputs.file(output)
}

tasks.register<Zip>("windowsZip") {
    group = "optimized"
    description = "Packages the Windows installer with instructions into a .zip"
    archiveFileName = "ForzaOptimizer-$projectVersion-windows.zip"
    destinationDirectory = layout.buildDirectory.dir("distributions")
    from(windowsInstaller)
    from("installer/dist") {
        filter { line: String -> expandTokens(line) }
        filteringCharset = "UTF-8"
        // Source names are ASCII (portable builds); the archive gets the user-facing Russian names.
        rename("INSTALL_RU.txt", "Установка.txt")
        rename("uninstall.cmd", "Uninstall Forza Optimizer.cmd")
    }
}
