package com.nexo.nativeapp.nativeengine

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NativeTun2SocksRuntimeLauncherTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test
    fun startsForwarderWithPinnedArgumentsAndOwnsSocketAndProcess() {
        val nativeDir = temporaryFolder.newFolder("forwarder-native")
        val privateDir = temporaryFolder.newFolder("forwarder-private")
        val argsFile = File(privateDir, "forwarder-args.txt")
        createExecutable(nativeDir, "libxray.so", "#!/bin/sh\nexec sleep 30\n")
        createExecutable(
            nativeDir,
            "libtun2socks.so",
            "#!/bin/sh\nprintf '%s\\n' \"\$@\" > '${argsFile.absolutePath}'\nexec sleep 30\n",
        )
        val supervisor = NativeRuntimeChildProcess(nativeDir, privateDir, startupGraceMillis = 20)
        val group = NativeVpnSessionResourceGroup()
        val xrayConfig = NativeRuntimeConfigFile(privateDir).writeOwned("""{"outbounds":[]}""")
        assertTrue(group.add(xrayConfig))
        val xray = supervisor.startOwned("libxray.so", emptyList())
        assertTrue(group.add(xray))
        val tunConfig = NativeRuntimeConfigFile(
            privateDir,
            fileName = NativeRuntimeConfigFile.TUN2SOCKS_CONFIG_FILE_NAME,
        ).writeOwned("proxy: 'socks5://127.0.0.1:10808'\nmtu: 1500\n")
        assertTrue(group.add(tunConfig))

        val forwarder = NativeTun2SocksRuntimeLauncher(supervisor, privateDir)
            .startOwned(tunConfig, xray, group)
        try {
            assertTrue(forwarder.isAlive)
            assertTrue(argsFile.isFile)
            val args = argsFile.readLines()
            assertEquals("-sock-path", args[0])
            assertEquals(forwarder.socketPath.absolutePath, args[1])
            assertEquals("-config", args[2])
            assertEquals(tunConfig.fileForLaunch().absolutePath, args[3])
            assertTrue(forwarder.socketPath.parentFile == privateDir.canonicalFile)
            assertTrue(forwarder.socketPath.name.startsWith("nexo-tun-fd-"))
            forwarder.socketPath.writeText("socket placeholder")
            forwarder.close()
            forwarder.close()
        } finally {
            group.close()
        }
        assertFalse(forwarder.isAlive)
        assertFalse(forwarder.socketPath.exists())
        assertFalse(tunConfig.existsForTest())
        assertFalse(xrayConfig.existsForTest())
        assertTrue(group.cleanupSucceeded())
    }

    @Test
    fun rejectsForwarderWithoutSessionOwnedLiveXray() {
        val nativeDir = temporaryFolder.newFolder("orphan-native")
        val privateDir = temporaryFolder.newFolder("orphan-private")
        createExecutable(nativeDir, "libtun2socks.so", "#!/bin/sh\nexec sleep 30\n")
        createExecutable(nativeDir, "libxray.so", "#!/bin/sh\nexec sleep 30\n")
        val supervisor = NativeRuntimeChildProcess(nativeDir, privateDir, startupGraceMillis = 10)
        val orphanXray = supervisor.startOwned("libxray.so", emptyList())
        val config = NativeRuntimeConfigFile(
            privateDir,
            fileName = NativeRuntimeConfigFile.TUN2SOCKS_CONFIG_FILE_NAME,
        ).writeOwned("proxy: 'socks5://127.0.0.1:10808'\n")
        val group = NativeVpnSessionResourceGroup()
        assertTrue(group.add(config))

        try {
            assertTrue(runCatching {
                NativeTun2SocksRuntimeLauncher(supervisor, privateDir)
                    .startOwned(config, orphanXray, group)
            }.isFailure)
        } finally {
            orphanXray.close()
            group.close()
        }
    }

    private fun createExecutable(directory: File, name: String, contents: String) {
        val file = File(directory, name)
        file.writeText(contents)
        assertTrue(file.setExecutable(true))
    }
}
