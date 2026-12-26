package com.nexo.nativeapp.nativeengine

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeXrayConfigAssemblerTest {

    @Test
    fun latencyProbePinsOnlyItsGeneratedIngressToTheSelectedProxyOutbound() {
        val assembled = NativeXrayConfigAssembler(portAllocator = { 24_320 }).assemble(
            """{
                "outbounds":[
                    {"tag":"proxy","protocol":"vless"},
                    {"tag":"direct","protocol":"freedom"}
                ],
                "routing":{"rules":[
                    {"type":"field","domain":["domain:connectivitycheck.gstatic.com"],"outboundTag":"direct"}
                ]}
            }"""
        )
        val original = JSONObject(assembled.json)
        val probe = JSONObject(assembled.latencyProbeJson())
        val originalRules = original.getJSONObject("routing").getJSONArray("rules")
        val probeRules = probe.getJSONObject("routing").getJSONArray("rules")
        val ingressTag = original.getJSONArray("inbounds")
            .getJSONObject(original.getJSONArray("inbounds").length() - 1).getString("tag")

        assertEquals(3, originalRules.length())
        assertEquals(4, probeRules.length())
        assertEquals(ingressTag, probeRules.getJSONObject(0).getJSONArray("inboundTag").getString(0))
        assertEquals("proxy", probeRules.getJSONObject(0).getString("outboundTag"))
        assertEquals("direct", probeRules.getJSONObject(1).getString("outboundTag"))
        assertEquals(
            originalRules.toString(),
            org.json.JSONArray().put(probeRules.getJSONObject(1))
                .put(probeRules.getJSONObject(2)).put(probeRules.getJSONObject(3)).toString(),
        )
    }

    @Test
    fun convertsGeneratedIngressToNativeTunAndPassesTheOwnedFdThroughRootEnv() {
        val assembled = NativeXrayConfigAssembler(portAllocator = { 24_319 }).assemble(
            """{
                "inbounds":[{"tag":"existing","protocol":"socks","port":1080}],
                "outbounds":[{"tag":"proxy","protocol":"vless"}],
                "env":{"existing.setting":"preserved"}
            }""",
            mtu = 1420,
        )
        val tunJson = JSONObject(assembled.libXrayTunJson(47))
        val inbounds = tunJson.getJSONArray("inbounds")
        val generated = inbounds.getJSONObject(inbounds.length() - 1)
        val settings = generated.getJSONObject("settings")
        val rules = tunJson.getJSONObject("routing").getJSONArray("rules")

        assertEquals("existing", inbounds.getJSONObject(0).getString("tag"))
        assertEquals("tun", generated.getString("protocol"))
        assertEquals(0, generated.getInt("port"))
        assertEquals(assembled.tunInboundTag, generated.getString("tag"))
        assertEquals(1420, settings.getInt("mtu"))
        assertEquals("26.26.26.1/30", settings.getJSONArray("gateway").getString(0))
        assertEquals("fd26:26:26::1/126", settings.getJSONArray("gateway").getString(1))
        assertEquals("10.0.85.53", settings.getJSONArray("dns").getString(0))
        assertEquals("47", tunJson.getJSONObject("env").getString("xray.tun.fd"))
        assertEquals("preserved", tunJson.getJSONObject("env").getString("existing.setting"))
        assertEquals(assembled.tunInboundTag, rules.getJSONObject(1).getJSONArray("inboundTag").getString(0))
        assertEquals("socks", JSONObject(assembled.json).getJSONArray("inbounds")
            .getJSONObject(1).getString("protocol"))
    }

    @Test
    fun libXrayValidationConfigCarriesThePrivateGeoDataDirectory() {
        val assembled = NativeXrayConfigAssembler(portAllocator = { 24_317 })
            .assemble("""{"outbounds":[{"tag":"proxy","protocol":"vless"}]}""")
        val validated = JSONObject(assembled.libXrayTestJson("/data/user/0/com.nexo/files/xray"))
        val environment = validated.getJSONObject("env")
        assertEquals("/data/user/0/com.nexo/files/xray", environment.getString("xray.location.asset"))
        assertEquals("/data/user/0/com.nexo/files/xray", environment.getString("XRAY_LOCATION_ASSET"))
    }

    @Test
    fun rejectsInvalidAndroidTunDescriptorsForLibXray() {
        val assembled = NativeXrayConfigAssembler(portAllocator = { 24_318 })
            .assemble("""{"outbounds":[{"tag":"proxy","protocol":"vless"}]}""")
        assertTrue(runCatching { assembled.libXrayTunJson(-1) }.isFailure)
    }

    @Test
    fun tun2SocksYamlUsesTheSameValidatedMtuAsTheSessionPolicy() {
        val assembled = NativeXrayConfigAssembler(portAllocator = { 24_324 })
            .assemble(
                """{"outbounds":[{"tag":"proxy","protocol":"vless"}]}""",
                mtu = 1420,
            )

        assertEquals(1420, assembled.mtu)
        assertTrue(assembled.tun2SocksYaml().contains("mtu: 1420\n"))
    }

    @Test
    fun rejectsMtuOutsideTheSupportedAndroidTunRange() {
        val assembler = NativeXrayConfigAssembler(portAllocator = { 24_325 })
        val config = """{"outbounds":[{"tag":"proxy","protocol":"vless"}]}"""

        assertTrue(runCatching { assembler.assemble(config, mtu = 1279) }.isFailure)
        assertTrue(runCatching { assembler.assemble(config, mtu = 9001) }.isFailure)
    }

    @Test
    fun addsAuthenticatedLoopbackSocksInboundAndRoutesItToDefaultOutbound() {
        val assembled = NativeXrayConfigAssembler(portAllocator = { 24_321 }).assemble(
            """{"outbounds":[{"tag":"proxy","protocol":"vless"}]}"""
        )
        val config = JSONObject(assembled.json)
        val inbound = config.getJSONArray("inbounds").getJSONObject(0)
        val settings = inbound.getJSONObject("settings")
        val account = settings.getJSONArray("accounts").getJSONObject(0)
        val username = account.getString("user")
        val password = account.getString("pass")
        val rule = config.getJSONObject("routing").getJSONArray("rules").getJSONObject(1)

        assertEquals("127.0.0.1", inbound.getString("listen"))
        assertEquals(24_321, inbound.getInt("port"))
        assertEquals("socks", inbound.getString("protocol"))
        assertEquals("password", settings.getString("auth"))
        assertTrue(settings.getBoolean("udp"))
        assertEquals("127.0.0.1", settings.getString("ip"))
        assertEquals(64, username.length)
        assertEquals(64, password.length)
        assertEquals(inbound.getString("tag"), rule.getJSONArray("inboundTag").getString(0))
        assertEquals("proxy", rule.getString("outboundTag"))
        assertTrue(assembled.tun2SocksYaml().contains("socks5://$username:$password@127.0.0.1:24321"))
        assertFalse(assembled.toString().contains(password))
    }

    @Test
    fun importedRoutingRulesKeepPriorityBeforeTheNativeSessionFallback() {
        val assembled = NativeXrayConfigAssembler(portAllocator = { 24_322 }).assemble(
            """{
                "inbounds":[{"tag":"existing","protocol":"socks","port":1080}],
                "outbounds":[{"tag":"proxy","protocol":"vless"},{"tag":"direct","protocol":"freedom"}],
                "routing":{"rules":[
                    {"type":"field","outboundTag":"direct"},
                    {"type":"field","domain":["blocked.example"],"outboundTag":"block"}
                ]}
            }"""
        )
        val config = JSONObject(assembled.json)
        val rules = config.getJSONObject("routing").getJSONArray("rules")
        val directRule = rules.getJSONObject(1)
        val blockedRule = rules.getJSONObject(2)
        val sessionFallback = rules.getJSONObject(3)
        val sessionTag = config.getJSONArray("inbounds").getJSONObject(1).getString("tag")

        assertEquals("direct", directRule.getString("outboundTag"))
        assertEquals("blocked.example", blockedRule.getJSONArray("domain").getString(0))
        assertEquals(sessionTag, sessionFallback.getJSONArray("inboundTag").getString(0))
        assertEquals("proxy", sessionFallback.getString("outboundTag"))
    }

    @Test
    fun preservesExistingInboundAndRoutingRulesAndAvoidsOccupiedPortRanges() {
        val ports = listOf(20_005, 20_011).iterator()
        val assembled = NativeXrayConfigAssembler(portAllocator = { ports.next() }).assemble(
            """{
                "inbounds":[{"tag":"existing","port":"20000-20010","protocol":"socks"}],
                "outbounds":[{"tag":"proxy","protocol":"vless"}],
                "routing":{"rules":[{"type":"field","domain":["example.com"],"outboundTag":"direct"}]}
            }"""
        )
        val config = JSONObject(assembled.json)

        assertEquals(20_011, assembled.localSocksPort)
        assertEquals(2, config.getJSONArray("inbounds").length())
        assertEquals("existing", config.getJSONArray("inbounds").getJSONObject(0).getString("tag"))
        assertEquals(3, config.getJSONObject("routing").getJSONArray("rules").length())
        assertEquals("example.com", config.getJSONObject("routing").getJSONArray("rules")
            .getJSONObject(1).getJSONArray("domain").getString(0))
    }

    @Test
    fun rejectsMalformedOrDuplicateExistingInboundsBeforeAllocatingSessionPort() {
        val invalidDocuments = listOf(
            """{"inbounds":[null],"outbounds":[{"tag":"proxy","protocol":"vless"}]}""",
            """{"inbounds":[{"protocol":"socks"},{"protocol":"http"}],"outbounds":[{"tag":"proxy","protocol":"vless"}]}""",
            """{"inbounds":[{"tag":"same","protocol":"socks","port":1080},{"tag":"same","protocol":"http","port":8080}],"outbounds":[{"tag":"proxy","protocol":"vless"}]}""",
            """{"inbounds":[{"protocol":"socks","port":"1080-"}],"outbounds":[{"tag":"proxy","protocol":"vless"}]}""",
            """{"inbounds":[{"protocol":"socks","port":"0-1080"}],"outbounds":[{"tag":"proxy","protocol":"vless"}]}""",
            """{"inbounds":[{"protocol":"socks","port":70000}],"outbounds":[{"tag":"proxy","protocol":"vless"}]}""",
        )
        invalidDocuments.forEach { raw ->
            assertTrue("Expected invalid inbound document: $raw", runCatching {
                NativeXrayConfigAssembler(portAllocator = { 24_326 }).assemble(raw)
            }.isFailure)
        }
    }

    @Test
    fun skipsValidExistingPortRangesAndRejectsMalformedRanges() {
        val ports = listOf(10_005, 10_011).iterator()
        val assembled = NativeXrayConfigAssembler(portAllocator = { ports.next() }).assemble(
            """{"inbounds":[{"protocol":"socks","port":"10000-10010"}],"outbounds":[{"tag":"proxy","protocol":"vless"}]}"""
        )
        assertEquals(10_011, assembled.localSocksPort)
    }

    @Test
    fun canonicalizesCaseInsensitiveTopLevelAndSessionFields() {
        val assembled = NativeXrayConfigAssembler(portAllocator = { 30_002 }).assemble(
            """{"OUTBOUNDS":[{"TAG":"proxy","PROTOCOL":"vless"}],"INBOUNDS":[],"ROUTING":{"RULES":[]}}"""
        )
        val config = JSONObject(assembled.json)
        assertTrue(config.has("outbounds"))
        assertTrue(config.has("inbounds"))
        assertTrue(config.has("routing"))
        assertFalse(config.has("OUTBOUNDS"))
        assertEquals("proxy", config.getJSONArray("outbounds").getJSONObject(0).getString("tag"))
        assertEquals(1, config.getJSONArray("inbounds").length())
    }

    @Test
    fun rejectsConflictingCaseInsensitiveFieldAliases() {
        assertTrue(runCatching {
            NativeXrayConfigAssembler(portAllocator = { 30_003 }).assemble(
                """{"outbounds":[{"tag":"proxy","TAG":"other","protocol":"vless"}]}"""
            )
        }.isFailure)
    }

    @Test
    fun addsUniqueTagToUntaggedDefaultOutbound() {
        val assembled = NativeXrayConfigAssembler(portAllocator = { 30_001 }).assemble(
            """{"outbounds":[{"protocol":"vless"}]}"""
        )
        val config = JSONObject(assembled.json)
        val outboundTag = config.getJSONArray("outbounds").getJSONObject(0).getString("tag")
        val routeTag = config.getJSONObject("routing").getJSONArray("rules")
            .getJSONObject(1).getString("outboundTag")
        assertTrue(outboundTag.startsWith("nexo-default-"))
        assertEquals(outboundTag, routeTag)
    }

    @Test
    fun rejectsProfilesWithoutAProxyCapableOutboundInsteadOfRoutingDirect() {
        val directOnly = """{"outbounds":[{"tag":"direct","protocol":"freedom"}]}"""
        val blockOnly = """{"outbounds":[{"tag":"block","protocol":"blackhole"}]}"""

        assertTrue(runCatching {
            NativeXrayConfigAssembler(portAllocator = { 31_005 }).assemble(directOnly)
        }.isFailure)
        assertTrue(runCatching {
            NativeXrayConfigAssembler(portAllocator = { 31_006 }).assemble(blockOnly)
        }.isFailure)
    }

    @Test
    fun rejectsUnknownOutboundProtocolsAsNativeVpnProxyCandidates() {
        val raw = """{"outbounds":[{"tag":"mystery","protocol":"unknown-transport"}]}"""
        assertTrue(runCatching {
            NativeXrayConfigAssembler(portAllocator = { 31_009 }).assemble(raw)
        }.isFailure)
    }

    @Test
    fun rejectsAmbiguousProxyOutboundsUnlessTheProfileNamesItsDefaultProxy() {
        val ambiguous = """{"outbounds":[
            {"tag":"edge-a","protocol":"vless"},
            {"tag":"edge-b","protocol":"vmess"},
            {"tag":"direct","protocol":"freedom"}
        ]}"""
        assertTrue(runCatching {
            NativeXrayConfigAssembler(portAllocator = { 31_007 }).assemble(ambiguous)
        }.isFailure)

        val explicit = """{"outbounds":[
            {"tag":"edge-a","protocol":"vless"},
            {"tag":"proxy","protocol":"vmess"},
            {"tag":"direct","protocol":"freedom"}
        ]}"""
        val assembled = NativeXrayConfigAssembler(portAllocator = { 31_008 }).assemble(explicit)
        val rule = JSONObject(assembled.json).getJSONObject("routing").getJSONArray("rules").getJSONObject(1)
        assertEquals("proxy", rule.getString("outboundTag"))
    }

    @Test
    fun routesVirtualSystemDnsThroughRootResolverAndRefusesOtherRecordTypes() {
        val assembled = NativeXrayConfigAssembler(portAllocator = { 24_329 }).assemble(
            """{"dns":{"servers":["9.9.9.9"],"queryStrategy":"UseIP"},"outbounds":[{"tag":"proxy","protocol":"vless"}]}"""
        )
        val config = JSONObject(assembled.json)
        val rules = config.getJSONObject("routing").getJSONArray("rules")
        val dnsRule = rules.getJSONObject(0)
        val socksRule = rules.getJSONObject(1)
        val dnsTag = dnsRule.getString("outboundTag")
        val dnsOutbound = (0 until config.getJSONArray("outbounds").length())
            .map { config.getJSONArray("outbounds").getJSONObject(it) }
            .single { it.optString("tag") == dnsTag }
        val dnsRules = dnsOutbound.getJSONObject("settings").getJSONArray("rules")

        assertEquals("10.0.85.53/32", dnsRule.getJSONArray("ip").getString(0))
        assertEquals("53", dnsRule.getString("port"))
        assertEquals("tcp,udp", dnsRule.getString("network"))
        assertEquals("proxy", socksRule.getString("outboundTag"))
        assertEquals("dns", dnsOutbound.getString("protocol"))
        assertEquals("28", dnsRules.getJSONObject(0).getString("qType"))
        assertEquals("hijack", dnsRules.getJSONObject(0).getString("action"))
        assertEquals("1", dnsRules.getJSONObject(1).getString("qType"))
        assertEquals("hijack", dnsRules.getJSONObject(1).getString("action"))
        assertEquals(5, dnsRules.getJSONObject(2).getInt("rCode"))
        assertEquals("9.9.9.9", config.getJSONObject("dns").getJSONArray("servers").getString(0))
    }

    @Test
    fun customRulesPrecedeImportedRulesAndAreScopedToTheNativeIngress() {
        val customRules = NativeXrayRoutingPolicy.parse(
            "domain:example.com => direct\ngeoip:private => block\nip:192.0.2.10 => proxy",
        )
        val assembled = NativeXrayConfigAssembler(portAllocator = { 24_333 }).assemble(
            """{
                "outbounds":[{"tag":"proxy","protocol":"vless"}],
                "routing":{"rules":[
                    {"type":"field","domain":["domain:profile.example"],"outboundTag":"proxy"}
                ]}
            }""",
            customRoutingRules = customRules,
        )
        val config = JSONObject(assembled.json)
        val inbounds = config.getJSONArray("inbounds")
        val sessionTag = inbounds.getJSONObject(inbounds.length() - 1).getString("tag")
        val rules = config.getJSONObject("routing").getJSONArray("rules")

        assertEquals("domain:example.com", rules.getJSONObject(1).getJSONArray("domain").getString(0))
        assertEquals("geoip:private", rules.getJSONObject(2).getJSONArray("ip").getString(0))
        assertEquals("192.0.2.10/32", rules.getJSONObject(3).getJSONArray("ip").getString(0))
        for (index in 1..3) {
            assertEquals(sessionTag, rules.getJSONObject(index).getJSONArray("inboundTag").getString(0))
        }
        assertEquals(
            "domain:profile.example",
            rules.getJSONObject(4).getJSONArray("domain").getString(0),
        )
        assertEquals("proxy", rules.getJSONObject(4).getString("outboundTag"))

        val outbounds = config.getJSONArray("outbounds")
        val directTag = rules.getJSONObject(1).getString("outboundTag")
        val blockTag = rules.getJSONObject(2).getString("outboundTag")
        assertEquals(
            "freedom",
            (0 until outbounds.length()).map { outbounds.getJSONObject(it) }
                .first { it.optString("tag") == directTag }.getString("protocol"),
        )
        assertEquals(
            "blackhole",
            (0 until outbounds.length()).map { outbounds.getJSONObject(it) }
                .first { it.optString("tag") == blockTag }.getString("protocol"),
        )
        assertEquals("proxy", rules.getJSONObject(3).getString("outboundTag"))
    }

    @Test
    fun generatesDifferentEphemeralCredentialsForEachSession() {
        val assembler = NativeXrayConfigAssembler(portAllocator = { 31_001 })
        val first = assembler.assemble("""{"outbounds":[{"tag":"proxy","protocol":"vless"}]}""")
        val second = assembler.assemble("""{"outbounds":[{"tag":"proxy","protocol":"vless"}]}""")
        assertNotEquals(
            JSONObject(first.json).getJSONArray("inbounds").getJSONObject(0)
                .getJSONObject("settings").getJSONArray("accounts").getJSONObject(0).getString("pass"),
            JSONObject(second.json).getJSONArray("inbounds").getJSONObject(0)
                .getJSONObject("settings").getJSONArray("accounts").getJSONObject(0).getString("pass"),
        )
    }

    @Test
    fun rejectsMalformedSessionStructureInsteadOfOverwritingIt() {
        assertTrue(runCatching {
            NativeXrayConfigAssembler(portAllocator = { 31_002 }).assemble("""{"outbounds":[]}""")
        }.isFailure)
        assertTrue(runCatching {
            NativeXrayConfigAssembler(portAllocator = { 31_003 }).assemble(
                """{"inbounds":{},"outbounds":[{"tag":"proxy","protocol":"vless"}]}"""
            )
        }.isFailure)
        assertTrue(runCatching {
            NativeXrayConfigAssembler(portAllocator = { 31_004 }).assemble(
                """{"routing":{"rules":{}},"outbounds":[{"tag":"proxy","protocol":"vless"}]}"""
            )
        }.isFailure)
    }
}
