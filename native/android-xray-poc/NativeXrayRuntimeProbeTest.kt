package com.nexo.nexo_vpn.nativeengine

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NativeXrayRuntimeProbeTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun readsVersionFromThePackagedNativeExecutable() {
        val nativeLibraryDir = temporaryFolder.newFolder("native")
        val workingDirectory = temporaryFolder.newFolder("private")
        val executable = File(nativeLibraryDir, "libxray.so")
        executable.writeText("#!/bin/sh\nprintf 'Xray 26.11.9 (test runtime)\\n'\n")
        assertTrue(executable.setExecutable(true))

        val result = NativeXrayRuntimeProbe(nativeLibraryDir, workingDirectory).inspect()

        assertEquals("26.11.9", result.version)
    }

    @Test
    fun rejectsAnUnavailableNativeExecutable() {
        val nativeLibraryDir = temporaryFolder.newFolder("empty-native")
        val workingDirectory = temporaryFolder.newFolder("private-empty")

        val failure = runCatching {
            NativeXrayRuntimeProbe(nativeLibraryDir, workingDirectory).inspect()
        }.exceptionOrNull()

        assertTrue(failure is IllegalStateException)
    }
}
