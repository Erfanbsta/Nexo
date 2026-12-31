import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.net.URI
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.Properties
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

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
        minSdk = 31
        targetSdk = 35
        versionCode = (project.findProperty("versionCode") as String?)?.toIntOrNull() ?: 68
        versionName = project.findProperty("versionName") as String? ?: "6.2.0-beta.2"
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
            // Extract gomobile's libgojni.so for the in-process libXray binding and
            // retain real executable paths for the transitional legacy runtime AAR.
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
// Official upstream libXray AAR. The release archive is downloaded into build/ only;
// no native binary is committed to the repository or uploaded as an Actions artifact.
val libXrayVersion = "v26.12.22"
val libXrayArchiveSha256 = "7625550ef0fae72b5687caf4966bb85341fd0f040c70b51d1e3aadbaac300c00"
val libXrayArchive = layout.buildDirectory.file("libxray/$libXrayVersion/libxray-android.zip")
val libXrayAar = layout.buildDirectory.file("libxray/$libXrayVersion/libXray.aar")
val prepareLibXrayAar = tasks.register("prepareLibXrayAar") {
    group = "build setup"
    description = "Download and verify the official libXray Android AAR."
    outputs.file(libXrayAar)
    outputs.upToDateWhen { false }
    doLast {
        val aarFile = libXrayAar.get().asFile
        val archiveFile = libXrayArchive.get().asFile

        fun sha256(input: InputStream): String {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
            return digest.digest().joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
        }

        fun sha256(file: File): String = file.inputStream().buffered().use(::sha256)

        fun validAar(file: File): Boolean = runCatching {
            ZipFile(file).use { archive ->
                val classesEntry = archive.getEntry("classes.jar") ?: return@use false
                val classesBytes = archive.getInputStream(classesEntry).use { it.readBytes() }
                val classNames = buildSet {
                    ZipInputStream(
                        ByteArrayInputStream(classesBytes),
                    ).use { classesJar ->
                        while (true) {
                            val entry = classesJar.nextEntry ?: break
                            add(entry.name)
                        }
                    }
                }
                val requiredBindingClasses = listOf(
                    "libXray/LibXray.class",
                    "libXray/DialerController.class",
                    "go/Seq.class",
                )
                requiredBindingClasses.all { it in classNames } &&
                    listOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64")
                        .all { archive.getEntry("jni/$it/libgojni.so") != null }
            }
        }.getOrDefault(false)

        archiveFile.parentFile.mkdirs()
        val cachedArchiveIsValid = archiveFile.isFile &&
            runCatching { sha256(archiveFile) == libXrayArchiveSha256 }.getOrDefault(false)
        if (!cachedArchiveIsValid) {
            val downloadUrl = "https://github.com/XTLS/libXray/releases/download/$libXrayVersion/libxray-android.zip"
            val connection = URI(downloadUrl).toURL().openConnection().apply {
                connectTimeout = 20_000
                readTimeout = 180_000
                setRequestProperty("User-Agent", "Nexo-Android-Build")
            }
            val stagedArchive = File(archiveFile.parentFile, archiveFile.name + ".part")
            try {
                connection.getInputStream().buffered().use { input ->
                    stagedArchive.outputStream().buffered().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var total = 0L
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            check(total <= 100L * 1024L * 1024L) {
                                "Official libXray release archive exceeds the 100 MiB safety limit."
                            }
                            output.write(buffer, 0, count)
                        }
                    }
                }
                check(stagedArchive.isFile && stagedArchive.length() > 0L) {
                    "Official libXray release archive download was empty."
                }
                check(sha256(stagedArchive) == libXrayArchiveSha256) {
                    "Official libXray release archive SHA-256 mismatch."
                }
                if (archiveFile.exists()) check(archiveFile.delete()) {
                    "Could not replace the previous libXray release archive."
                }
                check(stagedArchive.renameTo(archiveFile)) {
                    "Could not publish the downloaded libXray release archive."
                }
            } finally {
                if (stagedArchive.exists()) stagedArchive.delete()
            }
        }

        ZipFile(archiveFile).use { release ->
            val entry = release.getEntry("libxray-android/libXray.aar")
                ?: error("The pinned libXray release does not contain android/libXray.aar.")
            val entrySha256 = release.getInputStream(entry).buffered().use(::sha256)
            val aarNeedsExtraction = !aarFile.isFile ||
                runCatching { sha256(aarFile) != entrySha256 }.getOrDefault(true)
            if (aarNeedsExtraction) {
                val stagedAar = File(aarFile.parentFile, aarFile.name + ".part")
                try {
                    release.getInputStream(entry).buffered().use { input ->
                        stagedAar.outputStream().buffered().use { output -> input.copyTo(output) }
                    }
                    check(sha256(stagedAar) == entrySha256 && validAar(stagedAar)) {
                        "The official libXray AAR failed checksum or ABI-content verification."
                    }
                    if (aarFile.exists()) check(aarFile.delete()) {
                        "Could not replace the previous libXray AAR."
                    }
                    check(stagedAar.renameTo(aarFile)) {
                        "Could not publish the verified libXray AAR."
                    }
                } finally {
                    if (stagedAar.exists()) stagedAar.delete()
                }
            }
        }
        check(validAar(aarFile)) { "The official libXray AAR failed archive verification." }
    }
}

// Reproducible bootstrap GeoData: this exact Loyalsoldier release is byte-identical
// to the audited legacy AAR assets. The AAR remains only for its transitional JNI binaries.
val pinnedGeoDataRelease = "202610162206"
val pinnedGeoDataAssets = layout.buildDirectory.dir("generated/geodata/assets")
val pinnedGeoData = listOf(
    Triple("geoip.dat", "010bfc2e353c5e34e23156004944444ca260bae999e73171bdd7974056557959", 32L * 1024L * 1024L),
    Triple("geosite.dat", "8474140bc89940897ee2b629be8fc92f34a496bd32e45829605d17715f4340d6", 64L * 1024L * 1024L),
)
val preparePinnedGeoDataAssets = tasks.register("preparePinnedGeoDataAssets") {
    group = "build setup"
    description = "Download and verify the pinned Loyalsoldier GeoIP/GeoSite bootstrap assets."
    outputs.files(pinnedGeoData.map { item -> pinnedGeoDataAssets.map { directory -> directory.file(item.first) } })
    doLast {
        fun sha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().buffered().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
            }
            return digest.digest().joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
        }
        val outputDirectory = pinnedGeoDataAssets.get().asFile
        check(outputDirectory.exists() || outputDirectory.mkdirs()) { "Could not create generated GeoData assets directory." }
        pinnedGeoData.forEach { (name, expectedSha256, maxBytes) ->
            val target = File(outputDirectory, name)
            if (target.isFile && sha256(target) == expectedSha256) return@forEach
            val staged = File(outputDirectory, ".$name.part")
            val url = "https://github.com/Loyalsoldier/v2ray-rules-dat/releases/download/$pinnedGeoDataRelease/$name"
            try {
                val connection = URI(url).toURL().openConnection().apply {
                    connectTimeout = 20_000
                    readTimeout = 120_000
                    setRequestProperty("User-Agent", "Nexo-Android-Build")
                }
                connection.getInputStream().buffered().use { input ->
                    staged.outputStream().buffered().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var total = 0L
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            check(total <= maxBytes) { "Pinned $name exceeds its download safety limit." }
                            output.write(buffer, 0, count)
                        }
                    }
                }
                check(staged.isFile && staged.length() > 0L && sha256(staged) == expectedSha256) {
                    "Pinned Loyalsoldier $name failed SHA-256 verification."
                }
                if (target.exists()) check(target.delete()) { "Could not replace stale generated $name." }
                check(staged.renameTo(target)) { "Could not publish generated $name." }
            } finally {
                if (staged.exists()) staged.delete()
            }
        }
    }
}
android.sourceSets.getByName("main").assets.srcDir(pinnedGeoDataAssets)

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
    // Transitional legacy AAR: still supplies GeoIP/GeoSite assets and supports deprecated child-process runtime classes; it is not the active VPN engine or the user-facing config-validation path. Retirement requires an independent geodata source and a complete legacy launcher/package audit. Provenance: docs/NATIVE_XRAY_RUNTIME_PROVENANCE_AUDIT.md. Strict hashes: gradle/verification-metadata.xml.
    implementation("dev.tfox.fluttervless:xray-android:26.11.9-protect1")
    implementation(files(libXrayAar).builtBy(prepareLibXrayAar))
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
 * Fail every Android variant build if either runtime AAR is missing required ABI libraries.
 * GeoData is now generated from the independently pinned Loyalsoldier release above;
 * it is no longer sourced from or required inside the transitional legacy AAR.
 * This task validates archive contents; it does not prove a working VPN tunnel.
 */
tasks.register("verifyNativeXrayRuntimeArtifact") {
    dependsOn(prepareLibXrayAar)
    group = "verification"
    description = "Verify required native runtime libraries in debug/release classpaths."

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
            val libXrayAarFile = configuration.files.singleOrNull { it.name == "libXray.aar" }
                ?: error("Expected the pinned official libXray AAR in $name.")
            ZipFile(libXrayAarFile).use { libXray ->
                val missingLibXray = buildList {
                    add("classes.jar")
                    listOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64").forEach { abi ->
                        add("jni/$abi/libgojni.so")
                    }
                }.filter { libXray.getEntry(it) == null }
                check(missingLibXray.isEmpty()) {
                    "$name is missing official libXray entries: ${missingLibXray.joinToString()}."
                }
            }
        }
    }
}

tasks.matching { it.name == "preBuild" }.configureEach {
    dependsOn("verifyNativeXrayRuntimeArtifact", preparePinnedGeoDataAssets)
}


/**
 * Audits ELF PT_LOAD alignment for every native shared object shipped in the
 * active libXray AAR and the transitional legacy Xray AAR. This is deliberately
 * a separate verification task until the pinned upstream binaries have been
 * audited on the release toolchain; it is not silently assumed by preBuild.
 *
 * Run with: ./gradlew :app:auditNativeXrayElfAlignment
 */
tasks.register("auditNativeXrayElfAlignment") {
    dependsOn(prepareLibXrayAar)
    group = "verification"
    description = "Audit packaged Xray ELF PT_LOAD segments for 16 KiB page-size compatibility."

    doLast {
        data class ElfAuditResult(
            val entry: String,
            val loadSegments: Int,
            val minimumAlignment: Long,
        )

        fun auditElf(name: String, bytes: ByteArray): ElfAuditResult {
            require(bytes.size >= 64) { "$name is too small to be a valid ELF object." }
            require(
                bytes[0] == 0x7f.toByte() &&
                    bytes[1] == 'E'.code.toByte() &&
                    bytes[2] == 'L'.code.toByte() &&
                    bytes[3] == 'F'.code.toByte()
            ) { "$name does not contain an ELF header." }

            val elfClass = bytes[4].toInt() and 0xff
            val dataEncoding = bytes[5].toInt() and 0xff
            require(elfClass == 1 || elfClass == 2) { "$name uses an unsupported ELF class." }
            require(dataEncoding == 1 || dataEncoding == 2) { "$name uses an unsupported ELF byte order." }
            val order = if (dataEncoding == 1) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN
            val buffer = ByteBuffer.wrap(bytes).order(order)

            val programHeaderOffset = if (elfClass == 2) {
                buffer.getLong(32)
            } else {
                buffer.getInt(28).toLong() and 0xffffffffL
            }
            val programHeaderEntrySize = buffer.getShort(if (elfClass == 2) 54 else 42).toInt() and 0xffff
            val programHeaderCount = buffer.getShort(if (elfClass == 2) 56 else 44).toInt() and 0xffff
            val minimumHeaderSize = if (elfClass == 2) 56 else 32
            require(programHeaderEntrySize >= minimumHeaderSize && programHeaderCount > 0) {
                "$name has no valid ELF program-header table."
            }

            val alignments = mutableListOf<Long>()
            repeat(programHeaderCount) { index ->
                val offset = programHeaderOffset + index.toLong() * programHeaderEntrySize
                require(offset >= 0 && offset + minimumHeaderSize <= bytes.size) {
                    "$name contains an out-of-bounds ELF program header."
                }
                val headerOffset = offset.toInt()
                val segmentType = buffer.getInt(headerOffset)
                if (segmentType == 1) {
                    val alignment = if (elfClass == 2) {
                        buffer.getLong(headerOffset + 48)
                    } else {
                        buffer.getInt(headerOffset + 28).toLong() and 0xffffffffL
                    }
                    require(alignment >= 0) { "$name has an invalid PT_LOAD alignment." }
                    alignments += alignment
                }
            }
            require(alignments.isNotEmpty()) { "$name has no PT_LOAD segments." }
            return ElfAuditResult(name, alignments.size, alignments.minOrNull()!!)
        }

        val report = mutableListOf<String>()
        val violations = mutableListOf<String>()
        val aarFiles = mutableListOf<Pair<String, File>>()
        aarFiles += "official libXray" to libXrayAar.get().asFile

        listOf("debugRuntimeClasspath", "releaseRuntimeClasspath").forEach { configurationName ->
            val configuration = configurations.getByName(configurationName)
            val legacyAar = configuration.files.singleOrNull {
                it.name == "xray-android-26.11.9-protect1.aar"
            } ?: error("Could not resolve exactly one legacy Xray AAR in $configurationName.")
            val officialAar = configuration.files.singleOrNull { it.name == "libXray.aar" }
                ?: error("Could not resolve exactly one official libXray AAR in $configurationName.")
            aarFiles += "$configurationName legacy Xray" to legacyAar
            check(officialAar.canonicalFile == libXrayAar.get().asFile.canonicalFile) {
                "$configurationName does not use the checksum-verified official libXray AAR."
            }
        }

        aarFiles.forEach { (label, aarFile) ->
            ZipFile(aarFile).use { archive ->
                val nativeEntries = archive.entries().asSequence()
                    .filter { !it.isDirectory && it.name.startsWith("jni/") && it.name.endsWith(".so") }
                    .toList()
                check(nativeEntries.isNotEmpty()) { "$label contains no JNI shared objects." }
                nativeEntries.forEach { entry ->
                    val bytes = archive.getInputStream(entry).use { it.readBytes() }
                    val result = auditElf("$label:${entry.name}", bytes)
                    val compatible = result.minimumAlignment >= 16_384L
                    val line = "${result.entry}: PT_LOAD=${result.loadSegments}, min p_align=${result.minimumAlignment} bytes, 16KiB=${if (compatible) "PASS" else "FAIL"}"
                    report += line
                    if (!compatible) violations += line
                }
            }
        }

        val reportFile = layout.buildDirectory.file("reports/native-xray-elf-alignment.txt").get().asFile
        reportFile.parentFile.mkdirs()
        reportFile.writeText(
            buildString {
                appendLine("Nexo native Xray ELF alignment audit")
                appendLine("Required PT_LOAD p_align: >= 16384 bytes")
                report.forEach(::appendLine)
                appendLine()
                appendLine("Result: ${if (violations.isEmpty()) "PASS" else "FAIL"}")
            }
        )
        logger.lifecycle(report.joinToString(System.lineSeparator()))
        logger.lifecycle("ELF alignment report: ${reportFile.absolutePath}")
        check(violations.isEmpty()) {
            "One or more packaged Xray native libraries are not 16 KiB aligned. See ${reportFile.absolutePath}"
        }
    }
}
