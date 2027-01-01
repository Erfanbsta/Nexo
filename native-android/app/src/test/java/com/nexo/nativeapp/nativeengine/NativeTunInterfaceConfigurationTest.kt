package com.nexo.nativeapp.nativeengine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeTunInterfaceConfigurationTest {
    @Test
    fun xrayFullTunnelFactoryUsesReviewedDualStackAndVirtualDnsPolicy() {
        val config = NativeTunInterfaceConfiguration.forXrayFullTunnel("Nexo Native", mtu = 1420)

        assertEquals(1420, config.mtu)
        assertEquals(
            listOf("26.26.26.1/30", "fd26:26:26::1/126"),
            config.addresses.map { "${it.address}/${it.prefixLength}" },
        )
        assertEquals(
            listOf("0.0.0.0/0", "::/0"),
            config.routes.map { "${it.address}/${it.prefixLength}" },
        )
        assertEquals(listOf("10.0.85.53"), config.dnsServers)
        assertTrue(config.disallowedApplications.isEmpty())
    }

    @Test
    fun rejectsDualStackTunBelowTheIpv6MinimumMtu() {
        assertTrue(
            runCatching {
                NativeTunInterfaceConfiguration.forXrayFullTunnel("Nexo Native", mtu = 1279)
            }.isFailure,
        )
        // IPv4-only configurations may still use the IPv4 minimum.
        assertEquals(
            576,
            validConfig().copy(mtu = 576).validate().mtu,
        )
    }

    @Test
    fun acceptsExplicitDualStackRoutesAndDns() {
        val config = NativeTunInterfaceConfiguration(
            sessionName = "Nexo Native",
            mtu = 1500,
            addresses = listOf(
                NativeTunInterfaceConfiguration.InterfaceAddress("10.64.0.2", 32),
                NativeTunInterfaceConfiguration.InterfaceAddress("fd00:64::2", 128),
            ),
            routes = listOf(
                NativeTunInterfaceConfiguration.IpPrefix("0.0.0.0", 0),
                NativeTunInterfaceConfiguration.IpPrefix("::", 0),
            ),
            dnsServers = listOf("10.64.0.1", "fd00:64::1"),
        )
        assertEquals(config, config.validate())
    }

    @Test
    fun carriesValidatedUserSelectedAppsAsVpnExclusions() {
        val excluded = listOf("com.example.browser", "org.example.messaging")
        val config = NativeTunInterfaceConfiguration.forXrayFullTunnel(
            "Nexo Native",
            disallowedApplications = excluded,
        )

        assertEquals(excluded, config.disallowedApplications)
        assertEquals(config, config.validate())
    }

    @Test
    fun supportsSelectedAppsAsAnAllowListAndRejectsMixedPolicies() {
        val selected = listOf("com.example.browser", "org.example.chat")
        val config = NativeTunInterfaceConfiguration.forXrayFullTunnel(
            "Nexo Native",
            allowedApplications = selected,
        )
        assertEquals(selected, config.allowedApplications)
        assertTrue(config.disallowedApplications.isEmpty())
        assertEquals(config, config.validate())
        assertInvalid(config.copy(disallowedApplications = listOf("com.example.other")))
    }

    @Test
    fun rejectsInvalidDuplicateSelfAndExcessiveAppExclusions() {
        val base = validConfig()
        assertInvalid(base.copy(disallowedApplications = listOf("not a package")))
        assertInvalid(base.copy(disallowedApplications = listOf("com.nexo.nexo_vpn")))
        assertInvalid(base.copy(disallowedApplications = listOf("com.example.app", "com.example.app")))
        assertInvalid(
            base.copy(disallowedApplications = (0 until 2049).map { "com.example.app$it" }),
        )
    }

    @Test
    fun rejectsImplicitOrIncompleteRoutingAndDns() {
        val base = validConfig()
        assertInvalid(base.copy(routes = emptyList()))
        assertInvalid(base.copy(dnsServers = emptyList()))
        assertInvalid(base.copy(routes = base.routes + NativeTunInterfaceConfiguration.IpPrefix("::", 0)))
        // A narrower explicit route is valid split-routing policy when it covers DNS.
        val splitRoute = base.copy(routes = listOf(NativeTunInterfaceConfiguration.IpPrefix("10.0.0.0", 8)))
        assertEquals(splitRoute, splitRoute.validate())
        assertInvalid(
            base.copy(
                routes = listOf(NativeTunInterfaceConfiguration.IpPrefix("10.0.0.0", 8)),
                dnsServers = listOf("192.0.2.53"),
            ),
        )
    }

    @Test
    fun rejectsHostnamesMalformedAddressesAndInvalidPrefixes() {
        val base = validConfig()
        assertInvalid(base.copy(dnsServers = listOf("dns.example.com")))
        assertInvalid(base.copy(addresses = listOf(NativeTunInterfaceConfiguration.InterfaceAddress("10.0.0.1", 33))))
        assertInvalid(base.copy(routes = listOf(NativeTunInterfaceConfiguration.IpPrefix("10.0.0.0", 33))))
        assertInvalid(base.copy(addresses = listOf(NativeTunInterfaceConfiguration.InterfaceAddress("fe80::1%wlan0", 64))))
        assertInvalid(base.copy(addresses = listOf(NativeTunInterfaceConfiguration.InterfaceAddress("999.1.1.1", 24))))
        assertInvalid(base.copy(addresses = listOf(NativeTunInterfaceConfiguration.InterfaceAddress("010.1.1.1", 24))))
    }

    @Test
    fun rejectsDuplicateEntriesAndOutOfRangeMtu() {
        val base = validConfig()
        assertInvalid(base.copy(mtu = 500))
        assertInvalid(base.copy(addresses = base.addresses + base.addresses))
        assertInvalid(base.copy(routes = base.routes + base.routes))
        assertInvalid(base.copy(dnsServers = base.dnsServers + base.dnsServers))
    }

    @Test
    fun verifiesDnsAddressIsCoveredByAConfiguredRoute() {
        val config = validConfig().copy(
            routes = listOf(NativeTunInterfaceConfiguration.IpPrefix("10.20.0.0", 16)),
            dnsServers = listOf("10.21.0.1"),
        )
        assertTrue(runCatching { config.validate() }.isFailure)
    }

    private fun validConfig() = NativeTunInterfaceConfiguration(
        sessionName = "Nexo",
        mtu = 1500,
        addresses = listOf(NativeTunInterfaceConfiguration.InterfaceAddress("10.20.0.2", 32)),
        routes = listOf(NativeTunInterfaceConfiguration.IpPrefix("0.0.0.0", 0)),
        dnsServers = listOf("10.20.0.1"),
    )

    private fun assertInvalid(config: NativeTunInterfaceConfiguration) {
        assertTrue("Expected invalid config: $config", runCatching { config.validate() }.isFailure)
    }
}
