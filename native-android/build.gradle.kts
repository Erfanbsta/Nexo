plugins {
    // Coordinated stable toolchain target: JDK 17 + Gradle 9.6.0 + AGP 9.4.1.
    // Major Android build-tool upgrades must be coordinated and CI-tested together.
    id("com.android.application") version "9.4.1" apply false
    id("org.jetbrains.kotlin.android") version "2.5.0" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0" apply false
    id("com.google.devtools.ksp") version "2.3.16" apply false
}
