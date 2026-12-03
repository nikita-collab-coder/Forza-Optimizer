plugins {
    `java-gradle-plugin`
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(25)
}

tasks.withType<JavaCompile>().configureEach {
    options.release = 21
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror"))
}

dependencies {
    implementation(libs.gson)
    implementation(libs.asm)
    implementation(libs.asm.tree)
}

gradlePlugin {
    plugins {
        create("minecraft") {
            id = "optimized.minecraft"
            implementationClass = "dev.optimized.gradle.MinecraftPlugin"
        }
        create("clientRun") {
            id = "optimized.client-run"
            implementationClass = "dev.optimized.gradle.ClientRunPlugin"
        }
    }
}
