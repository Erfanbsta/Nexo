package com.nexo.nativeapp.nativeengine

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NativeRuntimeProcessResourceTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test
    fun ownedChildClosesAndReapsExactlyOnce() {
        val nativeDir = temporaryFolder.newFolder("owned-native")
        val privateDir = temporaryFolder.newFolder("owned-private")
        val executable = File(nativeDir, "libxray.so")
        executable.writeText("#!/bin/sh\nexec sleep 30\n")
        assertTrue(executable.setExecutable(true))

        val supervisor = NativeRuntimeChildProcess(
            nativeDir,
            privateDir,
            startupGraceMillis = 20,
        )
        val resource = supervisor.startOwned("libxray.so", emptyList())
        assertTrue(resource.isAliveForTest())

        resource.close()
        resource.close()

        assertTrue(resource.isClosed)
        assertFalse(resource.isAliveForTest())
    }

    @Test
    fun sessionGroupStopsOwnedChildBeforeEarlierResources() {
        val nativeDir = temporaryFolder.newFolder("ordered-native")
        val privateDir = temporaryFolder.newFolder("ordered-private")
        val executable = File(nativeDir, "libxray.so")
        executable.writeText("#!/bin/sh\nexec sleep 30\n")
        assertTrue(executable.setExecutable(true))
        val resource = NativeRuntimeChildProcess(nativeDir, privateDir, startupGraceMillis = 20)
            .startOwned("libxray.so", emptyList())
        var dependencyClosed = false
        val group = NativeVpnSessionResourceGroup()
        group.add(java.io.Closeable {
            assertFalse("child must stop before its dependencies are released", resource.isAliveForTest())
            dependencyClosed = true
        })
        group.add(resource)

        group.close()

        assertTrue(dependencyClosed)
        assertFalse(resource.isAliveForTest())
        assertTrue(group.cleanupSucceeded())
    }
}
