package com.nexo.nativeapp.nativeengine

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

/**
 * Explicit, validated inputs for one Android TUN interface.
 *
 * This deliberately has no implicit addresses, routes, DNS servers or default route.
 * The profile/runtime adapter must choose these values from a reviewed packet-path
 * contract before it can ask the service to establish an interface.
 */
internal data class NativeTunInterfaceConfiguration(
    val sessionName: String,
    val mtu: Int,
    val addresses: List<InterfaceAddress>,
    val routes: List<IpPrefix>,
    val dnsServers: List<String>,
    /** User-selected apps excluded from the VPN in bypass mode. */
    val disallowedApplications: List<String> = emptyList(),
    /** User-selected apps included in the VPN in proxy-selected-apps mode. */
    val allowedApplications: List<String> = emptyList(),
) {
    data class InterfaceAddress(val address: String, val prefixLength: Int)
    data class IpPrefix(val address: String, val prefixLength: Int)

    fun validate(): NativeTunInterfaceConfiguration {
        require(sessionName.isNotBlank() && sessionName.length <= MAX_SESSION_NAME_LENGTH) {
            "VPN session name is invalid."
        }
        require(mtu in MIN_MTU..MAX_MTU) { "VPN MTU is outside the supported safe range." }
        require(addresses.isNotEmpty()) { "At least one TUN interface address is required." }
        require(routes.isNotEmpty()) { "At least one explicit TUN route is required." }
        require(dnsServers.isNotEmpty()) { "At least one explicit VPN DNS server is required." }
        require(
            addresses.size <= MAX_ADDRESSES &&
                routes.size <= MAX_ROUTES &&
                dnsServers.size <= MAX_DNS_SERVERS &&
                disallowedApplications.size <= MAX_DISALLOWED_APPLICATIONS &&
                allowedApplications.size <= MAX_DISALLOWED_APPLICATIONS
        ) {
            "VPN interface configuration contains too many entries."
        }
        require(disallowedApplications.all(::isValidDisallowedApplication)) {
            "A split-tunnelling package name is invalid or refers to the Nexo VPN app."
        }
        require(disallowedApplications.distinct().size == disallowedApplications.size) {
            "Duplicate split-tunnelling package names are not allowed."
        }
        require(allowedApplications.all(::isValidDisallowedApplication)) {
            "A split-tunnelling package name is invalid or refers to the Nexo VPN app."
        }
        require(allowedApplications.distinct().size == allowedApplications.size) {
            "Duplicate split-tunnelling package names are not allowed."
        }
        require(disallowedApplications.isEmpty() || allowedApplications.isEmpty()) {
            "Allow-list and bypass application policies cannot be active together."
        }

        val parsedAddresses = addresses.map {
            val parsed = parseNumericAddress(it.address)
            require(it.prefixLength in 1..parsed.address.size * 8) {
                "TUN interface address prefix length is invalid."
            }
            parsed
        }
        require(parsedAddresses.map { it.hostAddress }.distinct().size == parsedAddresses.size) {
            "Duplicate TUN interface addresses are not allowed."
        }

        val parsedRoutes = routes.map {
            val parsed = parseNumericAddress(it.address)
            require(it.prefixLength in 0..parsed.address.size * 8) {
                "TUN route prefix length is invalid."
            }
            ParsedPrefix(parsed.address, it.prefixLength)
        }
        require(routes.map { "${it.address}/${it.prefixLength}" }.distinct().size == routes.size) {
            "Duplicate TUN routes are not allowed."
        }

        parsedAddresses.forEach { address ->
            require(parsedRoutes.any { it.address.size == address.address.size }) {
                "Every configured TUN address family must have an explicit route."
            }
        }
        parsedRoutes.forEach { route ->
            require(parsedAddresses.any { it.address.size == route.address.size }) {
                "A TUN route cannot enable an address family without a configured interface address."
            }
        }
        // RFC 8200 requires every IPv6 link to support an MTU of at least 1280.
        // Keep smaller IPv4-only configurations possible, but never create an
        // IPv6-capable TUN whose MTU guarantees black-holed/invalid IPv6 packets.
        if (parsedAddresses.any { it.address.size == 16 }) {
            require(mtu >= MIN_IPV6_MTU) {
                "An IPv6-capable TUN requires an MTU of at least 1280 bytes."
            }
        }

        val parsedDns = dnsServers.map(::parseNumericAddress)
        require(parsedDns.map { it.hostAddress }.distinct().size == parsedDns.size) {
            "Duplicate VPN DNS servers are not allowed."
        }
        parsedDns.forEach { dns ->
            require(parsedRoutes.any { route -> route.contains(dns.address) }) {
                "Every VPN DNS server must be reachable through an explicit TUN route."
            }
        }
        return this
    }

    internal fun applyTo(builder: android.net.VpnService.Builder): android.net.VpnService.Builder {
        validate()
        builder.setSession(sessionName).setMtu(mtu)
        addresses.forEach { builder.addAddress(it.address, it.prefixLength) }
        routes.forEach { builder.addRoute(it.address, it.prefixLength) }
        dnsServers.forEach(builder::addDnsServer)
        disallowedApplications.forEach(builder::addDisallowedApplication)
        allowedApplications.forEach(builder::addAllowedApplication)
        return builder
    }

    private data class ParsedPrefix(val address: ByteArray, val prefixLength: Int) {
        fun contains(candidate: ByteArray): Boolean {
            if (address.size != candidate.size) return false
            val fullBytes = prefixLength / 8
            val remainingBits = prefixLength % 8
            for (index in 0 until fullBytes) {
                if (address[index] != candidate[index]) return false
            }
            if (remainingBits == 0) return true
            val mask = (0xff shl (8 - remainingBits)) and 0xff
            return (address[fullBytes].toInt() and mask) == (candidate[fullBytes].toInt() and mask)
        }
    }

    companion object {
        const val MIN_MTU = 576
        private const val MIN_IPV6_MTU = 1280
        const val MAX_MTU = 9000
        const val MAX_SESSION_NAME_LENGTH = 80
        const val MAX_ADDRESSES = 8
        const val MAX_ROUTES = 128
        const val MAX_DNS_SERVERS = 8
        const val MAX_DISALLOWED_APPLICATIONS = 2048
        private const val NEXO_APPLICATION_ID = "com.nexo.nexo_vpn"
        private val PACKAGE_NAME = Regex("[A-Za-z_][A-Za-z0-9_]*(?:\\.[A-Za-z_][A-Za-z0-9_]*)+")

        /**
         * Native Xray full-tunnel policy used by the service startup transaction.
         * Selected apps are applied through Builder.addAllowedApplication or
         * Builder.addDisallowedApplication, matching v2rayNG's per-app modes.
         */
        fun forXrayFullTunnel(
            sessionName: String,
            mtu: Int = NativeXrayConfigAssembler.DEFAULT_TUN_MTU,
            disallowedApplications: List<String> = emptyList(),
            allowedApplications: List<String> = emptyList(),
        ): NativeTunInterfaceConfiguration = NativeTunInterfaceConfiguration(
            sessionName = sessionName,
            mtu = mtu,
            addresses = listOf(
                InterfaceAddress("26.26.26.1", 30),
                InterfaceAddress("fd26:26:26::1", 126),
            ),
            routes = listOf(
                IpPrefix("0.0.0.0", 0),
                IpPrefix("::", 0),
            ),
            dnsServers = listOf("10.0.85.53"),
            disallowedApplications = disallowedApplications,
            allowedApplications = allowedApplications,
        ).validate()

        private fun isValidDisallowedApplication(packageName: String): Boolean =
            packageName.length <= 255 &&
                PACKAGE_NAME.matches(packageName) &&
                packageName != NEXO_APPLICATION_ID

        /** Accept numeric IPv4/IPv6 literals only; never perform hostname resolution here. */
        private fun parseNumericAddress(value: String): InetAddress {
            require(value.isNotBlank() && value.length <= 64 && '%' !in value) {
                "VPN interface address is invalid."
            }
            val address = if (':' in value) {
                require(value.matches(Regex("[0-9A-Fa-f:.]+"))) { "VPN IPv6 address is invalid." }
                InetAddress.getByName(value).also {
                    require(it is Inet6Address && it.address.size == 16) { "VPN IPv6 address is invalid." }
                }
            } else {
                require(value.matches(Regex("(?:[0-9]{1,3}\\.){3}[0-9]{1,3}"))) {
                    "VPN IPv4 address is invalid."
                }
                val parts = value.split('.')
                val octets = parts.map { it.toIntOrNull() }
                require(
                    octets.size == 4 &&
                        octets.all { it != null && it in 0..255 } &&
                        parts.indices.all { parts[it] == octets[it].toString() },
                ) {
                    "VPN IPv4 address is invalid."
                }
                InetAddress.getByAddress(octets.map { it!!.toByte() }.toByteArray()).also {
                    require(it is Inet4Address) { "VPN IPv4 address is invalid." }
                }
            }
            return address
        }
    }
}
