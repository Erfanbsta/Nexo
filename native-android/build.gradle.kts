plugins {
    // Coordinated stable toolchain target: JDK 17 + Gradle 9.8.1 + AGP 9.4.1.
    // Kotlin 2.5.0 fully supports Gradle through 9.8.1 and AGP through 9.4.1.
    // Keep these versions coordinated; review Dependabot toolchain PRs as a set.
    id("com.android.application") version "9.4.1" apply false
    id("org.jetbrains.kotlin.android") version "2.5.0" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0" apply false
    id("com.google.devtools.ksp") version "2.3.16" apply false
}
