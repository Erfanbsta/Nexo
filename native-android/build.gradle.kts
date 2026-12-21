plugins {
    // Keep AGP 8.x aligned with the current Gradle 8.13 / JDK 17 baseline.
    // AGP 9.x requires a coordinated Gradle 9.x and plugin compatibility migration.
    id("com.android.application") version "8.13.2" apply false
    id("org.jetbrains.kotlin.android") version "2.2.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.21" apply false
    id("com.google.devtools.ksp") version "2.2.21-2.0.4" apply false
}
