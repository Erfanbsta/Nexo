package com.nexo.nativeapp.nativeengine

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NativeRuntimeChildProcessTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test
    fun startsAndStopsPackagedChildWithoutExposingItsOutput() {
        val nativeDir = temporaryFolder.newFolder("native")
        val privateDir = temporaryFolder.newFolder("private")
        createExecutable(nativeDir, "libxray.so", "#!/bin/sh\necho secret-config-token >&2\nexec sleep 30\n")
        val supervisor = NativeRuntimeChildProcess(nativeDir, privateDir, startupGraceMillis = 50)
        val process = supervisor.start("libxray.so", emptyList())

        assertTrue(NativeProcessCompat.isAlive(process))
        supervisor.stop(process)
        assertFalse(NativeProcessCompat.isAlive(process))
    }

    @Test
    fun drainsLargeStdoutAndStderrWithoutBlockingChildProgress() {
        val nativeDir = temporaryFolder.newFolder("chatty-native")
        val privateDir = temporaryFolder.newFolder("chatty-private")
        val completedMarker = File(privateDir, "output-drain-complete")
        createExecutable(
            nativeDir,
            "libxray.so",
            "#!/bin/sh\ni=0\nwhile [ \$i -lt 10000 ]; do echo private-output; echo private-error >&2; i=\$((i+1)); done\nprintf done > \"\$1\"\nexec sleep 30\n",
        )
        val supervisor = NativeRuntimeChildProcess(nativeDir, privateDir, startupGraceMillis = 100)
        val process = supervisor.start("libxray.so", listOf(completedMarker.absolutePath))

        try {
            val deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5)
            while (!completedMarker.isFile && NativeProcessCompat.isAlive(process) && System.nanoTime() < deadline) {
                Thread.sleep(10)
            }
            assertTrue("child stalled before finishing output because a pipe was not drained", completedMarker.isFile)
            assertTrue(NativeProcessCompat.isAlive(process))
        } finally {
            supervisor.stop(process)
        }
        assertFalse(NativeProcessCompat.isAlive(process))
    }

    @Test
    fun appliesOnlyExplicitlyAllowlistedRuntimeEnvironment() {
        val nativeDir = temporaryFolder.newFolder("environment-native")
        val privateDir = temporaryFolder.newFolder("environment-private")
        val markerFile = File(privateDir, "environment.txt")
        createExecutable(
            nativeDir,
            "libxray.so",
            "#!/bin/sh\nenv > \"\$1\"\nexec sleep 30\n",
        )
        val supervisor = NativeRuntimeChildProcess(nativeDir, privateDir, startupGraceMillis = 50)
        val resource = supervisor.startOwned(
            "libxray.so",
            listOf(markerFile.absolutePath),
            mapOf(
                NativeXrayAssetInstaller.XRAY_ASSET_ENV_ALIAS to privateDir.absolutePath,
                NativeXrayAssetInstaller.XRAY_ASSET_ENV to privateDir.absolutePath,
                NativeRuntimeChildProcess.PROTECT_SOCKET_ENVIRONMENT_KEY to "nexo-protect-test-session",
            ),
        )
        try {
            assertTrue(markerFile.isFile)
            assertTrue(
                "Unexpected child environment: " + markerFile.readText(),
                markerFile.readText().contains("FLUTTER_VLESS_PROTECT_SOCKET=nexo-protect-test-session") &&
                    markerFile.readText().contains("XRAY_LOCATION_ASSET=${privateDir.absolutePath}") &&
                    !markerFile.readText().contains("xray.location.asset=") &&
                    !markerFile.readText().contains("XRAY_TUN_FD="),
            )
            assertTrue(resource.isAlive)
        } finally {
            resource.close()
        }
        assertFalse(resource.isAlive)
    }

    @Test
    fun inheritsOnlyRequiredAndroidRuntimeEnvironmentKeys() {
        val nativeDir = temporaryFolder.newFolder("filtered-environment-native")
        val privateDir = temporaryFolder.newFolder("filtered-environment-private")
        val markerFile = File(privateDir, "filtered-environment.txt")
        createExecutable(nativeDir, "libxray.so", "#!/bin/sh\nenv > \"\$1\"\nexec sleep 30\n")
        val supervisor = NativeRuntimeChildProcess(
            nativeDir,
            privateDir,
            startupGraceMillis = 50,
            parentEnvironment = mapOf(
                "PATH" to "/usr/bin:/bin",
                "LD_LIBRARY_PATH" to "/system/lib64:/data/app/lib",
                "ANDROID_ROOT" to "/system",
                "ANDROID_DATA" to "/data",
                "UNTRUSTED_APP_SECRET" to "must-not-leak",
                "FLUTTER_VLESS_PROTECT_SOCKET" to "legacy-parent-socket",
                "XRAY_TUN_FD" to "99",
            ),
        )
        val process = supervisor.start("libxray.so", listOf(markerFile.absolutePath))
        try {
            val environment = markerFile.readText()
            assertTrue(environment.contains("PATH=/usr/bin:/bin"))
            assertTrue(environment.contains("LD_LIBRARY_PATH=/system/lib64:/data/app/lib"))
            assertTrue(environment.contains("ANDROID_ROOT=/system"))
            assertTrue(environment.contains("ANDROID_DATA=/data"))
            assertFalse(environment.contains("UNTRUSTED_APP_SECRET"))
            assertFalse(environment.contains("FLUTTER_VLESS_PROTECT_SOCKET"))
            assertFalse(environment.contains("XRAY_TUN_FD"))
        } finally {
            supervisor.stop(process)
        }
    }

    @Test
    fun rejectsLegacyTunFdAndUnknownEnvironmentOverrides() {
        val nativeDir = temporaryFolder.newFolder("environment-reject-native")
        val privateDir = temporaryFolder.newFolder("environment-reject-private")
        createExecutable(nativeDir, "libxray.so", "#!/bin/sh\nexec sleep 10\n")
        val supervisor = NativeRuntimeChildProcess(nativeDir, privateDir)

        assertTrue(runCatching {
            supervisor.start("libxray.so", emptyList(), mapOf("XRAY_TUN_FD" to "3"))
        }.isFailure)
        assertTrue(runCatching {
            supervisor.start("libxray.so", emptyList(), mapOf("UNTRUSTED_ENV" to "value"))
        }.isFailure)
        assertTrue(runCatching {
            supervisor.start("libxray.so", emptyList(), mapOf(
                NativeRuntimeChildProcess.PROTECT_SOCKET_ENVIRONMENT_KEY to "",
            ))
        }.isFailure)
    }

    @Test
    fun rejectsExecutableOutsidePackagedRuntimeDirectory() {
        val nativeDir = temporaryFolder.newFolder("native")
        val privateDir = temporaryFolder.newFolder("private")
        val outside = temporaryFolder.newFile("outside.sh")
        outside.writeText("#!/bin/sh\nexec sleep 10\n")
        assertTrue(outside.setExecutable(true))

        val failure = runCatching {
            NativeRuntimeChildProcess(nativeDir, privateDir).start(outside.absolutePath, emptyList())
        }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
    }

    @Test
    fun reapsChildThatExitsDuringStartupWithoutReturningItAsReady() {
        val nativeDir = temporaryFolder.newFolder("exited-native")
        val privateDir = temporaryFolder.newFolder("exited-private")
        createExecutable(nativeDir, "libxray.so", "#!/bin/sh\necho private-details\nexit 7\n")

        val failure = runCatching {
            NativeRuntimeChildProcess(nativeDir, privateDir, startupGraceMillis = 200)
                .start("libxray.so", emptyList())
        }.exceptionOrNull()
        assertTrue(failure is IllegalStateException)
        assertTrue(failure?.message?.contains("private-details") == false)
    }

    @Test
    fun concurrentBoundedWaitsShareOneProcessReaper() {
        val nativeDir = temporaryFolder.newFolder("reaper-native")
        val privateDir = temporaryFolder.newFolder("reaper-private")
        createExecutable(nativeDir, "libxray.so", "#!/bin/sh\nexec sleep 10\n")
        val process = NativeRuntimeChildProcess(nativeDir, privateDir, startupGraceMillis = 10)
            .start("libxray.so", emptyList())
        try {
            assertFalse(NativeProcessCompat.awaitExit(process, 10))
            assertFalse(NativeProcessCompat.awaitExit(process, 10))
            assertEquals(1, NativeProcessCompat.reaperCountForTest())
        } finally {
            assertTrue(NativeProcessCompat.terminateAndReap(process, 3_000))
        }
    }

    @Test
    fun rejectsCommandArgumentsWithNulOrExcessiveLength() {
        val nativeDir = temporaryFolder.newFolder("invalid-native")
        val privateDir = temporaryFolder.newFolder("invalid-private")
        createExecutable(nativeDir, "libxray.so", "#!/bin/sh\nexec sleep 10\n")
        val supervisor = NativeRuntimeChildProcess(nativeDir, privateDir)

        assertTrue(runCatching { supervisor.start("libxray.so", listOf("bad\u0000arg")) }.isFailure)
        assertTrue(runCatching { supervisor.start("libxray.so", listOf("x".repeat(4_097))) }.isFailure)
    }

    private fun createExecutable(directory: File, name: String, contents: String) {
        val file = File(directory, name)
        file.writeText(contents)
        assertTrue(file.setExecutable(true))
    }
}
