plugins {
    `java-library`
    id("optimized.minecraft")
}

base.archivesName = "optimized-loader"

dependencies {
    // Mixin and ASM appear in the public API surface of mods (annotations, IMixinConfigPlugin, ClassNode).
    api(libs.mixin)
    api(libs.mixinextras)
    api(libs.bundles.asm)
}
