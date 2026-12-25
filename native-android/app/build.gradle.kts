import java.util.Properties
import java.util.zip.ZipFile

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}
android {
    namespace = "com.nexo.nativeapp"
    compileSdk = 37
    // Publish the same ABI-specific APK set used by the previous Nexo releases.
    // The universal APK remains available for devices where the ABI is unknown.
    splits {
        abi {
            isEnable = true
            reset()
            include("armeabi-v7a", "arm64-v8a", "x86", "x86_64")
            isUniversalApk = true
        }
    }
    defaultConfig {
        applicationId = "com.nexo.nexo_vpn"
        minSdk = 29
        targetSdk = 35
        versionCode = (project.findProperty("versionCode") as String?)?.toIntOrNull() ?: 31
        versionName = project.findProperty("versionName") as String? ?: "5.3.0-beta.2"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    val signingFile = rootProject.file("key.properties")
    val signingProps = Properties().apply { if (signingFile.exists()) signingFile.inputStream().use { this.load(it) } }
    signingConfigs {
        if (signingFile.exists()) create("release") {
            keyAlias = signingProps["keyAlias"] as String
            keyPassword = signingProps["keyPassword"] as String
            storeFile = rootProject.file(signingProps["storeFile"] as String)
            storePassword = signingProps["storePassword"] as String
        }
    }
    buildTypes {
        getByName("release") {
            // Keep ordinary debug builds independent from private signing material.
            // The release workflow injects key.properties before invoking assembleRelease.
            if (signingFile.exists()) signingConfig = signingConfigs.getByName("release")
        }
        getByName("debug") {
            applicationIdSuffix = ".native"
        }
    }
    buildFeatures {
        compose = true
        // NativeAboutScreen displays the generated app version constants.
        buildConfig = true
    }
    packaging {
        jniLibs {
            // Xray and tun2socks are launched as child executables from nativeLibraryDir,
            // not loaded only through System.loadLibrary(). Ensure APK install extracts
            // the packaged .so files to real executable paths.
            useLegacyPackaging = true
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
    testOptions { unitTests.isReturnDefaultValues = true }
}
ksp { arg("room.schemaLocation", "$projectDir/schemas") }
dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.navigation:navigation-compose:2.10.2")
    // Delegated Google Play services scanner; no app camera permission is required.
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.datastore:datastore-preferences:1.3.0")
    implementation("androidx.room:room-runtime:2.8.5")
    implementation("androidx.room:room-ktx:2.8.5")
    // Native service adapter dispatches foreground entry onto Android main looper.
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    // Pinned native Xray/tun2socks AAR; provenance and the legacy protection-hook contract are documented in docs/NATIVE_XRAY_RUNTIME_PROVENANCE_AUDIT.md. Strict hashes live in gradle/verification-metadata.xml.
    implementation("dev.tfox.fluttervless:xray-android:26.11.9-protect1")
    ksp("androidx.room:room-compiler:2.8.5")
    testImplementation("junit:junit:4.13.2")
    // JVM tests use the same JSON API as Android without framework stub methods.
    testImplementation("org.json:json:20261213")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
    androidTestImplementation(platform("androidx.compose:compose-bom:2026.09.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

/*
 * Do not resolve Android variant configurations while the build script is being
 * evaluated. AGP creates debugRuntimeClasspath/releaseRuntimeClasspath lazily
 * during variant configuration, after this script's top-level statements run.
 */
val nativeRuntimeClasspathNames = listOf(
    "debugRuntimeClasspath",
    "releaseRuntimeClasspath",
)

/**
 * Fail every Android variant build if the pinned Xray runtime AAR is missing a required
 * executable or geodata asset for any supported device/emulator ABI.
 *
 * Gradle dependency verification separately checks the exact AAR/POM hashes.
 * This task validates archive contents only; it does not prove ELF page
 * alignment, source provenance, or that the binaries can establish a tunnel.
 */
tasks.register("verifyNativeXrayRuntimeArtifact") {
    group = "verification"
    description = "Verify the pinned Xray AAR in debug and release classpaths contains all required native binaries and geodata."

    // Provider defers configuration lookup and dependency resolution until task
    // input snapshotting, after AGP has registered the Android variants.
    inputs.files(provider {
        nativeRuntimeClasspathNames.flatMap { configurationName ->
            configurations.getByName(configurationName).files
        }
    })

    doLast {
        val expectedAarName = "xray-android-26.11.9-protect1.aar"
        val classpaths = nativeRuntimeClasspathNames.map { configurationName ->
            configurationName to configurations.getByName(configurationName)
        }
        val requiredEntries = buildList {
            listOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64").forEach { abi ->
                add("jni/$abi/libxray.so")
                add("jni/$abi/libtun2socks.so")
            }
            add("assets/geoip.dat")
            add("assets/geosite.dat")
        }

        classpaths.forEach { (name, configuration) ->
            val aar = configuration.files.singleOrNull { it.name == expectedAarName }
                ?: error("Expected exactly one $expectedAarName in $name.")
            ZipFile(aar).use { archive ->
                val missing = requiredEntries.filter { entry ->
                    val item = archive.getEntry(entry)
                    item == null || item.isDirectory || item.size <= 0L
                }
                check(missing.isEmpty()) {
                    "Pinned Xray runtime AAR in $name is missing required non-empty entries: ${missing.joinToString()}"
                }
            }
        }
    }
}

tasks.matching { it.name == "preBuild" }.configureEach {
    dependsOn("verifyNativeXrayRuntimeArtifact")
}
