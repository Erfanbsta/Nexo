package com.nexo.nativeapp.nativeengine

import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.io.path.createTempDirectory

class NativeXraySessionConfigPreparerTest {

    @Test
    fun validatesTheCanonicalTunConfigThroughPinnedLibXray() {
        val root = createTempDirectory(prefix = "nexo-libxray-preparer").toFile()
        val assets = assetInstaller(root)
        var testedJson: String? = null
        val api = NativeLibXrayApi { request ->
            val envelope = JSONObject(request)
            assertEquals("testXray", envelope.getString("method"))
            testedJson = envelope.getJSONObject("payload").getString("xrayJson")
            """{"success":true,"data":{},"error":""}"""
        }
        val preparer = NativeXraySessionConfigPreparer(
            assembler = NativeXrayConfigAssembler(portAllocator = { 24_321 }),
            libXray = api,
            assetInstaller = assets,
        )

        val result = kotlinx.coroutines.runBlocking {
            preparer.prepare(
                "{" + "\"outbounds\":[{\"tag\":\"proxy\",\"protocol\":\"vless\"}]}",
            )
        }

        assertTrue(result is NativeXraySessionConfigPreparer.Result.Ready)
        val validated = JSONObject(requireNotNull(testedJson))
        val inbound = validated.getJSONArray("inbounds").getJSONObject(0)
        assertEquals("tun", inbound.getString("protocol"))
        assertEquals(0, inbound.getInt("port"))
        assertTrue(validated.getJSONObject("env").has("xray.location.asset"))
    }

    @Test
    fun removedVmessAlterIdIsRejectedBeforeCallingPinnedRuntime() {
        val root = createTempDirectory(prefix = "nexo-vmess-alterid-policy").toFile()
        val assets = assetInstaller(root)
        var runtimeCalled = false
        val api = NativeLibXrayApi {
            runtimeCalled = true
            """{"success":true,"data":{},"error":""}"""
        }
        val preparer = NativeXraySessionConfigPreparer(
            assembler = NativeXrayConfigAssembler(portAllocator = { 24_324 }),
            libXray = api,
            assetInstaller = assets,
        )

        val result = kotlinx.coroutines.runBlocking {
            preparer.prepare(
                """{"outbounds":[{"tag":"proxy","protocol":"vmess","settings":{"vnext":[{"address":"node.example","port":443,"users":[{"id":"123e4567-e89b-12d3-a456-426614174000","alterId":1,"security":"auto"}]}]}}]}"""
            )
        }

        assertEquals(NativeXraySessionConfigPreparer.Result.InvalidProfileConfig, result)
        assertEquals(false, runtimeCalled)
    }

    @Test
    fun mapsPinnedLibXrayRejectionToEngineRejectedOutcome() {
        val root = createTempDirectory(prefix = "nexo-libxray-rejected").toFile()
        val assets = assetInstaller(root)
        val api = NativeLibXrayApi {
            """{"success":false,"data":null,"error":"engine rejected config"}"""
        }
        val preparer = NativeXraySessionConfigPreparer(
            assembler = NativeXrayConfigAssembler(portAllocator = { 24_323 }),
            libXray = api,
            assetInstaller = assets,
        )

        val result = kotlinx.coroutines.runBlocking {
            preparer.prepare(
                "{" + "\"outbounds\":[{\"tag\":\"proxy\",\"protocol\":\"vless\"}]}",
            )
        }

        assertEquals(NativeXraySessionConfigPreparer.Result.EngineRejectedConfig, result)
    }

    @Test
    fun missingGeodataStopsBeforeCallingPinnedRuntime() {
        val root = createTempDirectory(prefix = "nexo-missing-geodata").toFile()
        val assets = NativeXrayAssetInstaller(
            File(root, "assets"),
            NativeXrayAssetInstaller.AssetSource { throw IOException("Bundled geodata unavailable") },
            NativeXrayAssetInstaller.AtomicPublisher { staged, target -> staged.renameTo(target) },
        )
        var runtimeCalled = false
        val preparer = NativeXraySessionConfigPreparer(
            assembler = NativeXrayConfigAssembler(portAllocator = { 24_326 }),
            libXray = NativeLibXrayApi {
                runtimeCalled = true
                """{"success":true,"data":{},"error":""}"""
            },
            assetInstaller = assets,
        )

        val result = kotlinx.coroutines.runBlocking {
            preparer.prepare("""{"outbounds":[{"tag":"proxy","protocol":"vless"}]}""")
        }

        assertEquals(NativeXraySessionConfigPreparer.Result.RuntimeAssetsUnavailable, result)
        assertEquals(false, runtimeCalled)
    }

    private fun assetInstaller(root: File): NativeXrayAssetInstaller =
        NativeXrayAssetInstaller(
            File(root, "assets"),
            NativeXrayAssetInstaller.AssetSource { name ->
                ByteArrayInputStream(
                    when (name) {
                        NativeXrayAssetInstaller.GEOIP_ASSET -> "geoip".toByteArray()
                        NativeXrayAssetInstaller.GEOSITE_ASSET -> "geosite".toByteArray()
                        else -> throw IOException("Unexpected asset name")
                    },
                )
            },
            NativeXrayAssetInstaller.AtomicPublisher { staged, target -> staged.renameTo(target) },
        )

}
