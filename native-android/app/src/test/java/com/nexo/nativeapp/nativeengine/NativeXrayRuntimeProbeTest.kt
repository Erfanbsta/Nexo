package com.nexo.nativeapp.nativeengine

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NativeXrayRuntimeProbeTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test fun readsVersionFromPinnedPackagedExecutable() {
        val nativeDir = temporaryFolder.newFolder("native")
        val privateDir = temporaryFolder.newFolder("private")
        val executable = File(nativeDir, "libxray.so")
        executable.writeText("#!/bin/sh\nprintf 'Xray 26.11.9 (test runtime)\\n'\n")
        assertTrue(executable.setExecutable(true))
        assertEquals("26.11.9", NativeXrayRuntimeProbe(nativeDir, privateDir).inspect().version)
    }

    @Test fun rejectsUnexpectedRuntimeVersion() {
        val nativeDir = temporaryFolder.newFolder("unexpected-native")
        val privateDir = temporaryFolder.newFolder("unexpected-private")
        val executable = File(nativeDir, "libxray.so")
        executable.writeText("#!/bin/sh\nprintf 'Xray 26.10.31 (unexpected runtime)\\n'\n")
        assertTrue(executable.setExecutable(true))

        val failure = runCatching {
            NativeXrayRuntimeProbe(nativeDir, privateDir).inspect()
        }.exceptionOrNull()

        assertTrue(failure is IllegalStateException)
        assertEquals(
            "The packaged Xray runtime does not match the pinned version.",
            failure?.message,
        )
    }

    @Test fun failsClosedWhenExecutableMissing() {
        val nativeDir = temporaryFolder.newFolder("empty-native")
        val privateDir = temporaryFolder.newFolder("private-empty")
        val failure = runCatching { NativeXrayRuntimeProbe(nativeDir, privateDir).inspect() }.exceptionOrNull()
        assertTrue(failure is IllegalStateException)
    }
}
