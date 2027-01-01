package com.nexo.nativeapp

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nexo.nativeapp.migration.ConfigDraft
import com.nexo.nativeapp.migration.ConfigProtocol
import com.nexo.nativeapp.ui.components.CheckRow
import com.nexo.nativeapp.ui.components.DialogDismiss
import com.nexo.nativeapp.ui.components.GlassCard
import com.nexo.nativeapp.ui.components.InsetDivider
import com.nexo.nativeapp.nativeengine.NativeFinalMaskEditor
import com.nexo.nativeapp.ui.components.LabeledField
import com.nexo.nativeapp.ui.components.NexoDialog
import com.nexo.nativeapp.ui.components.SectionCaption
import com.nexo.nativeapp.ui.components.SwitchRow

private val NETWORKS = listOf("tcp", "ws", "grpc", "httpupgrade", "xhttp", "kcp")
private val FINGERPRINTS = listOf("", "chrome", "firefox", "safari", "ios", "android", "edge", "random", "randomized")
private val ALPN = listOf("", "h2", "http/1.1", "h2,http/1.1", "h3")
private val VMESS_SECURITY = listOf("auto", "aes-128-gcm", "chacha20-poly1305", "none", "zero")
private val SS_METHODS = listOf(
    "aes-128-gcm", "aes-256-gcm", "chacha20-ietf-poly1305", "xchacha20-ietf-poly1305",
    "2022-blake3-aes-128-gcm", "2022-blake3-aes-256-gcm", "2022-blake3-chacha20-poly1305", "none",
)

/** Every field of a config, grouped by what it controls; only the fields that apply are shown. */
@Composable
internal fun ConfigForm(draft: ConfigDraft, enabled: Boolean, onChange: (ConfigDraft) -> Unit) {
    val protocol = draft.protocol
    val streamed = protocol in setOf(
        ConfigProtocol.VLESS, ConfigProtocol.VMESS, ConfigProtocol.TROJAN, ConfigProtocol.SHADOWSOCKS,
    )
    var secretVisible by remember { mutableStateOf(false) }
    var quicExpanded by remember(protocol) { mutableStateOf(false) }
    var advancedExpanded by remember(protocol) { mutableStateOf(false) }
    var multiplexExpanded by remember(protocol) { mutableStateOf(false) }

    @Composable
    fun field(label: String, key: String, keyboard: KeyboardType = KeyboardType.Uri, limit: Int = 2048) {
        InsetDivider(16.dp)
        LabeledField(label, draft.param(key), { onChange(draft.with(key, it.take(limit))) }, enabled = enabled, keyboardType = keyboard)
    }

    @Composable
    fun choice(label: String, key: String, options: List<String>, default: String = "") {
        InsetDivider(16.dp)
        PickerRow(label, draft.param(key).ifEmpty { default }, options, enabled) {
            onChange(draft.with(key, if (it == default) "" else it))
        }
    }

    @Composable
    fun secret(label: String) {
        InsetDivider(16.dp)
        LabeledField(
            label,
            draft.secret,
            { onChange(draft.copy(secret = it.take(1024))) },
            enabled = enabled,
            masked = !secretVisible,
            trailing = { TextButton(onClick = { secretVisible = !secretVisible }) { Text(if (secretVisible) "Hide" else "Show") } },
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionCaption("Server")
        GlassCard {
            PickerRow(
                "Protocol", protocol.label, ConfigProtocol.values().map { it.label }, enabled,
            ) { label -> onChange(draft.switchTo(ConfigProtocol.values().first { it.label == label })) }
            InsetDivider(16.dp)
            LabeledField("Name", draft.name, { onChange(draft.copy(name = it.take(120))) }, enabled = enabled)
            InsetDivider(16.dp)
            LabeledField("Address", draft.address, { onChange(draft.copy(address = it.take(253))) }, enabled = enabled, keyboardType = KeyboardType.Uri)
            InsetDivider(16.dp)
            LabeledField("Port", draft.port, { onChange(draft.copy(port = it.filter(Char::isDigit).take(5))) }, enabled = enabled, keyboardType = KeyboardType.Number)
        }

        SectionCaption("Account")
        GlassCard {
            when (protocol) {
                ConfigProtocol.VLESS -> {
                    secret("User ID")
                    choice("Flow", "flow", listOf("", "xtls-rprx-vision", "xtls-rprx-vision-udp443"))
                    field("Encryption (blank for none)", "encryption", limit = 8192)
                }
                ConfigProtocol.VMESS -> {
                    secret("User ID")
                    choice("Encryption", "encryption", VMESS_SECURITY, default = "auto")
                }
                ConfigProtocol.TROJAN -> secret("Password")
                ConfigProtocol.SHADOWSOCKS -> {
                    secret("Password")
                    InsetDivider(16.dp)
                    PickerRow("Method", draft.param("method").ifEmpty { ConfigDraft.DEFAULT_METHOD }, SS_METHODS, enabled) {
                        onChange(draft.with("method", it))
                    }
                }
                ConfigProtocol.HYSTERIA2 -> {
                    secret("Password")
                    choice("Obfuscation", "obfs", listOf("", "salamander"))
                    if (draft.param("obfs").isNotEmpty()) field("Obfuscation password", "obfs-password", KeyboardType.Password, 1024)
                    field("Port hopping, e.g. 20000-30000", "mport")
                    field("Port hopping interval (seconds)", "hop-interval", KeyboardType.Number, 4)
                    field("Upload bandwidth (Mbps)", "upmbps", KeyboardType.Number, 6)
                    field("Download bandwidth (Mbps)", "downmbps", KeyboardType.Number, 6)
                }
                ConfigProtocol.WIREGUARD -> {
                    secret("Private key")
                    field("Peer public key", "publickey")
                    field("Pre-shared key (optional)", "presharedkey", KeyboardType.Password)
                    field("Local addresses, e.g. 10.0.0.2/32", "address")
                    field("Allowed IPs, e.g. 0.0.0.0/0, ::/0", "allowedips")
                    field("Reserved, e.g. 1,2,3", "reserved")
                    field("MTU", "mtu", KeyboardType.Number, 5)
                    field("Keep-alive seconds", "keepalive", KeyboardType.Number, 5)
                }
                ConfigProtocol.SOCKS, ConfigProtocol.HTTP -> {
                    LabeledField("User name (optional)", draft.user, { onChange(draft.copy(user = it.take(255))) }, enabled = enabled)
                    secret("Password (optional)")
                    if (protocol == ConfigProtocol.HTTP) {
                        InsetDivider(16.dp)
                        SwitchRow("TLS (HTTPS proxy)", draft.secure, { onChange(draft.copy(secure = it)) }, enabled = enabled)
                    }
                }
            }
        }

        if (streamed) {
            val network = draft.param("type").ifEmpty { "tcp" }
            SectionCaption("Transport")
            GlassCard {
                PickerRow("Network", network, NETWORKS, enabled) { onChange(draft.with("type", it)) }
                when (network) {
                    "tcp" -> {
                        choice("Header type", "headertype", listOf("none", "http"), default = "none")
                        if (draft.param("headertype") == "http") {
                            field("HTTP host", "host")
                            field("Path", "path", limit = 4096)
                        }
                    }
                    "ws", "httpupgrade" -> {
                        field("Host", "host")
                        field("Path", "path", limit = 4096)
                    }
                    "grpc" -> {
                        field("Service name", "servicename")
                        choice("Mode", "mode", listOf("gun", "multi"), default = "gun")
                        field("Authority", "authority")
                    }
                    "xhttp" -> {
                        field("Host", "host")
                        field("Path", "path", limit = 4096)
                        choice("Mode", "mode", listOf("auto", "packet-up", "stream-up", "stream-one"), default = "auto")
                        field("Extra (JSON)", "extra", limit = 8192)
                    }
                    "kcp" -> {
                        choice("Header type", "headertype", listOf("none", "srtp", "utp", "wechat-video", "dtls", "wireguard", "dns"), default = "none")
                        field("Seed", "seed", KeyboardType.Password)
                        field("MTU", "mtu", KeyboardType.Number, 10)
                        field("TTI", "tti", KeyboardType.Number, 4)
                    }
                }
            }

            val security = draft.param("security").ifEmpty { "none" }
            SectionCaption("Security")
            GlassCard {
                PickerRow("TLS", security, listOf("none", "tls", "reality"), enabled) { onChange(draft.with("security", it)) }
                if (security != "none") {
                    field("SNI", "sni", limit = 253)
                    choice("Fingerprint", "fp", FINGERPRINTS)
                }
                if (security == "tls") {
                    choice("ALPN", "alpn", ALPN)
                    field("Pinned certificate SHA-256", "pcs")
                    field("ECH config list", "ech", limit = 8192)
                }
                if (security == "reality") {
                    field("Public key", "pbk")
                    field("Short ID", "sid", limit = 16)
                    field("SpiderX", "spx")
                    field("Post-quantum verification (ML-DSA-65)", "pqv", KeyboardType.Text, 8192)
                }
            }
        }

        if (protocol == ConfigProtocol.HYSTERIA2) {
            val congestion = draft.param("nexo-quic-congestion")
            ExpandableSectionCaption(
                title = if (congestion.isNotBlank()) "QUIC · $congestion" else "QUIC",
                expanded = quicExpanded,
                onClick = { quicExpanded = !quicExpanded },
            )
            if (quicExpanded) GlassCard {
                PickerRow(
                    "Congestion control",
                    congestion,
                    listOf("", "reno", "bbr", "brutal", "force-brutal"),
                    enabled,
                ) { selected ->
                    onChange(draft.with("nexo-quic-congestion", selected))
                }
                val bbrProfile = draft.param("nexo-quic-bbr-profile")
                if (congestion == "bbr" || bbrProfile.isNotEmpty()) {
                    choice(
                        "BBR profile",
                        "nexo-quic-bbr-profile",
                        listOf("", "conservative", "standard", "aggressive"),
                    )
                }
                if (congestion != "bbr" && bbrProfile.isNotEmpty()) {
                    Text(
                        "The saved BBR profile requires BBR congestion. It is retained until you clear it or select BBR.",
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    TextButton(onClick = { onChange(draft.with("nexo-quic-bbr-profile", "")) }) {
                        Text("Clear BBR profile")
                    }
                }
                if (congestion in setOf("reno", "bbr") &&
                    (draft.param("upmbps").toIntOrNull()?.let { it > 0 } == true ||
                        draft.param("downmbps").toIntOrNull()?.let { it > 0 } == true)
                ) {
                    Text(
                        "Reno and BBR cannot be combined with Brutal bandwidth limits. Clear the upload/download limits to continue.",
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Text(
                    "These Nexo profile options map to Xray FinalMask quicParams. Standard Hysteria2 share links do not define these fields.",
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (protocol == ConfigProtocol.HYSTERIA2) {
            SectionCaption("Security")
            GlassCard {
                LabeledField("SNI", draft.param("sni"), { onChange(draft.with("sni", it.take(253))) }, enabled = enabled, keyboardType = KeyboardType.Uri)
                choice("ALPN", "alpn", listOf("", "h3"))
                field("Pinned certificate SHA-256", "pcs")
            }
        }

        if (streamed) {
            val mask = draft.param("fm")
            val finalMaskValid = NativeFinalMaskEditor.isValid(mask)
            val fragmentEnabled = NativeFinalMaskEditor.hasTcpFragment(mask)
            ExpandableSectionCaption(
                title = when {
                    !finalMaskValid -> "Advanced · Needs attention"
                    fragmentEnabled -> "Advanced · Fragment on"
                    else -> "Advanced"
                },
                expanded = advancedExpanded,
                onClick = { advancedExpanded = !advancedExpanded },
            )
            if (advancedExpanded) GlassCard {
                SwitchRow(
                    "Fragment",
                    fragmentEnabled,
                    { checked ->
                        onChange(draft.with("fm", NativeFinalMaskEditor.setFragmentEnabled(mask, checked)))
                    },
                    enabled = enabled && finalMaskValid,
                    supporting = "Splits TLS handshake packets. Other TCP/UDP masks and QUIC settings are preserved.",
                )
                if (fragmentEnabled && finalMaskValid) {
                    LabeledField(
                        "Fragment packets",
                        NativeFinalMaskEditor.fragmentField(mask, "packets").orEmpty(),
                        { value -> onChange(draft.with("fm", NativeFinalMaskEditor.updateFragmentField(mask, "packets", value))) },
                        enabled = enabled,
                    )
                    LabeledField(
                        "Fragment length range",
                        NativeFinalMaskEditor.fragmentField(mask, "length").orEmpty(),
                        { value -> onChange(draft.with("fm", NativeFinalMaskEditor.updateFragmentField(mask, "length", value))) },
                        enabled = enabled,
                    )
                    LabeledField(
                        "Fragment delay range",
                        NativeFinalMaskEditor.fragmentField(mask, "delay").orEmpty(),
                        { value -> onChange(draft.with("fm", NativeFinalMaskEditor.updateFragmentField(mask, "delay", value))) },
                        enabled = enabled,
                    )
                    LabeledField(
                        "Fragment max split",
                        NativeFinalMaskEditor.fragmentField(mask, "maxsplit").orEmpty(),
                        { value -> onChange(draft.with("fm", NativeFinalMaskEditor.updateFragmentField(mask, "maxsplit", value))) },
                        enabled = enabled,
                    )
                }
                if (!finalMaskValid) {
                    Text(
                        "FinalMask JSON is malformed. Correct it below before editing typed Fragment settings.",
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                field("Advanced FinalMask JSON", "fm", limit = 8192)
            }
        }

        if (protocol == ConfigProtocol.VLESS || protocol == ConfigProtocol.VMESS) {
            val muxEnabled = draft.param("nexo-mux-enabled") == "true"
            ExpandableSectionCaption(
                title = if (muxEnabled) "Multiplex & XUDP · Enabled" else "Multiplex & XUDP",
                expanded = multiplexExpanded,
                onClick = { multiplexExpanded = !multiplexExpanded },
            )
            if (multiplexExpanded) GlassCard {
                SwitchRow(
                    "Enable Multiplex",
                    muxEnabled,
                    { checked ->
                        val next = if (checked) {
                            draft.with("nexo-mux-enabled", "true")
                                .with("nexo-mux-max-inner-conns", "4")
                                .with("nexo-mux-xudp-max-inner-conns", "8")
                                .with("nexo-mux-max-reuse-times", "0")
                                .with("nexo-mux-xudp-max-reuse-times", "0")
                                .with("nexo-mux-udp443", "reject")
                        } else {
                            draft.copy(params = draft.params.filterKeys { !it.startsWith("nexo-mux-") })
                        }
                        onChange(next)
                    },
                    enabled = enabled,
                    supporting = "Connection pooling and XUDP for VLESS/VMess. Disabled by default.",
                )
                if (muxEnabled) {
                    field("Max inner connections", "nexo-mux-max-inner-conns", KeyboardType.Number, 5)
                    field("XUDP max inner connections", "nexo-mux-xudp-max-inner-conns", KeyboardType.Number, 5)
                    field("Max reuse times", "nexo-mux-max-reuse-times", KeyboardType.Number, 10)
                    field("XUDP max reuse times", "nexo-mux-xudp-max-reuse-times", KeyboardType.Number, 10)
                    choice("XUDP UDP/443", "nexo-mux-udp443", listOf("reject", "allow", "skip"), "reject")
                    Text(
                        "These are Nexo profile settings translated to Xray's settings.multiplex schema. They are not third-party share-link parameters.",
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ExpandableSectionCaption(title: String, expanded: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .clickable(enabled = true, role = Role.Button, onClick = onClick)
            .padding(start = 6.dp, end = 6.dp)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            Modifier.weight(1f),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Icon(
            painterResource(R.drawable.ic_down),
            contentDescription = if (expanded) "Collapse $title" else "Expand $title",
            modifier = Modifier.size(16.dp).rotate(if (expanded) 180f else 0f),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** The current value; tapping it lists the choices in the app's dialog. */
@Composable
private fun PickerRow(label: String, value: String, options: List<String>, enabled: Boolean, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth()
            .clickable(enabled = enabled, role = Role.DropdownList) { open = true }
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value.ifEmpty { "Default" }, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        }
        Icon(painterResource(R.drawable.ic_down), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (open) {
        NexoDialog(
            onDismissRequest = { open = false },
            title = { Text(label) },
            text = {
                Column {
                    options.forEach { option ->
                        CheckRow(option.ifEmpty { "Default" }, null, option == value, onClick = {
                            open = false
                            onSelect(option)
                        })
                    }
                }
            },
            confirmButton = { DialogDismiss(onClick = { open = false }) { Text("Cancel") } },
        )
    }
}
