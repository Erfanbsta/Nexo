package com.nexo.nativeapp.nativeengine

import com.nexo.nativeapp.data.MigrationRecordEntity
import com.nexo.nativeapp.data.ProfileRepository
import com.nexo.nativeapp.domain.ProfileReference
import com.nexo.nativeapp.security.ProfilePayloadCipher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class NativeProfileConfigResolverProtocolTest {
    @Test
    fun resolverDispatchesTrojanAndVmessShareLinks() = runTest {
        val trojan = "trojan://secret@server.example:443?security=tls"
        val trojanConfig = JSONObject(NativeProfileConfigResolver(FakeRepository(trojan), Cipher).resolve("p"))
        assertEquals("trojan", trojanConfig.getJSONArray("outbounds").getJSONObject(0).getString("protocol"))

        val vmessJson = """{"add":"server.example","port":"443","id":"123e4567-e89b-12d3-a456-426614174000","net":"tcp","tls":"tls"}"""
        val vmess = "vmess://" + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(vmessJson.toByteArray())
        val vmessConfig = JSONObject(NativeProfileConfigResolver(FakeRepository(vmess), Cipher).resolve("p"))
        assertEquals("vmess", vmessConfig.getJSONArray("outbounds").getJSONObject(0).getString("protocol"))

        val ssAuth = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString("aes-128-gcm:secret".toByteArray())
        val ssConfig = JSONObject(NativeProfileConfigResolver(FakeRepository("ss://$ssAuth@server.example:8388"), Cipher).resolve("p"))
        assertEquals("shadowsocks", ssConfig.getJSONArray("outbounds").getJSONObject(0).getString("protocol"))

        val socksConfig = JSONObject(NativeProfileConfigResolver(FakeRepository("socks5://user:pass@server.example:1080"), Cipher).resolve("p"))
        assertEquals("socks", socksConfig.getJSONArray("outbounds").getJSONObject(0).getString("protocol"))

        val httpConfig = JSONObject(NativeProfileConfigResolver(FakeRepository("http://user:pass@proxy.example:8080"), Cipher).resolve("p"))
        assertEquals("http", httpConfig.getJSONArray("outbounds").getJSONObject(0).getString("protocol"))

        val httpsConfig = JSONObject(NativeProfileConfigResolver(FakeRepository("https://user:pass@proxy.example:443"), Cipher).resolve("p"))
        val httpsOutbound = httpsConfig.getJSONArray("outbounds").getJSONObject(0)
        assertEquals("http", httpsOutbound.getString("protocol"))
        assertEquals("tls", httpsOutbound.getJSONObject("streamSettings").getString("security"))

        val hysteriaConfig = JSONObject(NativeProfileConfigResolver(FakeRepository("hysteria2://secret@server.example:443"), Cipher).resolve("p"))
        val hysteriaOutbound = hysteriaConfig.getJSONArray("outbounds").getJSONObject(0)
        assertEquals("hysteria", hysteriaOutbound.getString("protocol"))
        assertEquals(2, hysteriaOutbound.getJSONObject("settings").getInt("version"))
    }

    @Test
    fun resolverDispatchesMasqueAndStandaloneCustomOutboundJson() = runTest {
        val masque = JSONObject(
            NativeProfileConfigResolver(
                FakeRepository("masque://masque.example:443?type=masque&alpn=h3"),
                Cipher,
            ).resolve("p"),
        )
        assertEquals("masque", masque.getJSONArray("outbounds").getJSONObject(0).getString("protocol"))

        val custom = """{"tag":"custom-proxy","protocol":"socks","settings":{"servers":[{"address":"proxy.example","port":1080}]}}"""
        val customConfig = JSONObject(NativeProfileConfigResolver(FakeRepository(custom), Cipher).resolve("p"))
        assertEquals("socks", customConfig.getJSONArray("outbounds").getJSONObject(0).getString("protocol"))
        assertEquals("proxy", customConfig.getJSONArray("outbounds").getJSONObject(0).getString("tag"))
    }

    @Test
    fun resolverDispatchesShadowsocksAndSocksLinks() = runTest {
        val ssCredentials = java.util.Base64.getUrlEncoder().withoutPadding()
            .encodeToString("aes-128-gcm:secret".toByteArray())
        val ssConfig = JSONObject(NativeProfileConfigResolver(FakeRepository("ss://$ssCredentials@server.example:8388"), Cipher).resolve("p"))
        assertEquals("shadowsocks", ssConfig.getJSONArray("outbounds").getJSONObject(0).getString("protocol"))
        val socksConfig = JSONObject(NativeProfileConfigResolver(FakeRepository("socks5://user:pass@proxy.example:1080"), Cipher).resolve("p"))
        assertEquals("socks", socksConfig.getJSONArray("outbounds").getJSONObject(0).getString("protocol"))
    }

    private class FakeRepository(payload: String) : ProfileRepository {
        private val profile = ProfileReference("p", "Test", payload, 0)
        override fun observeProfiles(): Flow<List<ProfileReference>> = flowOf(listOf(profile))
        override suspend fun save(profile: ProfileReference) = Unit
        override suspend fun remove(id: String) = Unit
        override suspend fun clear() = Unit
        override suspend fun importBatch(profiles: List<ProfileReference>, migrationRecord: MigrationRecordEntity) = Unit
        override suspend fun getMigrationRecord(migrationId: String): MigrationRecordEntity? = null
        override suspend fun existingProfileIds(): Set<String> = setOf(profile.id)
        override suspend fun findById(id: String): ProfileReference? = profile.takeIf { it.id == id }
    }

    private object Cipher : ProfilePayloadCipher {
        override fun encrypt(plaintext: ByteArray): String = plaintext.decodeToString()
        override fun decrypt(encoded: String): ByteArray = encoded.toByteArray()
    }
}
