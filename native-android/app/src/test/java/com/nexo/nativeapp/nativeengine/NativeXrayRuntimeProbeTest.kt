package com.nexo.nativeapp.nativeengine

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NativeXrayRuntimeProbeTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test fun readsVersionFromPinnedPackagedExecutableWhenForwarderIsPresent() {
        val nativeDir = temporaryFolder.newFolder("native")
        val privateDir = temporaryFolder.newFolder("private")
        createExecutable(nativeDir, "libxray.so", runtimeScript("26.11.9", 1))
        createExecutable(nativeDir, "libtun2socks.so", "#!/bin/sh\nexit 0\n")

        assertEquals("26.11.9", NativeXrayRuntimeProbe(nativeDir, privateDir).inspect().version)
    }

    @Test fun rejectsUnexpectedRuntimeVersion() {
        val nativeDir = temporaryFolder.newFolder("unexpected-native")
        val privateDir = temporaryFolder.newFolder("unexpected-private")
        createExecutable(nativeDir, "libxray.so", runtimeScript("26.10.31", 1))
        createExecutable(nativeDir, "libtun2socks.so", "#!/bin/sh\nexit 0\n")

        val failure = runCatching {
            NativeXrayRuntimeProbe(nativeDir, privateDir).inspect()
        }.exceptionOrNull()

        assertTrue(failure is IllegalStateException)
        assertEquals(
            "The packaged Xray runtime does not match the pinned version.",
            failure?.message,
        )
    }

    @Test fun failsClosedWhenGeodataCapabilityIsMissing() {
        val nativeDir = temporaryFolder.newFolder("missing-geodata-capability-native")
        val privateDir = temporaryFolder.newFolder("missing-geodata-capability-private")
        createExecutable(nativeDir, "libxray.so", runtimeScript("26.11.9", 0))
        createExecutable(nativeDir, "libtun2socks.so", "#!/bin/sh\\nexit 0\\n")

        val failure = runCatching {
            NativeXrayRuntimeProbe(nativeDir, privateDir).inspect()
        }.exceptionOrNull()

        assertTrue(failure is IllegalStateException)
        assertEquals(
            "The packaged Xray runtime does not expose the required GeoIP/GeoSite capability.",
            failure?.message,
        )
    }

    @Test fun failsClosedWhenTunForwarderIsMissing() {
        val nativeDir = temporaryFolder.newFolder("missing-forwarder-native")
        val privateDir = temporaryFolder.newFolder("missing-forwarder-private")
        createExecutable(nativeDir, "libxray.so", "#!/bin/sh\nprintf 'Xray 26.11.9 (test runtime)\\n'\n")

        val failure = runCatching {
            NativeXrayRuntimeProbe(nativeDir, privateDir).inspect()
        }.exceptionOrNull()

        assertTrue(failure is IllegalStateException)
        assertEquals("The packaged TUN forwarder is unavailable.", failure?.message)
    }

    @Test fun failsClosedWhenXrayExecutableIsMissing() {
        val nativeDir = temporaryFolder.newFolder("empty-native")
        val privateDir = temporaryFolder.newFolder("private-empty")
        createExecutable(nativeDir, "libtun2socks.so", "#!/bin/sh\nexit 0\n")

        val failure = runCatching { NativeXrayRuntimeProbe(nativeDir, privateDir).inspect() }.exceptionOrNull()
        assertTrue(failure is IllegalStateException)
        assertEquals("The packaged Xray executable is unavailable", failure?.message)
    }

    private fun runtimeScript(version: String, capabilities: Int): String =
        "#!/bin/sh\\n" +
            "if [ \"\$1\" = \"version\" ]; then printf 'Xray $version (test runtime)\\\\n'; " +
            "elif [ \"\$1\" = \"native-services\" ]; then " +
            "printf '{\\\"stage\\\":\\\"capabilities\\\",\\\"code\\\":0,\\\"managed_service_lifetimes\\\":$capabilities}\\\\n'; fi\\n"

    private fun createExecutable(directory: File, name: String, contents: String) {
        val file = File(directory, name)
        file.writeText(contents)
        assertTrue(file.setExecutable(true))
    }
}
