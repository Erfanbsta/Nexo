package com.nexo.nativeapp.nativeengine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NativeRuntimeConfigFileResourceTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test
    fun ownedConfigIsDeletedOnCloseAndCloseIsIdempotent() {
        val privateDir = temporaryFolder.newFolder("owned-config")
        val resource = NativeRuntimeConfigFile(privateDir)
            .writeOwned("""{"outbounds":[{"protocol":"vless"}]}""")

        assertTrue(resource.existsForTest())
        resource.close()
        resource.close()

        assertTrue(resource.isClosed)
        assertFalse(resource.existsForTest())
    }

    @Test
    fun xrayJsonAndTun2SocksYamlUseDistinctOwnedFiles() {
        val privateDir = temporaryFolder.newFolder("separate-runtime-configs")
        val xray = NativeRuntimeConfigFile(privateDir).writeOwned("""{"outbounds":[]}""")
        val forwarder = NativeRuntimeConfigFile(
            privateDir,
            fileName = NativeRuntimeConfigFile.TUN2SOCKS_CONFIG_FILE_NAME,
        ).writeOwned("proxy: 'socks5://127.0.0.1:10808'\nmtu: 1500\n")

        assertTrue(xray.fileForLaunch().name == NativeRuntimeConfigFile.XRAY_CONFIG_FILE_NAME)
        assertTrue(forwarder.fileForLaunch().name == NativeRuntimeConfigFile.TUN2SOCKS_CONFIG_FILE_NAME)
        assertTrue(xray.existsForTest())
        assertTrue(forwarder.existsForTest())

        xray.close()

        assertFalse(xray.existsForTest())
        assertTrue("closing Xray config must not remove tun2socks YAML", forwarder.existsForTest())
        forwarder.close()
        assertFalse(forwarder.existsForTest())
    }

    @Test
    fun sessionGroupDeletesConfigAfterChildResourceCloses() {
        val privateDir = temporaryFolder.newFolder("ordered-config")
        val config = NativeRuntimeConfigFile(privateDir)
            .writeOwned("""{"outbounds":[{"protocol":"vless"}]}""")
        var childStopped = false
        val group = NativeVpnSessionResourceGroup()
        group.add(config)
        group.add(java.io.Closeable {
            assertTrue("session config must remain until child shutdown", config.existsForTest())
            childStopped = true
        })

        group.close()

        assertTrue(childStopped)
        assertFalse(config.existsForTest())
        assertTrue(group.cleanupSucceeded())
    }
}
