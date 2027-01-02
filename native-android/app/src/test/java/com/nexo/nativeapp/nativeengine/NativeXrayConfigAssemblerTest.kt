package com.nexo.nativeapp.nativeengine

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeXrayConfigAssemblerTest {

    @Test
    fun assemblesNativeTunInboundAndPassesTheOwnedFdThroughRootEnv() {
        val assembled = NativeXrayConfigAssembler().assemble(
            """{
                "outbounds":[{"tag":"proxy","protocol":"vless"}],
                "env":{"LD_PRELOAD":"untrusted.so","existing.setting":"untrusted"}
            }""",
            mtu = 1420,
        )
        val tunJson = JSONObject(assembled.libXrayTunJson(47))
        val inbounds = tunJson.getJSONArray("inbounds")
        assertEquals(1, inbounds.length())
        val generated = inbounds.getJSONObject(0)
        val settings = generated.getJSONObject("settings")
        val rules = tunJson.getJSONObject("routing").getJSONArray("rules")

        assertEquals("tun", generated.getString("protocol"))
        assertEquals(0, generated.getInt("port"))
        assertEquals(assembled.tunInboundTag, generated.getString("tag"))
        assertEquals(1420, settings.getInt("mtu"))
        assertEquals("26.26.26.1/30", settings.getJSONArray("gateway").getString(0))
        assertEquals("fd26:26:26::1/126", settings.getJSONArray("gateway").getString(1))
        assertEquals("10.0.85.53", settings.getJSONArray("dns").getString(0))
        assertEquals("47", tunJson.getJSONObject("env").getString("xray.tun.fd"))
        assertEquals(1, tunJson.getJSONObject("env").length())
        assertFalse(tunJson.getJSONObject("env").has("existing.setting"))
        assertFalse(tunJson.getJSONObject("env").has("LD_PRELOAD"))
        assertEquals(assembled.tunInboundTag, rules.getJSONObject(1).getJSONArray("inboundTag").getString(0))
        assertEquals("tun", JSONObject(assembled.json).getJSONArray("inbounds")
            .getJSONObject(0).getString("protocol"))
    }

    @Test
    fun libXrayValidationConfigCarriesThePrivateGeoDataDirectory() {
        val assembled = NativeXrayConfigAssembler()
            .assemble("""{"outbounds":[{"tag":"proxy","protocol":"vless"}]}""")
        val validated = JSONObject(assembled.libXrayTestJson("/data/user/0/com.nexo/files/xray"))
        val environment = validated.getJSONObject("env")
        assertEquals("/data/user/0/com.nexo/files/xray", environment.getString("xray.location.asset"))
        assertEquals("/data/user/0/com.nexo/files/xray", environment.getString("XRAY_LOCATION_ASSET"))
        assertEquals("tun", validated.getJSONArray("inbounds")
            .getJSONObject(validated.getJSONArray("inbounds").length() - 1).getString("protocol"))
        assertFalse(environment.has("xray.tun.fd"))
    }

    @Test
    fun configTestAndRuntimeShareIdenticalTunInboundAndRoutingStructure() {
        val assembled = NativeXrayConfigAssembler()
            .assemble("""{"outbounds":[{"tag":"proxy","protocol":"vless"}]}""")
        val testConfig = JSONObject(assembled.libXrayTestJson("/private/xray-assets"))
        val runtimeConfig = JSONObject(assembled.libXrayTunJson(47, "/private/xray-assets"))

        assertFalse(testConfig.getJSONObject("env").has("xray.tun.fd"))
        assertEquals("47", runtimeConfig.getJSONObject("env").getString("xray.tun.fd"))
        runtimeConfig.getJSONObject("env").remove("xray.tun.fd")
        assertEquals(testConfig.toString(), runtimeConfig.toString())
    }

    @Test
    fun buildsLoopbackOnlyProxyConfigWithoutTunAndRetainsSessionFallback() {
        val assembled = NativeXrayConfigAssembler().assemble(
            """{"outbounds":[{"tag":"proxy","protocol":"vless"}]}""",
        )
        val config = JSONObject(assembled.libXrayProxyOnlyJson(10808, "/private/xray-assets"))
        val inbounds = config.getJSONArray("inbounds")
        val inbound = inbounds.getJSONObject(0)
        val rules = config.getJSONObject("routing").getJSONArray("rules")

        assertEquals(1, inbounds.length())
        assertEquals("socks", inbound.getString("protocol"))
        assertEquals("127.0.0.1", inbound.getString("listen"))
        assertEquals(10808, inbound.getInt("port"))
        assertTrue(inbound.getJSONObject("settings").getBoolean("udp"))
        assertTrue(inbound.getJSONObject("sniffing").getBoolean("enabled"))
        assertEquals(2, rules.length())
        assertEquals("nexo-local-proxy", rules.getJSONObject(0).getJSONArray("inboundTag").getString(0))
        assertEquals("nexo-local-proxy", rules.getJSONObject(1).getJSONArray("inboundTag").getString(0))
        assertEquals("proxy", rules.getJSONObject(1).getString("outboundTag"))
        assertEquals("/private/xray-assets", config.getJSONObject("env").getString("XRAY_LOCATION_ASSET"))
    }

    @Test
    fun proxyOnlyCanRouteThroughMasterDnsCompanionOutboundWithoutCreatingTun() {
        val masterDns = NativeMasterDnsSession(
            NativeMasterDnsProfile("DNS tunnel", listOf("v.example.com"), "key", 1, listOf("8.8.8.8")),
            18000, "user", "pass",
        )
        val assembled = NativeXrayConfigAssembler().assemble(masterDns.xrayConfig())
        val config = JSONObject(assembled.libXrayProxyOnlyJson(10808, "/private/xray-assets"))
        val inbound = config.getJSONArray("inbounds").getJSONObject(0)
        val rules = config.getJSONObject("routing").getJSONArray("rules")
        assertEquals("socks", inbound.getString("protocol"))
        assertEquals("nexo-local-proxy", rules.getJSONObject(rules.length() - 1)
            .getJSONArray("inboundTag").getString(0))
        assertEquals("proxy", rules.getJSONObject(rules.length() - 1).getString("outboundTag"))
        assertFalse((0 until config.getJSONArray("inbounds").length()).any {
            config.getJSONArray("inbounds").getJSONObject(it).optString("protocol") == "tun"
        })
    }

    @Test
    fun rejectsInvalidProxyOnlyPorts() {
        val assembled = NativeXrayConfigAssembler().assemble(
            """{"outbounds":[{"tag":"proxy","protocol":"vless"}]}""",
        )
        assertTrue(runCatching { assembled.libXrayProxyOnlyJson(0, "/assets") }.isFailure)
        assertTrue(runCatching { assembled.libXrayProxyOnlyJson(65536, "/assets") }.isFailure)
    }

    @Test
    fun rejectsInvalidAndroidTunDescriptorsForLibXray() {
        val assembled = NativeXrayConfigAssembler()
            .assemble("""{"outbounds":[{"tag":"proxy","protocol":"vless"}]}""")
        assertTrue(runCatching { assembled.libXrayTunJson(-1) }.isFailure)
    }

    @Test
    fun rejectsMtuOutsideTheSupportedAndroidTunRange() {
        val assembler = NativeXrayConfigAssembler()
        val config = """{"outbounds":[{"tag":"proxy","protocol":"vless"}]}"""

        assertTrue(runCatching { assembler.assemble(config, mtu = 1279) }.isFailure)
        assertTrue(runCatching { assembler.assemble(config, mtu = 9001) }.isFailure)
    }

    @Test
    fun addsNativeTunInboundAndRoutesItToDefaultOutbound() {
        val assembled = NativeXrayConfigAssembler().assemble(
            """{"outbounds":[{"tag":"proxy","protocol":"vless"}]}"""
        )
        val config = JSONObject(assembled.json)
        val inbound = config.getJSONArray("inbounds").getJSONObject(0)
        val settings = inbound.getJSONObject("settings")
        val rule = config.getJSONObject("routing").getJSONArray("rules").getJSONObject(1)

        assertEquals("tun", inbound.getString("protocol"))
        assertEquals(0, inbound.getInt("port"))
        assertEquals("nexo", settings.getString("name"))
        assertEquals(1500, settings.getInt("mtu"))
        assertEquals("26.26.26.1/30", settings.getJSONArray("gateway").getString(0))
        assertEquals(inbound.getString("tag"), rule.getJSONArray("inboundTag").getString(0))
        assertEquals("proxy", rule.getString("outboundTag"))
    }

    @Test
    fun importedRoutingRulesKeepPriorityBeforeTheNativeSessionFallback() {
        val assembled = NativeXrayConfigAssembler().assemble(
            """{
                "outbounds":[{"tag":"proxy","protocol":"vless"},{"tag":"direct","protocol":"freedom"},{"tag":"block","protocol":"blackhole"}],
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
        val sessionTag = config.getJSONArray("inbounds").getJSONObject(0).getString("tag")

        assertEquals("direct", directRule.getString("outboundTag"))
        assertEquals("blocked.example", blockedRule.getJSONArray("domain").getString(0))
        assertEquals(sessionTag, sessionFallback.getJSONArray("inboundTag").getString(0))
        assertEquals("proxy", sessionFallback.getString("outboundTag"))
    }

    @Test
    fun preservesImportedRoutingRulesWhenAddingTheNativeTun() {
        val assembled = NativeXrayConfigAssembler().assemble(
            """{
                "outbounds":[{"tag":"proxy","protocol":"vless"},{"tag":"direct","protocol":"freedom"}],
                "routing":{"rules":[{"type":"field","domain":["example.com"],"outboundTag":"direct"}]}
            }"""
        )
        val config = JSONObject(assembled.json)
        val inbounds = config.getJSONArray("inbounds")

        assertEquals(1, inbounds.length())
        assertEquals("tun", inbounds.getJSONObject(0).getString("protocol"))
        assertEquals(3, config.getJSONObject("routing").getJSONArray("rules").length())
        assertEquals("example.com", config.getJSONObject("routing").getJSONArray("rules")
            .getJSONObject(1).getJSONArray("domain").getString(0))
    }

    @Test
    fun sniffsTunTrafficForDomainRoutingWithoutChangingDestinations() {
        val config = JSONObject(
            NativeXrayConfigAssembler().assemble("""{"outbounds":[{"tag":"proxy","protocol":"vless"}]}""").json,
        )
        val sniffing = config.getJSONArray("inbounds").getJSONObject(0).getJSONObject("sniffing")

        assertTrue(sniffing.getBoolean("enabled"))
        assertTrue(sniffing.getBoolean("routeOnly"))
        assertEquals(3, sniffing.getJSONArray("destOverride").length())
    }

    @Test
    fun rejectsUnownedApiMetricsAndObservatoryServices() {
        val configs = listOf(
            """{"api":{"tag":"api","listen":"0.0.0.0:10085","services":["StatsService"]},"outbounds":[{"protocol":"vless"}]}""",
            """{"api":{"tag":"api","services":["StatsService"]},"outbounds":[{"protocol":"vless"}]}""",
            """{"metrics":{"listen":"0.0.0.0:1111"},"outbounds":[{"protocol":"vless"}]}""",
            """{"metrics":{"tag":"metrics"},"outbounds":[{"protocol":"vless"}]}""",
            """{"observatory":{"subjectSelector":["proxy"]},"outbounds":[{"protocol":"vless"}]}""",
            """{"burstObservatory":{"pingConfig":{"destination":"example.com"}},"outbounds":[{"protocol":"vless"}]}""",
        )
        configs.forEach { raw ->
            assertTrue(runCatching { NativeXrayConfigAssembler().assemble(raw) }.isFailure)
        }
    }

    @Test
    fun rejectsFileBasedXrayLogDestinationsAndInvalidLogTypes() {
        val invalid = listOf(
            """{"log":{"access":"/data/local/tmp/access.log"},"outbounds":[{"protocol":"vless"}]}""",
            """{"log":{"error":"error.log"},"outbounds":[{"protocol":"vless"}]}""",
            """{"log":{"logLevel":"verbose"},"outbounds":[{"protocol":"vless"}]}""",
            """{"log":{"logLevel":"warning"},"outbounds":[{"protocol":"vless"}]}""",
            """{"log":{"dnsLog":"true"},"outbounds":[{"protocol":"vless"}]}""",
        )
        invalid.forEach { raw ->
            assertTrue(runCatching { NativeXrayConfigAssembler().assemble(raw) }.isFailure)
        }
        val safe = NativeXrayConfigAssembler().assemble(
            """{"log":{"access":"none","error":"","logLevel":"warning","dnsLog":false},"outbounds":[{"protocol":"vless"}]}"""
        )
        assertEquals("warning", JSONObject(safe.json).getJSONObject("log").getString("logLevel"))
        val disabled = NativeXrayConfigAssembler().assemble(
            """{"log":{"logLevel":"none"},"outbounds":[{"protocol":"vless"}]}"""
        )
        assertEquals("none", JSONObject(disabled.json).getJSONObject("log").getString("logLevel"))
    }

    @Test
    fun rejectsImportedInboundServicesInsteadOfExposingLocalPortsToOtherApps() {
        val configs = listOf(
            """{"inbounds":[{"protocol":"socks","port":1080}],"outbounds":[{"tag":"proxy","protocol":"vless"}]}""",
            """{"inbounds":[{"protocol":"http","port":8080,"listen":"0.0.0.0"}],"outbounds":[{"tag":"proxy","protocol":"vless"}]}""",
            """{"inbounds":[{"protocol":"socks","port":1080,"listen":"127.0.0.1"}],"outbounds":[{"tag":"proxy","protocol":"vless"}]}""",
        )
        configs.forEach { raw ->
            assertTrue(runCatching { NativeXrayConfigAssembler().assemble(raw) }.isFailure)
        }
    }

    @Test
    fun rejectsNonEmptyImportedInboundLists() {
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
                NativeXrayConfigAssembler().assemble(raw)
            }.isFailure)
        }
    }

    @Test
    fun canonicalizesCaseInsensitiveTopLevelAndSessionFields() {
        val assembled = NativeXrayConfigAssembler().assemble(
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
            NativeXrayConfigAssembler().assemble(
                """{"outbounds":[{"tag":"proxy","TAG":"other","protocol":"vless"}]}"""
            )
        }.isFailure)
    }

    @Test
    fun addsUniqueTagToUntaggedDefaultOutbound() {
        val assembled = NativeXrayConfigAssembler().assemble(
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
            NativeXrayConfigAssembler().assemble(directOnly)
        }.isFailure)
        assertTrue(runCatching {
            NativeXrayConfigAssembler().assemble(blockOnly)
        }.isFailure)
    }

    @Test
    fun rejectsUnknownOutboundProtocolsAsNativeVpnProxyCandidates() {
        val raw = """{"outbounds":[{"tag":"mystery","protocol":"unknown-transport"}]}"""
        assertTrue(runCatching {
            NativeXrayConfigAssembler().assemble(raw)
        }.isFailure)
    }

    @Test
    fun prefersTheOutboundTaggedProxyAndOtherwiseTheFirstProxyOutbound() {
        val untagged = """{"outbounds":[
            {"tag":"direct","protocol":"freedom"},
            {"tag":"edge-a","protocol":"vless"},
            {"tag":"edge-b","protocol":"vmess"}
        ]}"""
        val first = NativeXrayConfigAssembler().assemble(untagged)
        assertEquals("edge-a", JSONObject(first.json).getJSONObject("routing").getJSONArray("rules")
            .getJSONObject(1).getString("outboundTag"))

        val explicit = """{"outbounds":[
            {"tag":"edge-a","protocol":"vless"},
            {"tag":"proxy","protocol":"vmess"},
            {"tag":"direct","protocol":"freedom"}
        ]}"""
        val assembled = NativeXrayConfigAssembler().assemble(explicit)
        val rule = JSONObject(assembled.json).getJSONObject("routing").getJSONArray("rules").getJSONObject(1)
        assertEquals("proxy", rule.getString("outboundTag"))
    }

    @Test
    fun routesVirtualSystemDnsThroughRootResolverAndRefusesOtherRecordTypes() {
        val assembled = NativeXrayConfigAssembler().assemble(
            """{"dns":{"servers":["9.9.9.9"],"queryStrategy":"UseIP"},"outbounds":[{"tag":"proxy","protocol":"vless"}]}"""
        )
        val config = JSONObject(assembled.json)
        val rules = config.getJSONObject("routing").getJSONArray("rules")
        val dnsRule = rules.getJSONObject(0)
        val tunFallbackRule = rules.getJSONObject(1)
        val dnsTag = dnsRule.getString("outboundTag")
        val dnsOutbound = (0 until config.getJSONArray("outbounds").length())
            .map { config.getJSONArray("outbounds").getJSONObject(it) }
            .single { it.optString("tag") == dnsTag }
        val dnsRules = dnsOutbound.getJSONObject("settings").getJSONArray("rules")

        assertEquals("10.0.85.53/32", dnsRule.getJSONArray("ip").getString(0))
        assertEquals("53", dnsRule.getString("port"))
        assertEquals("tcp,udp", dnsRule.getString("network"))
        assertEquals("proxy", tunFallbackRule.getString("outboundTag"))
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
        val assembled = NativeXrayConfigAssembler().assemble(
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
    fun generatesUniqueNativeTunInboundTagsForEachSession() {
        val assembler = NativeXrayConfigAssembler()
        val first = assembler.assemble("""{"outbounds":[{"tag":"proxy","protocol":"vless"}]}""")
        val second = assembler.assemble("""{"outbounds":[{"tag":"proxy","protocol":"vless"}]}""")
        val firstTag = JSONObject(first.json).getJSONArray("inbounds").getJSONObject(0).getString("tag")
        val secondTag = JSONObject(second.json).getJSONArray("inbounds").getJSONObject(0).getString("tag")

        assertTrue(firstTag.startsWith("nexo-tun-"))
        assertNotEquals(firstTag, secondTag)
    }

    @Test
    fun rejectsMalformedSessionStructureInsteadOfOverwritingIt() {
        assertTrue(runCatching {
            NativeXrayConfigAssembler().assemble("""{"outbounds":[]}""")
        }.isFailure)
        assertTrue(runCatching {
            NativeXrayConfigAssembler().assemble(
                """{"inbounds":{},"outbounds":[{"tag":"proxy","protocol":"vless"}]}"""
            )
        }.isFailure)
        assertTrue(runCatching {
            NativeXrayConfigAssembler().assemble(
                """{"routing":{"rules":{}},"outbounds":[{"tag":"proxy","protocol":"vless"}]}"""
            )
        }.isFailure)
    }
}
