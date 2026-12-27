package com.nexo.nativeapp.migration

import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class ShareLinkFieldsTest {
    private val id = "11111111-1111-1111-1111-111111111111"
    private val trojan =
        "trojan://pw@192.0.2.1:8443?path=%2Fws&security=tls&host=example.com&type=ws&sni=example.com#My%20node"

    @Test fun unchangedValuesReturnTheOriginalLink() {
        assertEquals(trojan, ShareLinkFields.write(trojan, ShareLinkFields.read(trojan)!!))
    }

    @Test fun editsOnlyTheChangedFields() {
        val values = ShareLinkFields.read(trojan)!!
        assertEquals("pw", values.secret)
        assertEquals(
            "trojan://p%40ss%20word@new.example.com:443?path=%2Fws&security=tls&host=example.com&type=ws&sni=cdn.example.com#My%20node",
            ShareLinkFields.write(
                trojan,
                values.copy(address = "new.example.com", port = "443", secret = "p@ss word", sni = "cdn.example.com"),
            ),
        )
    }

    @Test fun bracketsIpv6AndAddsOrRemovesSni() {
        val link = "vless://$id@[2001:db8::1]:443?security=tls&type=tcp"
        val values = ShareLinkFields.read(link)!!
        assertEquals("2001:db8::1", values.address)
        assertEquals("", values.sni)
        val edited = ShareLinkFields.write(link, values.copy(address = "2001:db8::2", sni = "a.example"))
        assertEquals("vless://$id@[2001:db8::2]:443?security=tls&type=tcp&sni=a.example", edited)
        assertEquals(
            "vless://$id@[2001:db8::2]:443?security=tls&type=tcp",
            ShareLinkFields.write(edited, ShareLinkFields.read(edited)!!.copy(sni = "")),
        )
    }

    @Test fun rewritesVmessAndShadowsocksCredentials() {
        val json = """{"add":"192.0.2.1","port":"443","id":"$id","net":"ws","path":"/p","ps":"x"}"""
        val vmess = "vmess://" + Base64.getEncoder().encodeToString(json.toByteArray())
        val editedVmess = ShareLinkFields.write(vmess, ShareLinkFields.read(vmess)!!.copy(port = "8443"))
        assertEquals("8443", ShareLinkFields.read(editedVmess)!!.port)
        assertEquals(id, ShareLinkFields.read(editedVmess)!!.secret)

        val ss = "ss://" + Base64.getUrlEncoder().withoutPadding()
            .encodeToString("aes-256-gcm:old".toByteArray()) + "@192.0.2.1:8388#ss"
        val editedSs = ShareLinkFields.write(ss, ShareLinkFields.read(ss)!!.copy(secret = "new:pass"))
        assertEquals("new:pass", ShareLinkFields.read(editedSs)!!.secret)
    }

    @Test fun rawJsonHasNoFieldsAndBadValuesAreRejected() {
        assertNull(ShareLinkFields.read("""{"outbounds":[]}"""))
        val values = ShareLinkFields.read(trojan)!!
        assertThrows(IllegalArgumentException::class.java) { ShareLinkFields.write(trojan, values.copy(port = "70000")) }
        assertThrows(IllegalArgumentException::class.java) { ShareLinkFields.write(trojan, values.copy(address = "a b")) }
        assertThrows(IllegalArgumentException::class.java) { ShareLinkFields.write(trojan, values.copy(secret = "")) }
    }
}
