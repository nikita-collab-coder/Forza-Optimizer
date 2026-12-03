plugins {
    java
    id("optimized.minecraft")
}

base.archivesName = "optimized"

configurations.compileOnly {
    extendsFrom(configurations["minecraftClient"])
}

dependencies {
    compileOnly(project(":loader"))
    // The same jar is also a Fabric mod (fabric.mod.json); only the entrypoint and the platform class use this API.
    compileOnly(libs.fabric.loader) { isTransitive = false }
    // The game's class files reference these CLASS-retention annotations; Mojang does not ship them.
    compileOnly(libs.jetbrains.annotations)
}

tasks.processResources {
    val version = project.version.toString()
    inputs.property("version", version)
    filesMatching(listOf("optimized.mod.json", "fabric.mod.json")) {
        expand("version" to version)
    }
}

tasks.withType<JavaCompile>().configureEach {
    // The game's JOML jar uses class file version 46 but carries type annotations, which javac reports as a
    // [classfile] warning on every use of org.joml types. That is a property of the third-party jar, not of our code.
    options.compilerArgs.add("-Xlint:-classfile")
}
