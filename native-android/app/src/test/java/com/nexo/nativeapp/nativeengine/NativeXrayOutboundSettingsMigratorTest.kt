package com.nexo.nativeapp.nativeengine

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeXrayOutboundSettingsMigratorTest {
    @Test
    fun migratesVlessAndVmessVnextToFlatSettings() {
        val outbounds = JSONArray()
            .put(outbound("vless", """{"vnext":[{"address":"vless.example","port":443,"users":[{"id":"uuid","encryption":"none","flow":"xtls-rprx-vision"}]}]}"""))
            .put(outbound("vmess", """{"vnext":[{"address":"vmess.example","port":8443,"users":[{"id":"uuid","alterId":0,"security":"auto"}]}]}"""))

        assertEquals(2, NativeXrayOutboundSettingsMigrator.migrate(outbounds))

        val vless = outbounds.getJSONObject(0).getJSONObject("settings")
        assertEquals("vless.example", vless.getString("address"))
        assertEquals(443, vless.getInt("port"))
        assertEquals("uuid", vless.getString("id"))
        assertEquals("none", vless.getString("encryption"))
        assertEquals("xtls-rprx-vision", vless.getString("flow"))
        assertFalse(vless.has("vnext"))

        val vmess = outbounds.getJSONObject(1).getJSONObject("settings")
        assertEquals("vmess.example", vmess.getString("address"))
        assertEquals(8443, vmess.getInt("port"))
        assertEquals("uuid", vmess.getString("id"))
        assertEquals(0, vmess.getInt("alterId"))
        assertEquals("auto", vmess.getString("security"))
        assertFalse(vmess.has("vnext"))
    }

    @Test
    fun migratesTrojanAndShadowsocksServerSettings() {
        val outbounds = JSONArray()
            .put(outbound("trojan", """{"servers":[{"address":"trojan.example","port":443,"password":"secret"}]}"""))
            .put(outbound("shadowsocks", """{"servers":[{"address":"ss.example","port":8388,"method":"aes-128-gcm","password":"secret"}]}"""))

        assertEquals(2, NativeXrayOutboundSettingsMigrator.migrate(outbounds))

        val trojan = outbounds.getJSONObject(0).getJSONObject("settings")
        assertEquals("trojan.example", trojan.getString("address"))
        assertEquals(443, trojan.getInt("port"))
        assertEquals("secret", trojan.getString("password"))
        assertFalse(trojan.has("servers"))

        val shadowsocks = outbounds.getJSONObject(1).getJSONObject("settings")
        assertEquals("ss.example", shadowsocks.getString("address"))
        assertEquals(8388, shadowsocks.getInt("port"))
        assertEquals("aes-128-gcm", shadowsocks.getString("method"))
        assertEquals("secret", shadowsocks.getString("password"))
        assertFalse(shadowsocks.has("servers"))
    }

    @Test
    fun migratesSocksAndHttpCredentialsToFlatUserAndPass() {
        val outbounds = JSONArray()
            .put(outbound("socks", """{"servers":[{"address":"socks.example","port":1080,"users":[{"user":"alice","pass":"socks-secret"}]}]}"""))
            .put(outbound("http", """{"servers":[{"address":"http.example","port":8080,"users":[{"user":"bob","pass":"http-secret"}]}]}"""))

        assertEquals(2, NativeXrayOutboundSettingsMigrator.migrate(outbounds))

        val socks = outbounds.getJSONObject(0).getJSONObject("settings")
        assertEquals("alice", socks.getString("user"))
        assertEquals("socks-secret", socks.getString("pass"))
        assertFalse(socks.has("servers"))
        assertFalse(socks.has("users"))

        val http = outbounds.getJSONObject(1).getJSONObject("settings")
        assertEquals("bob", http.getString("user"))
        assertEquals("http-secret", http.getString("pass"))
        assertFalse(http.has("servers"))
        assertFalse(http.has("users"))
    }

    @Test
    fun assemblerMigratesLegacyVlessBeforeReturningTheLibXraySessionConfig() {
        val raw = """{"outbounds":[{"tag":"proxy","protocol":"vless","settings":{"vnext":[{"address":"proxy.example","port":443,"users":[{"id":"123e4567-e89b-12d3-a456-426614174000","encryption":"none","flow":"xtls-rprx-vision"}]}]}}]}"""

        val session = NativeXrayConfigAssembler(portAllocator = { 24_321 }).assemble(raw)
        val outbounds = JSONObject(session.json).getJSONArray("outbounds")
        val proxy = (0 until outbounds.length())
            .map { outbounds.getJSONObject(it) }
            .single { it.optString("tag") == "proxy" }
        val settings = proxy.getJSONObject("settings")

        assertEquals("proxy.example", settings.getString("address"))
        assertEquals(443, settings.getInt("port"))
        assertEquals("123e4567-e89b-12d3-a456-426614174000", settings.getString("id"))
        assertEquals("none", settings.getString("encryption"))
        assertEquals("xtls-rprx-vision", settings.getString("flow"))
        assertFalse(settings.has("vnext"))
    }

    @Test
    fun leavesAlreadyFlatSettingsAndUnrelatedOutboundsUntouched() {
        val outbounds = JSONArray()
            .put(outbound("vless", """{"address":"flat.example","port":443,"id":"uuid","encryption":"none"}"""))
            .put(outbound("freedom", """{}"""))

        assertEquals(0, NativeXrayOutboundSettingsMigrator.migrate(outbounds))
        assertEquals("flat.example", outbounds.getJSONObject(0).getJSONObject("settings").getString("address"))
        assertTrue(outbounds.getJSONObject(1).getJSONObject("settings").length() == 0)
    }

    @Test
    fun rejectsMultipleLegacyServersAndUsersWithoutDroppingEntries() {
        val multipleServers = JSONArray().put(outbound("trojan",
            """{"servers":[{"address":"one.example","port":443,"password":"one"},{"address":"two.example","port":443,"password":"two"}]}"""))
        assertRejected(multipleServers)

        val multipleUsers = JSONArray().put(outbound("vless",
            """{"vnext":[{"address":"one.example","port":443,"users":[{"id":"one"},{"id":"two"}]}]}"""))
        assertRejected(multipleUsers)
    }

    @Test
    fun rejectsConflictingFlatAndLegacyFields() {
        val outbounds = JSONArray().put(outbound("trojan",
            """{"address":"flat.example","servers":[{"address":"nested.example","port":443,"password":"secret"}]}"""))
        assertRejected(outbounds)
    }

    private fun outbound(protocol: String, settings: String) =
        JSONObject().put("tag", "proxy").put("protocol", protocol)
            .put("settings", JSONObject(settings))

    private fun assertRejected(outbounds: JSONArray) {
        try {
            NativeXrayOutboundSettingsMigrator.migrate(outbounds)
            throw AssertionError("Lossy legacy outbound migration must be rejected.")
        } catch (_: IllegalArgumentException) {
            // Expected: never discard multi-server/user data or overwrite flat settings.
        }
    }
}
