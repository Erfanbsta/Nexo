package com.nexo.nativeapp.nativeengine

import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.util.Base64
import java.util.Locale

/**
 * Applies the pinned Xray v26.12.31 FinalMask registries and QUIC parameter bounds.
 *
 * This is intentionally a schema gate, not a claim that every mask settings object or
 * transport pairing is supported by Nexo. Those require separate source/runtime evidence.
 */
internal object NativeXrayFinalMaskPolicy {
    private val tcpMasks = setOf(
        "filter", "header-custom", "proxy-protocol", "fragment", "tsudoku", "xmc",
    )
    private val udpMasks = setOf(
        "filter", "header-custom", "mkcp-legacy", "noise", "salamander",
        "tsudoku", "xdns", "xicmp", "realm", "udphop", "turn",
    )
    private val finalMaskFields = setOf("tcp", "udp", "quicparams")
    private val quicFields = setOf(
        "congestion", "bbrprofile", "debug", "brutalup", "brutaldown",
        "brutaldisablelosscompensation", "initstreamreceivewindow",
        "maxstreamreceivewindow", "initconnectionreceivewindow",
        "maxconnectionreceivewindow", "maxidletimeout", "keepaliveperiod", "disablepathmtudiscovery",
        "disablechromeparrot", "disablegso", "maxincomingstreams",
        "disablestatelessreset",
    )
    private val congestionValues = setOf("", "reno", "bbr", "brutal", "force-brutal")
    private val bbrProfiles = setOf("", "conservative", "standard", "aggressive")
    private val windowFields = setOf(
        "initstreamreceivewindow", "maxstreamreceivewindow",
        "initconnectionreceivewindow", "maxconnectionreceivewindow",
    )

    fun validate(config: JSONObject) {
        for (collection in listOf("inbounds", "outbounds")) {
            val entries = field(config, collection) as? JSONArray ?: continue
            for (index in 0 until entries.length()) {
                val entry = entries.opt(index) as? JSONObject ?: continue
                val stream = field(entry, "streamSettings") as? JSONObject ?: continue
                val finalMaskValue = field(stream, "finalmask") ?: continue
                val finalMask = finalMaskValue as? JSONObject
                    ?: throw IllegalArgumentException("Xray streamSettings.finalmask must be an object.")
                for (key in finalMask.keys()) {
                    require(normalize(key) in finalMaskFields) { "Unsupported Xray FinalMask field." }
                }
                validateMasks(field(finalMask, "tcp"), tcpMasks, "TCP")
                validateMasks(field(finalMask, "udp"), udpMasks, "UDP")
                val quicValue = field(finalMask, "quicparams")
                if (quicValue != null) {
                    val quic = quicValue as? JSONObject
                        ?: throw IllegalArgumentException("Xray FinalMask quicParams must be an object.")
                    validateQuic(quic)
                }
                validateTransportConstraints(stream, finalMask)
            }
        }
    }

    private fun validateMasks(value: Any?, allowed: Set<String>, label: String) {
        if (value == null) return
        val masks = value as? JSONArray
            ?: throw IllegalArgumentException("Xray FinalMask $label masks must be an array.")
        for (index in 0 until masks.length()) {
            val mask = masks.opt(index) as? JSONObject
                ?: throw IllegalArgumentException("Xray FinalMask $label entry must be an object.")
            val type = field(mask, "type") as? String
                ?: throw IllegalArgumentException("Xray FinalMask $label entry requires a type.")
            require(type in allowed) {
                "Unsupported Xray FinalMask $label mask type."
            }
            val settings = field(mask, "settings")
            require(settings == null || settings is JSONObject) {
                "Xray FinalMask mask settings must be an object."
            }
            for (key in mask.keys()) {
                require(normalize(key) in setOf("type", "settings")) {
                    "Unsupported Xray FinalMask mask-entry field."
                }
            }
            val settingsObject = settings as? JSONObject ?: JSONObject()
            when (type) {
                "header-custom" -> validateHeaderCustom(settingsObject, label)
                "filter" -> validateFilter(settingsObject)
                "proxy-protocol" -> validateProxyProtocol(settingsObject)
                "fragment" -> validateFragment(settingsObject)
                "noise" -> validateNoise(settingsObject)
                "salamander" -> validateSalamander(settingsObject)
                "tsudoku" -> validateTsudoku(settingsObject)
                "xicmp" -> validateXicmp(settingsObject)
                "xdns" -> validateXdns(settingsObject)
                "turn" -> validateTurn(settingsObject)
                "xmc" -> validateXmc(settingsObject)
                "realm" -> validateRealm(settingsObject)
                "udphop" -> validateUdpHop(settingsObject)
            }
        }
    }

    private fun validateQuic(quic: JSONObject) {
        for (key in quic.keys()) {
            require(normalize(key) in quicFields) { "Unsupported Xray QUIC parameter field." }
        }
        val congestionValue = field(quic, "congestion")
        val congestion = if (congestionValue == null) null else
            (congestionValue as? String)?.lowercase(Locale.ROOT)
                ?: throw IllegalArgumentException("Xray QUIC congestion must be a string.")
        require(congestion == null || congestion in congestionValues) {
            "Xray QUIC congestion must be reno, bbr, brutal or force-brutal."
        }
        val bbrProfileValue = field(quic, "bbrprofile")
        if (bbrProfileValue != null) {
            require(bbrProfileValue is String && bbrProfileValue.lowercase(Locale.ROOT) in bbrProfiles) {
                "Xray QUIC BBR profile is invalid."
            }
        }
        for (key in windowFields) {
            val value = field(quic, key) ?: continue
            val number = exactLong(value) ?: throw IllegalArgumentException("Xray QUIC receive window must be an integer.")
            require(number == 0L || number >= MIN_QUIC_WINDOW) {
                "Xray QUIC receive windows must be zero or at least 16384."
            }
        }
        val idle = optionalLong(quic, "maxidletimeout")
        require(idle == null || idle == 0L || idle in 4L..120L) {
            "Xray QUIC maxIdleTimeout must be zero or 4..120 seconds."
        }
        val keepAlive = optionalLong(quic, "keepaliveperiod")
        require(keepAlive == null || keepAlive == 0L || keepAlive in 2L..60L) {
            "Xray QUIC keepAlivePeriod must be zero or 2..60 seconds."
        }
        val incoming = optionalLong(quic, "maxincomingstreams")
        require(incoming == null || incoming == 0L || incoming >= 8L) {
            "Xray QUIC maxIncomingStreams must be zero or at least 8."
        }
        for (key in setOf("debug", "brutaldisablelosscompensation", "disablepathmtudiscovery",
            "disablechromeparrot", "disablegso", "disablestatelessreset")) {
            val value = field(quic, key) ?: continue
            require(value is Boolean) { "Xray QUIC $key must be a boolean." }
        }
        val brutalUp = field(quic, "brutalup")?.let { parseBandwidthBytesPerSecond(it, "brutalUp") }
        val brutalDown = field(quic, "brutaldown")?.let { parseBandwidthBytesPerSecond(it, "brutalDown") }
        for (rate in listOfNotNull(brutalUp, brutalDown)) {
            require(rate == BigDecimal.ZERO || rate >= MIN_BRUTAL_BYTES_PER_SECOND) {
                "Xray QUIC non-zero brutal bandwidth must be at least 65536 bytes per second."
            }
        }
        if (congestion == "force-brutal") {
            require(brutalUp != null && brutalUp > BigDecimal.ZERO) {
                "Xray force-brutal congestion requires positive brutalUp."
            }
        }
    }




    private fun validateHeaderCustom(settings: JSONObject, transport: String) {
        if (transport == "TCP") {
            val allowed = setOf("clients", "servers", "errors")
            for (key in settings.keys()) require(normalize(key) in allowed) {
                "Unsupported Xray Header-Custom TCP setting."
            }
            for (key in allowed) {
                val value = field(settings, key) ?: continue
                val sequences = value as? JSONArray
                    ?: throw IllegalArgumentException("Header-Custom TCP $key must be an array.")
                for (sequenceIndex in 0 until sequences.length()) {
                    val sequence = sequences.opt(sequenceIndex) as? JSONArray
                        ?: throw IllegalArgumentException("Header-Custom TCP sequence must be an array.")
                    for (itemIndex in 0 until sequence.length()) {
                        val item = sequence.opt(itemIndex) as? JSONObject
                            ?: throw IllegalArgumentException("Header-Custom TCP item must be an object.")
                        validateHeaderCustomItem(item, tcp = true, depth = 0)
                    }
                }
            }
        } else {
            val allowed = setOf("mode", "client", "server")
            for (key in settings.keys()) require(normalize(key) in allowed) {
                "Unsupported Xray Header-Custom UDP setting."
            }
            val mode = field(settings, "mode")
            require(mode == null || (mode is String && mode in setOf("", "prefix", "standalone"))) {
                "Xray Header-Custom UDP mode is invalid."
            }
            for (key in setOf("client", "server")) {
                val value = field(settings, key) ?: continue
                val items = value as? JSONArray
                    ?: throw IllegalArgumentException("Header-Custom UDP $key must be an array.")
                for (index in 0 until items.length()) {
                    val item = items.opt(index) as? JSONObject
                        ?: throw IllegalArgumentException("Header-Custom UDP item must be an object.")
                    validateHeaderCustomItem(item, tcp = false, depth = 0)
                }
            }
        }
    }

    private fun validateHeaderCustomItem(item: JSONObject, tcp: Boolean, depth: Int) {
        require(depth <= 16) { "Xray Header-Custom transform nesting is too deep." }
        val allowed = if (tcp) {
            setOf("delay", "rand", "randrange", "capture", "type", "reuse", "transform", "packet")
        } else {
            setOf("rand", "randrange", "capture", "type", "reuse", "transform", "packet")
        }
        for (key in item.keys()) require(normalize(key) in allowed) {
            "Unsupported Xray Header-Custom item field."
        }
        if (tcp) parseIntRange(field(item, "delay"), "Header-Custom delay", defaultZero = true)
        val randValue = field(item, "rand")
        val rand = if (randValue == null) 0L else exactLong(randValue)
            ?: throw IllegalArgumentException("Header-Custom rand must be an int32.")
        require(rand in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) {
            "Header-Custom rand is outside the int32 range."
        }
        val capture = field(item, "capture")
        val reuse = field(item, "reuse")
        require(capture == null || capture is String)
        require(reuse == null || reuse is String)
        require((capture as? String)?.let(::isValidCustomVariableName) != false)
        require((reuse as? String)?.let(::isValidCustomVariableName) != false)
        val packet = field(item, "packet")
        val transform = field(item, "transform")
        require(transform == null || transform is JSONObject) {
            "Header-Custom transform must be an object."
        }
        val kinds = listOf(
            packet != null,
            rand > 0L,
            !((reuse as? String).isNullOrEmpty()),
            transform != null,
        ).count { it }
        require(kinds <= 1 && (kinds != 0 || (capture as? String).isNullOrEmpty())) {
            "Header-Custom item must select at most one packet, rand, reuse or transform kind."
        }
        val typeValue = field(item, "type")
        require(typeValue == null || typeValue is String) {
            "Header-Custom packet type must be a string."
        }
        if (packet != null) validateHeaderCustomPacket(packet, (typeValue as? String).orEmpty().lowercase(Locale.ROOT))
        val randRange = field(item, "randrange")
        if (randRange != null) {
            val range = parseIntRange(randRange, "Header-Custom randRange")
            require(range.first >= 0L && range.second <= 255L) {
                "Header-Custom randRange must be within 0..255."
            }
        }
        if (transform is JSONObject) validateHeaderCustomTransform(transform, depth + 1)
    }

    private fun validateHeaderCustomTransform(transform: JSONObject, depth: Int) {
        require(depth <= 16) { "Xray Header-Custom transform nesting is too deep." }
        for (key in transform.keys()) require(normalize(key) in setOf("op", "args")) {
            "Unsupported Xray Header-Custom transform field."
        }
        val op = field(transform, "op")
        require(op is String && op.isNotEmpty()) { "Header-Custom transform op is required." }
        val argsValue = field(transform, "args")
        val args = argsValue as? JSONArray
            ?: throw IllegalArgumentException("Header-Custom transform args must be an array.")
        require(args.length() > 0) { "Header-Custom transform args cannot be empty." }
        for (index in 0 until args.length()) {
            val arg = args.opt(index) as? JSONObject
                ?: throw IllegalArgumentException("Header-Custom transform arg must be an object.")
            val allowed = setOf("type", "bytes", "u64", "reuse", "metadata", "transform")
            for (key in arg.keys()) require(normalize(key) in allowed) {
                "Unsupported Header-Custom transform arg field."
            }
            val bytes = field(arg, "bytes")
            val u64 = field(arg, "u64")
            val reuse = field(arg, "reuse")
            val metadata = field(arg, "metadata")
            val nested = field(arg, "transform")
            require(reuse == null || reuse is String) { "Header-Custom transform reuse must be a string." }
            require(metadata == null || metadata is String) { "Header-Custom transform metadata must be a string." }
            val kinds = listOf(bytes != null, u64 != null, !((reuse as? String).isNullOrEmpty()),
                !((metadata as? String).isNullOrEmpty()), nested != null).count { it }
            require(kinds == 1) { "Header-Custom transform arg must set exactly one value." }
            val type = field(arg, "type")
            require(type == null || type is String) { "Header-Custom transform arg type must be a string." }
            if (bytes != null) validateHeaderCustomPacket(bytes, (type as? String).orEmpty().lowercase(Locale.ROOT))
            if (u64 != null) {
                val number = exactBigInteger(u64)
                    ?: throw IllegalArgumentException("Header-Custom u64 must be an unsigned integer.")
                require(number.signum() >= 0 && number.bitLength() <= 64) {
                    "Header-Custom u64 is outside the uint64 range."
                }
            }
            if (reuse != null) require(reuse is String && isValidCustomVariableName(reuse))
            if (metadata != null) require(metadata is String && metadata.isNotEmpty())
            if (nested != null) {
                val nestedObject = nested as? JSONObject
                    ?: throw IllegalArgumentException("Header-Custom nested transform must be an object.")
                validateHeaderCustomTransform(nestedObject, depth + 1)
            }
        }
    }

    private fun validateHeaderCustomPacket(value: Any, type: String) {
        require(type in setOf("", "array", "str", "hex", "base64")) {
            "Header-Custom packet encoding is unsupported."
        }
        when (type) {
            "str" -> require(value is String) { "Header-Custom string packet must be a string." }
            "hex" -> require(value is String && value.length % 2 == 0 &&
                value.all { it in "0123456789abcdefABCDEF" }) {
                "Header-Custom hex packet is invalid."
            }
            "base64" -> require(value is String && isValidBase64(value)) {
                "Header-Custom base64 packet is invalid."
            }
            "", "array" -> {
                if (value is JSONArray) validateNoiseByteArray(value)
                else require(value is String && isValidBase64(value)) {
                    "Header-Custom byte packet must be a byte array or base64 string."
                }
            }
        }
    }

    private fun isValidCustomVariableName(value: String): Boolean =
        value.isEmpty() || (value.first().let { it == '_' || it.isLetter() && it.code < 128 } &&
            value.drop(1).all { it == '_' || it.isLetterOrDigit() && it.code < 128 })

    private fun exactBigInteger(value: Any): java.math.BigInteger? = when (value) {
        is Number -> runCatching { BigDecimal(value.toString()).toBigIntegerExact() }.getOrNull()
        else -> null
    }

    private fun validateFilter(s: JSONObject) {
        val allowed = setOf("blockedsourceips", "allowedsourceips")
        for (k in s.keys()) require(normalize(k) in allowed)
        for (k in allowed) {
            val v = field(s, k) ?: continue
            val a = v as? JSONArray ?: throw IllegalArgumentException("Filter source IPs must be arrays.")
            for (i in 0 until a.length()) require(a.opt(i) is String)
        }
    }

    private fun validateProxyProtocol(s: JSONObject) {
        for (k in s.keys()) require(normalize(k) == "version")
        val v = field(s, "version") ?: return
        val n = exactLong(v) ?: throw IllegalArgumentException("Proxy Protocol version must be an integer.")
        require(n in 0L..2L)
    }

    private fun validateSalamander(s: JSONObject) {
        for (k in s.keys()) require(normalize(k) in setOf("password", "packetsize"))
        val p = field(s, "password")
        require(p == null || p is String)
        val size = field(s, "packetsize") ?: return
        val r = parseIntRange(size, "Salamander packetSize", defaultZero = true)
        if (r.second > 0) require(r.first > 0 && r.second <= 2048)
    }

    private fun validateTsudoku(s: JSONObject) {
        val allowed = setOf("password", "paddingrate", "lowentropy")
        for (key in s.keys()) require(normalize(key) in allowed) {
            "Unsupported Xray Tsudoku setting."
        }

        val password = field(s, "password") as? String
            ?: throw IllegalArgumentException("Xray Tsudoku password must be a UUID.")
        require(TSUDOKU_UUID_PATTERN.matches(password)) {
            "Xray Tsudoku password must be a UUID."
        }

        val paddingRate = field(s, "paddingrate")
        if (paddingRate != null) {
            require(paddingRate is Number) { "Xray Tsudoku paddingRate must be numeric." }
            val rate = (paddingRate as Number).toDouble()
            require(rate.isFinite() && rate in 0.0..1.0) {
                "Xray Tsudoku paddingRate must be between 0 and 1."
            }
        }

        val lowEntropy = field(s, "lowentropy")
        require(lowEntropy == null || lowEntropy is Boolean) {
            "Xray Tsudoku lowEntropy must be a boolean."
        }
    }

    private fun validateXicmp(s: JSONObject) {
        for (k in s.keys()) require(normalize(k) in setOf("dgram", "ips"))
        val d = field(s, "dgram")
        require(d == null || d is Boolean)
        val v = field(s, "ips") ?: return
        val a = v as? JSONArray ?: throw IllegalArgumentException("Xicmp ips must be an array.")
        for (i in 0 until a.length()) {
            val ip = a.opt(i) as? String ?: throw IllegalArgumentException("Xicmp IP must be a string.")
            require(isIpLiteral(ip))
        }
    }

    private fun isIpLiteral(value: String): Boolean {
        if (value.isEmpty() || value.any { it.isWhitespace() }) return false
        if (':' in value) return runCatching {
            java.net.InetAddress.getByName(value) is java.net.Inet6Address
        }.getOrDefault(false)
        val parts = value.split('.')
        return parts.size == 4 && parts.all {
            it.isNotEmpty() && it.length <= 3 && it.all { c -> c in '0'..'9' } &&
                (it.toIntOrNull()?.let { n -> n in 0..255 } == true)
        }
    }


    private fun validateXdns(settings: JSONObject) {
        val allowed = setOf("domains", "resolvers", "extrapoll")
        for (key in settings.keys()) require(normalize(key) in allowed) {
            "Unsupported Xray XDNS setting."
        }
        val extraPoll = field(settings, "extrapoll")
        if (extraPoll != null) {
            val value = exactLong(extraPoll)
                ?: throw IllegalArgumentException("XDNS extraPoll must be an integer.")
            require(value in 0L..3L) { "XDNS extraPoll must be within 0..3." }
        }
        val domainsValue = field(settings, "domains")
        if (domainsValue != null) {
            val domains = domainsValue as? JSONArray
                ?: throw IllegalArgumentException("XDNS domains must be an array.")
            for (index in 0 until domains.length()) {
                val domain = domains.opt(index) as? JSONObject
                    ?: throw IllegalArgumentException("XDNS domain entry must be an object.")
                val domainFields = setOf("names", "lenlimit", "labellimit", "types", "edns0", "alphabet")
                for (key in domain.keys()) require(normalize(key) in domainFields) {
                    "Unsupported Xray XDNS domain field."
                }
                val namesValue = field(domain, "names")
                val names = namesValue as? JSONArray
                    ?: throw IllegalArgumentException("XDNS domain names must be an array.")
                require(names.length() > 0) { "XDNS domain names cannot be empty." }
                for (nameIndex in 0 until names.length()) {
                    val name = names.opt(nameIndex) as? String
                        ?: throw IllegalArgumentException("XDNS domain name must be a string.")
                    require(name.isNotBlank()) {
                        "XDNS domain name is invalid."
                    }
                }
                for (key in setOf("lenlimit", "labellimit", "edns0")) {
                    val value = field(domain, key) ?: continue
                    val number = exactLong(value)
                        ?: throw IllegalArgumentException("XDNS $key must be an integer.")
                    require(number in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) {
                        "XDNS $key is outside the int32 range."
                    }
                }
                val typesValue = field(domain, "types")
                if (typesValue != null) {
                    val types = typesValue as? JSONArray
                        ?: throw IllegalArgumentException("XDNS types must be an array.")
                    for (typeIndex in 0 until types.length()) {
                        val type = exactLong(types.opt(typeIndex))
                            ?: throw IllegalArgumentException("XDNS type entries must be integers.")
                        require(type in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) {
                            "XDNS type is outside the int32 range."
                        }
                    }
                }
                val alphabet = field(domain, "alphabet")
                require(alphabet == null || alphabet is String) {
                    "XDNS alphabet must be a string."
                }
            }
        }
        val resolversValue = field(settings, "resolvers")
        if (resolversValue != null) {
            val resolvers = resolversValue as? JSONArray
                ?: throw IllegalArgumentException("XDNS resolvers must be an array.")
            for (index in 0 until resolvers.length()) {
                val resolver = resolvers.opt(index) as? JSONObject
                    ?: throw IllegalArgumentException("XDNS resolver entry must be an object.")
                val resolverFields = setOf("addrs", "worker", "tlsconfig", "quicconfig")
                for (key in resolver.keys()) require(normalize(key) in resolverFields) {
                    "Unsupported Xray XDNS resolver field."
                }
                val addrsValue = field(resolver, "addrs")
                val addrs = addrsValue as? JSONArray
                    ?: throw IllegalArgumentException("XDNS resolver addrs must be an array.")
                require(addrs.length() > 0) { "XDNS resolver addrs cannot be empty." }
                for (addressIndex in 0 until addrs.length()) {
                    val address = addrs.opt(addressIndex) as? String
                        ?: throw IllegalArgumentException("XDNS resolver address must be a string.")
                    require(isValidXdnsResolverAddress(address)) {
                        "XDNS resolver address must use tcp, udp or https with a valid host and port."
                    }
                }
                val worker = field(resolver, "worker")
                if (worker != null) {
                    val value = exactLong(worker)
                        ?: throw IllegalArgumentException("XDNS worker must be an integer.")
                    require(value in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) {
                        "XDNS worker is outside the int32 range."
                    }
                }
                val tls = field(resolver, "tlsconfig")
                require(tls == null || tls is JSONObject) { "XDNS tlsConfig must be an object." }
                val quic = field(resolver, "quicconfig")
                require(quic == null || quic is JSONObject) { "XDNS quicConfig must be an object." }
                if (quic is JSONObject) {
                    val congestion = field(quic, "congestion")
                    require(congestion == null || congestion is String) {
                        "XDNS QUIC congestion must be a string."
                    }
                    require(congestion != "brutal") {
                        "XDNS does not accept QUIC brutal congestion; use force-brutal, bbr or reno."
                    }
                }
            }
        }
    }

    private fun isValidXdnsResolverAddress(value: String): Boolean {
        if (value.isBlank() || value.any { it.isWhitespace() }) return false
        return runCatching {
            val withScheme = if ("://" in value) value else "udp://$value"
            val uri = java.net.URI(withScheme)
            val scheme = uri.scheme?.lowercase(Locale.ROOT)
            if (scheme !in setOf("tcp", "udp", "https")) return@runCatching false
            if (uri.rawUserInfo != null || uri.host.isNullOrBlank()) return@runCatching false
            true
        }.getOrDefault(false)
    }

    private fun validateRealm(s: JSONObject) {
        val allowed = setOf("url", "stunservers", "tlsconfig", "ipmode", "portmapping")
        for (key in s.keys()) require(normalize(key) in allowed) {
            "Unsupported Xray Realm setting."
        }

        val rawUrl = field(s, "url") as? String
            ?: throw IllegalArgumentException("Xray Realm url is required.")
        val url = runCatching { java.net.URI(rawUrl) }.getOrNull()
            ?: throw IllegalArgumentException("Xray Realm url is invalid.")
        require(url.scheme in setOf("realm", "realm+http") &&
            !url.host.isNullOrBlank() && url.rawUserInfo?.isNotEmpty() == true &&
            url.rawPath?.removePrefix("/")?.isNotEmpty() == true &&
            url.port in -1..65535 && url.port != 0) {
            "Xray Realm url must contain a realm token, host and ID path."
        }

        val stunValue = field(s, "stunservers")
            ?: throw IllegalArgumentException("Xray Realm stunServers are required.")
        val stunServers = stunValue as? JSONArray
            ?: throw IllegalArgumentException("Xray Realm stunServers must be an array.")
        require(stunServers.length() > 0) { "Xray Realm stunServers cannot be empty." }
        for (index in 0 until stunServers.length()) {
            val server = stunServers.opt(index) as? String
                ?: throw IllegalArgumentException("Xray Realm STUN server must be a string.")
            require(isValidHostPort(server)) { "Xray Realm STUN server must be host:port." }
        }

        val tls = field(s, "tlsconfig")
        require(tls == null || tls is JSONObject) { "Xray Realm tlsConfig must be an object." }
        val ipMode = field(s, "ipmode")
        require(ipMode == null || ipMode is String) { "Xray Realm ipMode must be a string." }
        val mapping = field(s, "portmapping")
        require(mapping == null || mapping is JSONObject) { "Xray Realm portMapping must be an object." }
    }

    private fun isValidHostPort(value: String): Boolean {
        if (value.isBlank() || value.any { it.isWhitespace() }) return false
        return runCatching {
            val uri = java.net.URI("stun://$value")
            uri.rawUserInfo == null && uri.rawPath.isNullOrEmpty() &&
                !uri.host.isNullOrBlank() && uri.port in 1..65535
        }.getOrDefault(false)
    }

    private fun validateXmc(s: JSONObject) {
        val allowed = setOf("hostname", "profiles", "password", "paddings", "yggdrasil",
            "nopadding", "datachannel", "paddingchannel", "protocolversion")
        for (key in s.keys()) require(normalize(key) in allowed) {
            "Unsupported Xray XMC setting."
        }
        val hostname = field(s, "hostname")
        require(hostname == null || hostname is String) { "XMC hostname must be a string." }
        val password = field(s, "password")
        require(password == null || password is String) { "XMC password must be a string." }
        val noPadding = field(s, "nopadding")
        require(noPadding == null || noPadding is Boolean) { "XMC noPadding must be a boolean." }
        val protocolVersion = field(s, "protocolversion")
        if (protocolVersion != null) {
            val version = exactLong(protocolVersion)
                ?: throw IllegalArgumentException("XMC protocolVersion must be an unsigned integer.")
            require(version in 0L..4294967295L) { "XMC protocolVersion is outside uint32." }
        }
        for (key in setOf("datachannel", "paddingchannel")) {
            val value = field(s, key)
            require(value == null || value is String) { "XMC channel IDs must be strings." }
        }

        val paddingsValue = field(s, "paddings")
        if (paddingsValue != null) {
            val paddings = paddingsValue as? JSONArray
                ?: throw IllegalArgumentException("XMC paddings must be an array.")
            require(noPadding != true || paddings.length() == 0) {
                "XMC noPadding and non-empty paddings are mutually exclusive."
            }
            require(paddings.length() <= 64) { "XMC has too many padding turns." }
            for (index in 0 until paddings.length()) {
                val turn = paddings.opt(index) as? JSONObject
                    ?: throw IllegalArgumentException("XMC padding turn must be an object.")
                for (key in turn.keys()) require(normalize(key) in setOf("length", "direction", "delay")) {
                    "Unsupported XMC padding turn field."
                }
                val length = parseIntRange(field(turn, "length"), "XMC padding length")
                require(length.first >= 1L && length.second <= 1048576L) {
                    "XMC padding length is outside the supported bounds."
                }
                val delayValue = field(turn, "delay")
                if (delayValue != null) {
                    val delay = parseIntRange(delayValue, "XMC padding delay", defaultZero = true)
                    require(delay.first >= 0L && delay.second <= 86400000L) {
                        "XMC padding delay is outside the supported bounds."
                    }
                }
                val direction = field(turn, "direction") as? String
                require(direction in setOf("c2s", "client-to-server", "s2c", "server-to-client")) {
                    "XMC padding direction is invalid."
                }
            }
        }

        val profilesValue = field(s, "profiles")
        val profiles = profilesValue as? JSONArray
        require(profilesValue == null || profiles != null) { "XMC profiles must be an array." }
        if (profiles != null) for (index in 0 until profiles.length()) {
            val profile = profiles.opt(index) as? JSONObject
                ?: throw IllegalArgumentException("XMC profile must be an object.")
            for (key in profile.keys()) require(normalize(key) in
                setOf("username", "uuid", "texturesvalue", "texturessignature")) {
                "Unsupported XMC profile field."
            }
            val username = field(profile, "username") as? String
                ?: throw IllegalArgumentException("XMC profile username is required.")
            require(Regex("^[A-Za-z0-9_]{3,16}$").matches(username)) {
                "XMC profile username is invalid."
            }
            val uuid = field(profile, "uuid") as? String
                ?: throw IllegalArgumentException("XMC profile UUID is required.")
            require(Regex("(?i)^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$").matches(uuid)) {
                "XMC profile UUID is invalid."
            }
            require((field(profile, "texturesvalue") as? String)?.isNotEmpty() == true &&
                (field(profile, "texturessignature") as? String)?.isNotEmpty() == true) {
                "XMC profile texture value and signature are required."
            }
        }

        val yggdrasilValue = field(s, "yggdrasil")
        if (yggdrasilValue != null) {
            val yggdrasil = yggdrasilValue as? JSONObject
                ?: throw IllegalArgumentException("XMC yggdrasil must be an object.")
            for (key in yggdrasil.keys()) require(normalize(key) in
                setOf("api", "username", "password", "player", "allow")) {
                "Unsupported XMC Yggdrasil field."
            }
            val api = field(yggdrasil, "api") as? String
                ?: throw IllegalArgumentException("XMC Yggdrasil API is required.")
            val uri = runCatching { java.net.URI(api) }.getOrNull()
                ?: throw IllegalArgumentException("XMC Yggdrasil API URL is invalid.")
            require(uri.scheme in setOf("http", "https") && !uri.host.isNullOrBlank() &&
                uri.rawQuery.isNullOrEmpty() && uri.rawFragment.isNullOrEmpty()) {
                "XMC Yggdrasil API must be an HTTP(S) root without query or fragment."
            }
            val user = field(yggdrasil, "username")
            val secret = field(yggdrasil, "password")
            require((user == null || user is String) && (secret == null || secret is String) &&
                ((user as? String).orEmpty().isEmpty() == (secret as? String).orEmpty().isEmpty())) {
                "XMC Yggdrasil username and password must be strings set together."
            }
            val player = field(yggdrasil, "player")
            require(player == null || (player is String && (player.isEmpty() ||
                Regex("^[A-Za-z0-9_]{3,16}$").matches(player)))) {
                "XMC Yggdrasil player name is invalid."
            }
            val allowValue = field(yggdrasil, "allow")
            if (allowValue != null) {
                val allow = allowValue as? JSONArray
                    ?: throw IllegalArgumentException("XMC Yggdrasil allow must be an array.")
                for (index in 0 until allow.length()) {
                    val entry = allow.opt(index) as? JSONObject
                        ?: throw IllegalArgumentException("XMC Yggdrasil allow entry must be an object.")
                    for (key in entry.keys()) require(normalize(key) in setOf("uuid", "name")) {
                        "Unsupported XMC Yggdrasil allow field."
                    }
                    val uuid = field(entry, "uuid") as? String
                        ?: throw IllegalArgumentException("XMC Yggdrasil allow UUID is required.")
                    require(Regex("(?i)^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$").matches(uuid)) {
                        "XMC Yggdrasil allow UUID is invalid."
                    }
                    require(field(entry, "name") == null || field(entry, "name") is String)
                }
            }
        } else {
            require((password as? String)?.isNotEmpty() == true) {
                "XMC legacy mode requires a non-empty password."
            }
            require((password as String).toByteArray(Charsets.UTF_8).size <= 113) {
                "XMC legacy password exceeds the pinned limit."
            }
            require(profiles != null && profiles.length() > 0) {
                "XMC legacy mode requires at least one profile."
            }
        }
    }

    private fun validateTurn(s: JSONObject) {
        val allowed = setOf("servers", "timeout", "lifetime", "idle", "nochannelbind")
        for (k in s.keys()) require(normalize(k) in allowed)
        for (k in setOf("timeout", "lifetime", "idle")) {
            val v = field(s, k) ?: continue
            exactLong(v) ?: throw IllegalArgumentException("TURN duration must be an integer.")
        }
        val bind = field(s, "nochannelbind")
        require(bind == null || bind is Boolean)
        val v = field(s, "servers") ?: throw IllegalArgumentException("TURN servers are required.")
        val a = v as? JSONArray ?: throw IllegalArgumentException("TURN servers must be an array.")
        require(a.length() > 0)
        for (i in 0 until a.length()) {
            val server = a.opt(i) as? JSONObject ?: throw IllegalArgumentException("TURN server must be an object.")
            for (k in server.keys()) require(normalize(k) in setOf("server", "username", "password"))
            for (k in setOf("server", "username", "password")) {
                require((field(server, k) as? String)?.isNotEmpty() == true)
            }
        }
    }

    private fun validateFragment(settings: JSONObject) {
        val allowed = setOf("packets", "length", "delay", "lengths", "delays", "maxsplit")
        for (key in settings.keys()) require(normalize(key) in allowed) {
            "Unsupported Xray Fragment setting."
        }
        val packets = field(settings, "packets")
        if (packets != null) {
            require(packets is String) { "Xray Fragment packets must be a string." }
            if (packets.isNotEmpty() && !packets.equals("tlshello", ignoreCase = true)) {
                require(parseIntRange(packets, "Fragment packets").first != 0L) {
                    "Xray Fragment packet range cannot start at zero."
                }
            }
        }
        val lengthsField = field(settings, "lengths")
        require(lengthsField == null || lengthsField is JSONArray) { "Xray Fragment lengths must be an array." }
        val lengthsValue = lengthsField as? JSONArray
        val lengthRanges = if (lengthsValue != null && lengthsValue.length() > 0) {
            (0 until lengthsValue.length()).map { parseIntRange(lengthsValue.opt(it), "Fragment lengths") }
        } else listOf(parseIntRange(field(settings, "length"), "Fragment length", defaultZero = true))
        require(lengthRanges.last().first != 0L) { "Xray Fragment last length minimum cannot be zero." }

        val delaysField = field(settings, "delays")
        require(delaysField == null || delaysField is JSONArray) { "Xray Fragment delays must be an array." }
        val delaysValue = delaysField as? JSONArray
        if (delaysValue != null && delaysValue.length() > 0) {
            for (index in 0 until delaysValue.length()) parseIntRange(delaysValue.opt(index), "Fragment delays")
        } else parseIntRange(field(settings, "delay"), "Fragment delay", defaultZero = true)
        // The pinned Xray builder accepts signed Int32Range values for delays and maxSplit.
        parseIntRange(field(settings, "maxsplit"), "Fragment maxSplit", defaultZero = true)
    }

    private fun validateNoise(settings: JSONObject) {
        val allowed = setOf("reset", "noise", "script")
        for (key in settings.keys()) require(normalize(key) in allowed) {
            "Unsupported Xray Noise setting."
        }
        parseIntRange(field(settings, "reset"), "Noise reset", defaultZero = true)
        val script = field(settings, "script")
        require(script == null || script is String) { "Xray Noise script must be a string." }
        val noiseValue = field(settings, "noise")
        val items = noiseValue as? JSONArray
        require(noiseValue == null || items != null) { "Xray Noise noise must be an array." }
        if (script is String && script.isNotEmpty()) require(items == null || items.length() == 0) {
            "Xray Noise script and noise items cannot be used together."
        }
        if (items != null) for (index in 0 until items.length()) {
            val item = items.opt(index) as? JSONObject
                ?: throw IllegalArgumentException("Xray Noise item must be an object.")
            val itemFields = setOf("rand", "randrange", "type", "packet", "delay")
            for (key in item.keys()) require(normalize(key) in itemFields) {
                "Unsupported Xray Noise item field."
            }
            val rand = parseIntRange(field(item, "rand"), "Noise rand", defaultZero = true)
            parseIntRange(field(item, "delay"), "Noise delay", defaultZero = true)
            val typeValue = field(item, "type")
            require(typeValue == null || typeValue is String) { "Xray Noise type must be a string." }
            val type = (typeValue as? String).orEmpty()
            require(type in setOf("", "array", "str", "hex", "base64", "exp")) {
                "Xray Noise packet encoding is unsupported."
            }
            if (type != "exp") {
                val randRangeValue = field(item, "randrange")
                if (randRangeValue != null) {
                    val randRange = parseIntRange(randRangeValue, "Noise randRange")
                    require(randRange.first >= 0L && randRange.second <= 255L) {
                        "Xray Noise randRange must be within 0..255."
                    }
                }
            }
            val packet = field(item, "packet")
            if (type == "exp") require(packet is String) {
                "Xray Noise exp packet must be a string."
            }
            if (packet != null) {
                when (type) {
                    "str" -> require(packet is String) { "Xray Noise string packet must be a string." }
                    "hex" -> require(packet is String && packet.length % 2 == 0 && packet.all { it in "0123456789abcdefABCDEF" }) {
                        "Xray Noise hex packet must contain an even number of hexadecimal digits."
                    }
                    "base64" -> require(packet is String && isValidBase64(packet)) {
                        "Xray Noise base64 packet is invalid."
                    }
                    "exp" -> require(packet is String) { "Xray Noise exp packet must be a string." }
                    "array", "" -> {
                        if (packet is JSONArray) validateNoiseByteArray(packet)
                        else require(packet is String && isValidBase64(packet)) {
                            "Xray Noise packet must be a valid byte array or base64 string."
                        }
                    }
                }
                require(rand.second <= 0L) { "Xray Noise packet and positive rand cannot be combined." }
            }
            if (type != "exp") {
                val randRangeValue = field(item, "randrange")
                if (randRangeValue != null) {
                    val randRange = parseIntRange(randRangeValue, "Noise randRange")
                    require(randRange.first >= 0L && randRange.second <= 255L) {
                        "Xray Noise randRange must be within 0..255."
                    }
                }
            }
        }
    }

    private fun parseIntRange(value: Any?, label: String, defaultZero: Boolean = false): Pair<Long, Long> {
        if (value == null && defaultZero) return 0L to 0L
        val raw = when (value) {
            is Number -> exactLong(value)?.toString()
            is String -> value
            else -> null
        } ?: throw IllegalArgumentException("Xray $label must be an integer or range string.")
        if (raw.isEmpty()) return 0L to 0L
        val match = RANGE_PATTERN.matchEntire(raw)
            ?: throw IllegalArgumentException("Xray $label range is invalid.")
        val left = match.groupValues[1].toLongOrNull()
            ?: throw IllegalArgumentException("Xray $label range is out of bounds.")
        val right = match.groupValues[2].takeIf { it.isNotEmpty() }?.toLongOrNull() ?: left
        require(left in INT32_RANGE && right in INT32_RANGE) { "Xray $label range is out of bounds." }
        return minOf(left, right) to maxOf(left, right)
    }

    private fun parseBandwidthBytesPerSecond(value: Any, label: String): BigDecimal {
        require(value is String) { "Xray QUIC $label must be a rate string." }
        if (value.isBlank()) return BigDecimal.ZERO
        val match = BANDWIDTH_PATTERN.matchEntire(value.trim())
            ?: throw IllegalArgumentException("Xray QUIC $label rate string is invalid.")
        val magnitude = match.groupValues[1].toBigDecimalOrNull()
            ?: throw IllegalArgumentException("Xray QUIC $label rate string is invalid.")
        val unit = match.groupValues[2].lowercase(Locale.ROOT)
        val multiplier = when (unit) {
            "", "b", "bps" -> BigDecimal.ONE
            "k", "kb", "kbps" -> BigDecimal("1024")
            "m", "mb", "mbps" -> BigDecimal("1048576")
            "g", "gb", "gbps" -> BigDecimal("1073741824")
            "t", "tb", "tbps" -> BigDecimal("1099511627776")
            else -> throw IllegalArgumentException("Xray QUIC $label rate unit is unsupported.")
        }
        val rawBitsPerSecond = magnitude.multiply(multiplier)
        require(rawBitsPerSecond <= MAX_UINT64) { "Xray QUIC $label rate is out of range." }
        return rawBitsPerSecond.divide(BigDecimal("8"), 0, java.math.RoundingMode.DOWN)
    }

    private fun validateTransportConstraints(stream: JSONObject, finalMask: JSONObject) {
        val network = (field(stream, "method") ?: field(stream, "network")) as? String ?: "raw"
        val quic = field(finalMask, "quicparams") as? JSONObject ?: return
        val congestion = (field(quic, "congestion") as? String)?.lowercase(Locale.ROOT)
        require(!((network.equals("xhttp", ignoreCase = true) || network.equals("splithttp", ignoreCase = true)) && congestion == "brutal")) {
            "Xray XHTTP does not accept QUIC brutal congestion; use force-brutal, bbr or reno."
        }
    }

    private fun validateNoiseByteArray(value: JSONArray) {
        for (index in 0 until value.length()) {
            val byte = exactLong(value.opt(index))
                ?: throw IllegalArgumentException("Xray Noise byte array entries must be integers.")
            require(byte in 0L..255L) { "Xray Noise byte array entries must be within 0..255." }
        }
    }

    private fun isValidBase64(value: String): Boolean {
        val normalized = value.replace("\r", "").replace("\n", "")
        return normalized.length % 4 == 0 &&
            runCatching { Base64.getDecoder().decode(normalized) }.isSuccess
    }

    private fun validateUdpHop(settings: JSONObject) {
        val allowed = setOf("mode", "interval", "remoteips", "remoteports")
        for (key in settings.keys()) require(normalize(key) in allowed) {
            "Unsupported Xray UDPHop setting."
        }
        val mode = field(settings, "mode") as? String
            ?: throw IllegalArgumentException("Xray UDPHop mode is required.")
        val modes = mode.split(",")
        require(modes.isNotEmpty() && modes.all {
            it.lowercase(Locale.ROOT) in setOf("intervallocal", "intervalremote", "perconnremote")
        }) { "Xray UDPHop mode is invalid." }
        val interval = parseIntRange(field(settings, "interval"), "UDPHop interval", defaultZero = true)
        require((interval.first == 0L && interval.second == 0L) || interval.first >= 5L) {
            "Xray UDPHop interval must be zero/default or at least 5 seconds."
        }
        val remoteIpsValue = field(settings, "remoteips")
        if (remoteIpsValue != null) {
            val remoteIps = remoteIpsValue as? JSONArray
                ?: throw IllegalArgumentException("Xray UDPHop remoteIPs must be an array.")
            for (index in 0 until remoteIps.length()) {
                require(remoteIps.opt(index) is String) { "Xray UDPHop remoteIPs entries must be strings." }
            }
        }
        val remotePorts = field(settings, "remoteports")
        if (remotePorts != null) validateUdpHopPorts(remotePorts)
    }

    private fun validateUdpHopPorts(value: Any?) {
        val ranges = when (value) {
            is Number -> {
                val port = exactLong(value) ?: throw IllegalArgumentException("Xray UDPHop remotePort is invalid.")
                listOf(port to port)
            }
            is String -> value.split(',').map { part ->
                val trimmed = part.trim()
                require(trimmed.isNotEmpty()) { "Xray QUIC udpHop ports contain an empty range." }
                val pieces = trimmed.split('-')
                require(pieces.size in 1..2) { "Xray UDPHop remotePort range is invalid." }
                val from = pieces[0].toLongOrNull()
                    ?: throw IllegalArgumentException("Xray QUIC udpHop port range is invalid.")
                val to = pieces.getOrNull(1)?.toLongOrNull() ?: from
                from to to
            }
            else -> throw IllegalArgumentException("Xray UDPHop remotePorts requires a port or port-range string.")
        }
        require(ranges.all { it.first in 0L..65535L && it.second in it.first..65535L }) {
            "Xray UDPHop remotePorts must be valid ordered ranges within 0..65535."
        }
    }

    private fun optionalLong(value: JSONObject, key: String): Long? =
        field(value, key)?.let { exactLong(it) ?: throw IllegalArgumentException("Xray QUIC $key must be an integer.") }

    private fun exactLong(value: Any): Long? = when (value) {
        is Byte -> value.toLong()
        is Short -> value.toLong()
        is Int -> value.toLong()
        is Long -> value
        else -> null
    }

    private fun field(value: JSONObject, name: String): Any? {
        val matches = value.keys().asSequence().filter { normalize(it) == normalize(name) }.toList()
        require(matches.size <= 1) { "Conflicting Xray FinalMask field aliases." }
        return matches.singleOrNull()?.let(value::opt)?.takeUnless { it === JSONObject.NULL }
    }

    private fun normalize(value: String): String =
        value.replace('ſ', 's').replace('K', 'k').lowercase(Locale.ROOT)

    private val TSUDOKU_UUID_PATTERN = Regex("""(?i)^(?:[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}|[0-9a-f]{32}|\\{[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\}|urn:uuid:[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})$""")
    private val RANGE_PATTERN = Regex("""^(-?\d+)(?:-(-?\d+))?$""")
    private val BANDWIDTH_PATTERN = Regex("""^([0-9]+(?:\.[0-9]*)?|\.[0-9]+)\s*(b|bps|k|kb|kbps|m|mb|mbps|g|gb|gbps|t|tb|tbps)?$""", RegexOption.IGNORE_CASE)
    private val INT32_RANGE = Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()
    private val MAX_UINT64 = BigDecimal("18446744073709551615")
    private val MIN_BRUTAL_BYTES_PER_SECOND = BigDecimal("65536")
    private const val MIN_QUIC_WINDOW = 16_384L
}
