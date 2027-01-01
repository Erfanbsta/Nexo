package com.nexo.nativeapp.nativeengine

import com.nexo.nativeapp.migration.NativeProfilePayloadParser
import com.nexo.nativeapp.migration.NativeSubscriptionParser
import java.util.Base64
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class NativeWireGuardConfigConverterTest {
    // Fixed dummy bytes, never real keys.
    private val key = Base64.getEncoder().encodeToString(ByteArray(32) { it.toByte() })
    private val encoded = key.replace("+", "%2B").replace("/", "%2F").replace("=", "%3D")

    private fun settings(config: String): JSONObject =
        JSONObject(config).getJSONArray("outbounds").getJSONObject(0).getJSONObject("settings")

    @Test
    fun convertsShareLink() {
        val settings = settings(
            NativeWireGuardConfigConverter.convert(
                "wireguard://$encoded@wg.example.com:51820?publickey=$encoded&address=10.0.0.2%2F32&reserved=1,2,3&mtu=1280&dns=1.1.1.1,8.8.8.8#home",
            ),
        )

        assertEquals(key, settings.getString("secretKey"))
        assertEquals(1280, settings.getInt("mtu"))
        assertEquals("wg.example.com:51820", settings.getJSONArray("peers").getJSONObject(0).getString("endpoint"))
        assertEquals(3, settings.getJSONArray("reserved").length())
        assertEquals("1.1.1.1", settings.getJSONArray("remoteDNS").getString(0))
    }

    @Test
    fun importsQuickConfigFileAndSubscription() {
        val conf = """
            [Interface]
            PrivateKey = $key
            Address = 10.0.0.2/32
            Address = fd00::2/128
            DNS = 1.1.1.1, 8.8.8.8

            [Peer]
            PublicKey = $key
            AllowedIPs = 0.0.0.0/0, ::/0
            Endpoint = [2001:db8::1]:51820
            PersistentKeepalive = 25
        """.trimIndent()

        val parsed = NativeProfilePayloadParser.parse(conf)
        val settings = settings(parsed.payload)

        assertEquals(2, settings.getJSONArray("address").length())
        assertEquals("8.8.8.8", settings.getJSONArray("remoteDNS").getString(1))
        assertEquals(25, settings.getJSONArray("peers").getJSONObject(0).getInt("keepAlive"))
        assertEquals(1, NativeSubscriptionParser.parse(conf).profiles.size)
        val base64Conf = Base64.getEncoder().encodeToString(conf.toByteArray(Charsets.UTF_8))
        assertEquals(1, NativeSubscriptionParser.parse(base64Conf).profiles.size)
    }

    @Test
    fun rejectsHostnameInWireGuardRemoteDns() {
        assertThrows(IllegalArgumentException::class.java) {
            NativeWireGuardConfigConverter.convert(
                "wireguard://$encoded@wg.example.com:51820?publickey=$encoded&dns=resolver.example",
            )
        }
    }

    @Test
    fun rejectsConflictingWireGuardAliasValues() {
        assertThrows(IllegalArgumentException::class.java) {
            NativeWireGuardConfigConverter.convert(
                "wireguard://$encoded@wg.example.com:51820?publickey=$encoded&address=10.0.0.2%2F32&ip=10.0.0.3%2F32",
            )
        }
    }

    @Test
    fun rejectsWgQuickOptionsThatWouldBeDropped() {
        val config = """
            [Interface]
            PrivateKey = $key
            Address = 10.0.0.2/32
            PostUp = iptables -A OUTPUT
            [Peer]
            PublicKey = $key
            Endpoint = wg.example.com:51820
        """.trimIndent()
        assertThrows(IllegalArgumentException::class.java) {
            NativeWireGuardConfigConverter.convertQuickConfig(config)
        }
    }

    @Test
    fun rejectsUnknownShareLinkOptionsInsteadOfDroppingThem() {
        assertThrows(IllegalArgumentException::class.java) {
            NativeWireGuardConfigConverter.convert("wireguard://$encoded@wg.example.com:51820?publickey=$encoded&unknown=true")
        }
    }

    @Test
    fun rejectsBrokenKeysAndMissingPeer() {
        assertThrows(IllegalArgumentException::class.java) {
            NativeWireGuardConfigConverter.convert("wireguard://short@wg.example.com:51820?publickey=$encoded")
        }
        assertThrows(IllegalArgumentException::class.java) {
            NativeWireGuardConfigConverter.convertQuickConfig("[Interface]\nPrivateKey = $key")
        }
    }
}
