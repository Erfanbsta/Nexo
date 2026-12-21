plugins {
    // CI-verified toolchain baseline: JDK 17 + Gradle 8.13 + AGP 8.13.2.
    // Major Android build-tool upgrades must be coordinated and CI-tested together.
    id("com.android.application") version "8.13.2" apply false
    id("org.jetbrains.kotlin.android") version "2.2.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.21" apply false
    id("com.google.devtools.ksp") version "2.2.21-2.0.4" apply false
}
