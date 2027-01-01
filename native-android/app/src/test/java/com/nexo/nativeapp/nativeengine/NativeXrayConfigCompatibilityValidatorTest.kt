package com.nexo.nativeapp.nativeengine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeXrayConfigCompatibilityValidatorTest {
    @Test
    fun allowsStandardTcpAndGrpcTransports() {
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"network":"tcp"}}]}"""
        ))
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"inbounds":[{"protocol":"socks","streamSettings":{"network":"grpc"}}]}"""
        ))
    }

    @Test
    fun validatesPinnedRealityTransportSecurityPairings() {
        val valid = listOf(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"network":"tcp","security":"reality"}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"network":"raw","security":"reality"}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"network":"xhttp","security":"reality"}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"network":"grpc","security":"reality"}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"network":"ws","security":"tls"}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"network":"mkcp","security":"none"}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"network":"tcp","security":"tls"}}]}"""
        )
        valid.forEach { assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(it)) }

        val invalid = listOf(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"network":"ws","security":"reality"}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"network":"mkcp","security":"reality"}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"network":"httpupgrade","security":"reality"}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"network":"quic","security":"reality"}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"network":"tcp","security":"xtls"}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"network":"tcp","security":"tls+reality"}}]}"""
        )
        invalid.forEach { assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(it)) }
    }

    @Test
    fun validatesRealityTransportAliasesAndInboundPairings() {
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"inbounds":[{"protocol":"vless","streamSettings":{"network":"gun","security":"reality"}}]}"""
        ))
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"network":"splithttp","security":"reality"}}]}"""
        ))
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"inbounds":[{"protocol":"vless","streamSettings":{"network":"websocket","security":"reality"}}]}"""
        ))
    }

    @Test
    fun acceptsPinnedVlessVmessMultiplexFieldsAndRejectsIgnoredLegacyMux() {
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"vless","settings":{"multiplex":{"maxInnerConns":8,"xudpMaxInnerConns":16,"maxReuseTimes":32,"xudpMaxReuseTimes":64,"xudpProxyUDP443":"allow"}}}]}"""
        ))
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"vmess","settings":{"multiplex":{"maxInnerConns":0,"xudpMaxInnerConns":0}}}]}"""
        ))
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"vless","mux":{"enabled":true}}]}"""
        ))
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"vmess","settings":{"multiplex":{"maxInnerConns":32768}}}]}"""
        ))
    }


    @Test
    fun acceptsPinnedFinalMaskTcpAndUdpRegistries() {
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"tcp":[{"type":"fragment","settings":{"length":"1-2"}}],"udp":[{"type":"noise","settings":{}},{"type":"salamander","settings":{"password":"synthetic"}}]}}}]}"""
        ))
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"tcp":[{"type":"xmc","settings":{"password":"synthetic","profiles":[{"username":"NexoTest","uuid":"123e4567-e89b-12d3-a456-426614174000","texturesValue":"dGVzdA==","texturesSignature":"c2ln"}]}}],"udp":[{"type":"turn","settings":{"servers":[{"server":"turn.example:3478","username":"synthetic","password":"synthetic"}]}}]}}}]}"""
        ))
    }

    @Test
    fun validatesXrayV26TsudokuSchemaAndRejectsRemovedSudokuSchema() {
        val valid = listOf(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"tcp":[{"type":"tsudoku","settings":{"password":"123e4567-e89b-12d3-a456-426614174000","paddingRate":0.35,"lowEntropy":true}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"tsudoku","settings":{"password":"123e4567e89b12d3a456426614174000"}}]}}}]}"""
        )
        valid.forEach { assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(it)) }

        val invalid = listOf(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"sudoku","settings":{"password":"secret","paddingMin":8}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"tsudoku","settings":{"password":"not-a-uuid"}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"tsudoku","settings":{"password":"123e4567-e89b-12d3-a456-426614174000","paddingRate":1.01}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"tsudoku","settings":{"password":"123e4567-e89b-12d3-a456-426614174000","paddingRate":"0.3"}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"tsudoku","settings":{"password":"123e4567-e89b-12d3-a456-426614174000","lowEntropy":"true"}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"tsudoku","settings":{"password":"123e4567-e89b-12d3-a456-426614174000","customTable":"legacy"}}]}}}]}"""
        )
        invalid.forEach { assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(it)) }
    }

    @Test
    fun rejectsFinalMaskTypesInWrongRegistryAndUnknownTypes() {
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"tcp":[{"type":"noise"}]}}}]}"""
        ))
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"proxy-protocol"}]}}}]}"""
        ))
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"made-up"}]}}}]}"""
        ))
    }

    @Test
    fun rejectsMalformedFinalMaskContainersAndEntries() {
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"tcp":{}}}}]}"""
        ))
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"noise","settings":[]}]}}}]}"""
        ))
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"unexpected":true}}}]}"""
        ))
    }

    @Test
    fun acceptsValidQuicParameterBoundsAndEnums() {
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"congestion":"force-brutal","brutalUp":"30 mbps","brutalDown":"20 mbps","bbrProfile":"aggressive","maxIdleTimeout":30,"keepAlivePeriod":10,"maxIncomingStreams":8,"initStreamReceiveWindow":16384,"maxConnectionReceiveWindow":16384}}}}]}"""
        ))
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"congestion":"reno","maxIdleTimeout":0,"keepAlivePeriod":0,"maxIncomingStreams":0}}}}]}"""
        ))
    }

    @Test
    fun rejectsInvalidQuicEnumsAndBounds() {
        val invalidConfigs = listOf(
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"congestion":"cubic"}}}}]}""",
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"bbrProfile":"fast"}}}}]}""",
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"maxIdleTimeout":3}}}}]}""",
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"maxIdleTimeout":121}}}}]}""",
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"keepAlivePeriod":1}}}}]}""",
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"keepAlivePeriod":61}}}}]}""",
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"maxIncomingStreams":7}}}}]}""",
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"initStreamReceiveWindow":16383}}}}]}""",
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"initConnReceiveWindow":16384}}}}]}""",
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"maxConnReceiveWindow":16384}}}}]}""",
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"udpHop":{"ports":"20000-20010","interval":4}}}}}]}""",
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"unknownFutureField":true}}}}]}"""
        )
        invalidConfigs.forEach { assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(it)) }
    }

    @Test
    fun rejectsWrongQuicFieldTypesAndAcceptsPinnedCaseInsensitiveEnums() {
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"congestion":"BBR","bbrProfile":"Standard"}}}}]}"""
        ))
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"congestion":"","bbrProfile":""}}}}]}"""
        ))
        val invalidConfigs = listOf(
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"debug":"true"}}}}]}""",
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"brutalUp":0}}}}]}""",
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"congestion":"force-brutal"}}}}]}"""
        )
        invalidConfigs.forEach { assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(it)) }
    }

    @Test
    fun validatesFinalMaskOnInboundAndFreedomOutboundStreams() {
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"inbounds":[{"protocol":"socks","streamSettings":{"finalmask":{"tcp":[{"type":"noise"}]}}}]}"""
        ))
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"freedom","streamSettings":{"finalmask":{"udp":[{"type":"proxy-protocol"}]}}}]}"""
        ))
    }


    @Test
    fun validatesFragmentSettingsAndRejectsInvalidRanges() {
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"tcp":[{"type":"fragment","settings":{"packets":"tlshello","lengths":["10-20","30-40"],"delays":["0-10"],"maxSplit":"1-2"}}]}}}]}"""
        ))
        val invalid = listOf(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"tcp":[{"type":"fragment","settings":{"unknown":1}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"tcp":[{"type":"fragment","settings":{"lengths":["0-10"]}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"tcp":[{"type":"fragment","settings":{"delay":"invalid"}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"tcp":[{"type":"fragment","settings":{"packets":"0-2"}}]}}}]}"""
        )
        invalid.forEach { assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(it)) }
    }

    @Test
    fun validatesNoiseSettingsAndRejectsInvalidEncodings() {
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"noise","settings":{"reset":"30-60","noise":[{"type":"str","packet":"hello","delay":"1-2"}]}}]}}}]}"""
        ))
        val invalid = listOf(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"noise","settings":{"script":"return 1","noise":[{"type":"str","packet":"x"}]}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"noise","settings":{"noise":[{"type":"unknown","packet":"x"}]}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"noise","settings":{"noise":[{"type":"array","packet":"not-array"}]}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"noise","settings":{"noise":[{"type":"array","packet":[256]}]}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"noise","settings":{"noise":[{"type":"array","packet":[-1]}]}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"noise","settings":{"noise":[{"type":"array","packet":[1.0]}]}}]}}}]}"""
        )
        invalid.forEach { assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(it)) }
    }

    @Test
    fun validatesBrutalRateMagnitudeAndXhttpCongestionPairing() {
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"congestion":"force-brutal","brutalUp":"1 mbps"}}}}]}"""
        ))
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"brutalDown":"1 mbps"}}}}]}"""
        ))
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"brutalDown":"1 kbps"}}}}]}"""
        ))
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"congestion":"force-brutal","brutalDown":"1 mbps"}}}}]}"""
        ))
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"congestion":"reno","brutalUp":".5 mbps"}}}}]}"""
        ))
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"brutalDown":"not-a-rate"}}}}]}"""
        ))
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"network":"xhttp","finalmask":{"quicParams":{"congestion":"brutal"}}}}]}"""
        ))
    }


    @Test
    fun validatesUdpHopAsUdpMaskWithPinnedFields() {
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"udp":[{"type":"udphop","settings":{"mode":"intervalRemote","interval":"5-10","remotePorts":"20000-20010","remoteIPs":["203.0.113.10"]}}]}}}]}"""
        ))
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"udp":[{"type":"udphop","settings":{"mode":"intervalLocal","interval":"","remotePorts":"20000-20010"}}]}}}]}"""
        ))
        val invalid = listOf(
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"quicParams":{"udpHop":{"ports":"20000-20010","interval":5}}}}}]}""",
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"udp":[{"type":"udphop","settings":{"mode":"invalid","remotePorts":"20000-20010"}}]}}}]}""",
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"udp":[{"type":"udphop","settings":{"mode":"intervalRemote","interval":4,"remotePorts":"20000-20010"}}]}}}]}""",
            """{"outbounds":[{"protocol":"hysteria","streamSettings":{"finalmask":{"udp":[{"type":"udphop","settings":{"mode":"intervalRemote","interval":5,"remotePorts":"70000"}}]}}}]}"""
        )
        invalid.forEach { assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(it)) }
    }


    @Test
    fun validatesAdditionalSimpleFinalMaskSettings() {
        val valid = listOf(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"tcp":[{"type":"proxy-protocol","settings":{"version":2}},{"type":"filter","settings":{"blockedSourceIPs":["geoip:private"],"allowedSourceIPs":["203.0.113.0/24"]}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"salamander","settings":{"password":"secret","packetSize":"64-512"}},{"type":"tsudoku","settings":{"password":"123e4567-e89b-12d3-a456-426614174000","paddingRate":0.35,"lowEntropy":true}},{"type":"xicmp","settings":{"dgram":true,"ips":["203.0.113.1","2001:db8::1"]}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"turn","settings":{"servers":[{"server":"turn.example:3478","username":"user","password":"pass"}],"timeout":30,"noChannelBind":false}}]}}}]}"""
        )
        valid.forEach { assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(it)) }

        val invalid = listOf(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"tcp":[{"type":"proxy-protocol","settings":{"version":3}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"tcp":[{"type":"filter","settings":{"blockedSourceIPs":"not-an-array"}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"salamander","settings":{"packetSize":"1-2049"}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"tsudoku","settings":{"password":"not-a-uuid","paddingRate":0.35}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"xicmp","settings":{"ips":["not-an-ip"]}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"turn","settings":{"servers":[]}}]}}}]}"""
        )
        invalid.forEach { assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(it)) }
    }


    @Test
    fun validatesPinnedXdnsDomainAndResolverSchema() {
        val valid = listOf(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"xdns","settings":{"domains":[{"names":["example.com","example.net"],"lenLimit":255,"labelLimit":63,"types":[1,28],"edns0":1232,"alphabet":"abcdefghijklmnopqrstuvwxyz"}],"resolvers":[{"addrs":["1.1.1.1:53","tcp://8.8.8.8:53","https://dns.google/dns-query"],"worker":32,"tlsConfig":{},"quicConfig":{"congestion":"bbr"}}],"extraPoll":2}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"xdns","settings":{"resolvers":[{"addrs":["udp://[2001:4860:4860::8888]:53"]}]}}]}}}]}"""
        )
        valid.forEach { assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(it)) }

        val invalid = listOf(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"xdns","settings":{"extraPoll":4}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"xdns","settings":{"domains":[{"names":["example.com"],"types":["A"]}]}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"xdns","settings":{"resolvers":[{"addrs":["ftp://resolver.example:53"]}]}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"xdns","settings":{"resolvers":[{"addrs":["udp://:53"]}]}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"xdns","settings":{"resolvers":[{"addrs":["1.1.1.1:53"],"quicConfig":{"congestion":"brutal"}}]}}]}}}]}"""
        )
        invalid.forEach { assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(it)) }
    }


    @Test
    fun validatesPinnedHeaderCustomTcpAndUdpSchemas() {
        val valid = listOf(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"tcp":[{"type":"header-custom","settings":{"clients":[[{"delay":"1-5","randRange":"0-255","capture":"hello","type":"str","packet":"client"}]],"servers":[[{"reuse":"hello"}]],"errors":[]}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"header-custom","settings":{"mode":"standalone","client":[{"rand":3,"randRange":"0-255"}],"server":[{"transform":{"op":"concat","args":[{"bytes":"YQ==","type":"base64"},{"u64":9223372036854775808},{"reuse":"hello"},{"metadata":"remote"},{"transform":{"op":"nested","args":[{"bytes":"hex","type":"str"}]}}]}}]}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"header-custom","settings":{"client":[{"packet":[1,2,255],"capture":"payload"}]}}]}}}]}"""
        )
        valid.forEach { assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(it)) }

        val invalid = listOf(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"tcp":[{"type":"header-custom","settings":{"clients":[[{"packet":"x","type":"str","reuse":"also"}]]}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"tcp":[{"type":"header-custom","settings":{"clients":[[{"capture":"not valid","packet":"x","type":"str"}]]}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"tcp":[{"type":"header-custom","settings":{"clients":[[{"packet":"zz","type":"hex"}]]}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"header-custom","settings":{"mode":"invalid"}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"header-custom","settings":{"client":[{"transform":{"op":"concat","args":[{"bytes":"YQ==","reuse":"x"}]}}]}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"header-custom","settings":{"client":[{"transform":{"op":"concat","args":[]}}]}}]}}}]}"""
        )
        invalid.forEach { assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(it)) }
    }

    @Test
    fun validatesPinnedXmcFinalMaskProfilesPaddingAndYggdrasil() {
        val valid = listOf(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"tcp":[{"type":"xmc","settings":{"password":"secret","profiles":[{"username":"Player_1","uuid":"123e4567-e89b-12d3-a456-426614174000","texturesValue":"value","texturesSignature":"signature"}],"paddings":[{"length":"2-8","direction":"c2s","delay":"0-50"},{"length":"4","direction":"s2c"}],"protocolVersion":777}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"tcp":[{"type":"xmc","settings":{"yggdrasil":{"api":"https://skin.example/api/yggdrasil","username":"user","password":"pass","player":"Player","allow":[{"uuid":"123e4567-e89b-12d3-a456-426614174000","name":"Player"}]},"noPadding":true}}]}}}]}"""
        )
        valid.forEach { assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(it)) }

        val invalid = listOf(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"tcp":[{"type":"xmc","settings":{"password":"secret","profiles":[{"username":"bad name","uuid":"123e4567-e89b-12d3-a456-426614174000","texturesValue":"v","texturesSignature":"s"}]}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"tcp":[{"type":"xmc","settings":{"password":"secret","profiles":[{"username":"Player","uuid":"bad","texturesValue":"v","texturesSignature":"s"}]}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"tcp":[{"type":"xmc","settings":{"password":"secret","profiles":[{"username":"Player","uuid":"123e4567-e89b-12d3-a456-426614174000","texturesValue":"","texturesSignature":"s"}]}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"tcp":[{"type":"xmc","settings":{"password":"secret","profiles":[{"username":"Player","uuid":"123e4567-e89b-12d3-a456-426614174000","texturesValue":"v","texturesSignature":"s"}],"paddings":[{"length":"0-10","direction":"c2s"}]}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"tcp":[{"type":"xmc","settings":{"password":"secret","profiles":[{"username":"Player","uuid":"123e4567-e89b-12d3-a456-426614174000","texturesValue":"v","texturesSignature":"s"}],"noPadding":true,"paddings":[{"length":"1","direction":"c2s"}]}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"tcp":[{"type":"xmc","settings":{"yggdrasil":{"api":"ftp://skin.example/api","username":"user","password":"pass"}}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"tcp":[{"type":"xmc","settings":{"password":"secret","profiles":[{"username":"Player","uuid":"123e4567-e89b-12d3-a456-426614174000","texturesValue":"v","texturesSignature":"s"}],"protocolVersion":4294967296}}]}}}]}"""
        )
        invalid.forEach { assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(it)) }
    }

    @Test
    fun validatesPinnedRealmFinalMaskUrlAndStunServers() {
        val valid = listOf(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"realm","settings":{"url":"realm://token@relay.example:443/realm-id","stunServers":["stun.example:3478","[2001:db8::1]:3478"],"ipMode":"dual","tlsConfig":{},"portMapping":{}}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"realm","settings":{"url":"realm+http://token@relay.example/realm-id","stunServers":["stun.example:3478"]}}]}}}]}"""
        )
        valid.forEach { assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(it)) }

        val invalid = listOf(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"realm","settings":{"url":"https://relay.example/id","stunServers":["stun.example:3478"]}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"realm","settings":{"url":"realm://@relay.example/id","stunServers":["stun.example:3478"]}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"realm","settings":{"url":"realm://token@relay.example/id","stunServers":[]}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"realm","settings":{"url":"realm://token@relay.example/id","stunServers":["stun.example"]}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"realm","settings":{"url":"realm://token@relay.example/id","stunServers":["stun.example:70000"]}}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"finalmask":{"udp":[{"type":"realm","settings":{"url":"realm://token@relay.example/id","stunServers":["stun.example:3478"],"tlsConfig":[]}}]}}}]}"""
        )
        invalid.forEach { assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(it)) }
    }

    @Test
    fun rejectsRemovedNonZeroVmessAlterIdButAllowsZero() {
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"vmess","settings":{"alterId":1}}]}"""
        ))
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"vmess","settings":{"alterId":0}}]}"""
        ))
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"vmess","settings":{"alterId":"1"}}]}"""
        ))
    }

    @Test
    fun rejectsXdriveManagedTransportOnInboundAndOutbound() {
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"network":"xdrive"}}]}"""
        ))
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"inbounds":[{"protocol":"dokodemo-door","streamSettings":{"method":"XDRIVE"}}]}"""
        ))
    }

    @Test
    fun normalizesCaseAndUnicodeCompatibilityAliases() {
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"OUTBOUNDS":[{"protocol":"vless","STREAMSETTINGS":{"NETWORK":"xdrive"}}]}"""
        ))
    }

    @Test
    fun ignoresDormantXdriveTransportOnSkippedOutboundProtocols() {
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"freedom","streamSettings":{"network":"xdrive"}}]}"""
        ))
    }

    @Test
    fun rejectsScheduledGeodataUpdaterUntilNativeLifecycleSupportsIt() {
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"geodata":{"cron":"0 0 * * *"}}"""
        ))
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"geodata":{"cron":""}}"""
        ))
    }

    @Test
    fun rejectsFakeDnsPoolsThatOverlapNativeReservedAddressRanges() {
        assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"fakedns":{"ipPool":"10.0.85.0/24","poolSize":16}}"""
        ))
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"fakedns":{"ipPool":"198.18.0.0/15","poolSize":65536}}"""
        ))
    }

    @Test
    fun malformedJsonIsLeftForXrayEngineToReject() {
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported("{"))
    }


    @Test
    fun validatesPinnedSockoptEnumsTypesAndIntegerRanges() {
        val valid = listOf(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"sockopt":{"tcpFastOpen":true,"domainStrategy":"UseIPv4v6","addressPortStrategy":"srvPortAndAddress","tcpKeepAliveIdle":30,"mark":12,"tcpMptcp":false}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"sockopt":{"tcpFastOpen":256,"tproxy":"redirect","happyEyeballs":{"prioritizeIPv6":true,"tryDelayMs":250,"interleave":1,"maxConcurrentTry":4}}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"sockopt":{"tcpFastOpen":2147483648}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"sockopt":{"tcpFastOpen":1.5}}}]}""",
            """{"inbounds":[{"protocol":"socks","streamSettings":{"sockopt":{"domainStrategy":"forceIPv6v4","trustedXForwardedFor":["127.0.0.1","::1"]}}}]}"""
        )
        valid.forEach { assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(it)) }

        val invalid = listOf(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"sockopt":{"tcpFastOpen":"true"}}}]}""",
                        """{"outbounds":[{"protocol":"vless","streamSettings":{"sockopt":{"domainStrategy":"ipv4"}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"sockopt":{"addressPortStrategy":"srv"}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"sockopt":{"mark":2147483648}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"sockopt":{"tcpMptcp":"true"}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"sockopt":{"unknownOption":true}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"sockopt":[]}}]}"""
        )
        invalid.forEach { assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(it)) }
    }

    @Test
    fun validatesPinnedCustomSockoptAndHappyEyeballsShapes() {
        assertTrue(NativeXrayConfigCompatibilityValidator.isSupported(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"sockopt":{"customSockopt":[{"system":"android","network":"tcp","level":"6","opt":"1","value":"1","type":"int"}],"happyEyeballs":{"tryDelayMs":0,"interleave":1,"maxConcurrentTry":4}}}}]}"""
        ))
        val invalid = listOf(
            """{"outbounds":[{"protocol":"vless","streamSettings":{"sockopt":{"customSockopt":[{"opt":"not-number","value":"1","type":"int"}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"sockopt":{"customSockopt":[{"opt":"1","value":"x","type":"int"}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"sockopt":{"customSockopt":[{"opt":"1","value":"x","type":"bytes"}]}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"sockopt":{"happyEyeballs":{"interleave":4294967296}}}}]}""",
            """{"outbounds":[{"protocol":"vless","streamSettings":{"sockopt":{"happyEyeballs":{"prioritizeIPv6":"yes"}}}}]}"""
        )
        invalid.forEach { assertFalse(NativeXrayConfigCompatibilityValidator.isSupported(it)) }
    }

}
