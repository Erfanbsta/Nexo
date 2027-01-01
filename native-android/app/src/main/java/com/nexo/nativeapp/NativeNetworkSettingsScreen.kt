package com.nexo.nativeapp

import com.nexo.nativeapp.ui.components.screenInsetsPadding
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import com.nexo.nativeapp.ui.components.NexoDialog
import com.nexo.nativeapp.ui.components.DialogConfirm
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.nexo.nativeapp.data.AppPreferencesRepository
import com.nexo.nativeapp.data.NativeNetworkPreferences
import com.nexo.nativeapp.domain.RoutingPreset
import com.nexo.nativeapp.nativeengine.NativeXrayDnsPolicy
import com.nexo.nativeapp.nativeengine.NativeXrayRoutingPolicy
import com.nexo.nativeapp.ui.components.BackHeader
import com.nexo.nativeapp.ui.components.CheckRow
import com.nexo.nativeapp.ui.components.GlassCard
import com.nexo.nativeapp.ui.components.InsetDivider
import com.nexo.nativeapp.ui.components.NavRow
import com.nexo.nativeapp.ui.components.NexoTextField
import com.nexo.nativeapp.ui.components.NexoMotion
import com.nexo.nativeapp.ui.components.LocalReduceMotion
import com.nexo.nativeapp.ui.components.SwitchRow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Everything one save writes; taken from storage so a tap never saves stale or half-typed values. */
private data class NetworkValues(
    val dnsMode: String?,
    val rules: String?,
    val endpoint: String?,
    val bootstrap: String?,
    val blocked: List<String>,
    val userAgent: String?,
)

/**
 * DNS, routing, split-tunnel and subscription preferences. Choices and switches save at once;
 * typed fields have their own Save button. All apply to the next Native session.
 */
@Composable
fun NativeNetworkSettingsScreen(
    preferences: AppPreferencesRepository,
    onBack: () -> Unit,
    section: String,
) {
    val dnsMode by preferences.migratedDnsMode.collectAsState(initial = null)
    val savedRules by preferences.migratedRoutingRules.collectAsState(initial = null)
    val customDns by preferences.migratedCustomDns.collectAsState(initial = "" to "")
    val networkPreferences by preferences.nativeNetworkPreferences.collectAsState(
        initial = NativeNetworkPreferences(null, null, null, null),
    )
    val blockedApps by preferences.blockedApplications.collectAsState(initial = emptyList())
    val perAppProxyEnabled by preferences.perAppProxyEnabled.collectAsState(initial = false)
    val bypassSelectedApps by preferences.bypassApplications.collectAsState(initial = true)
    val proxySettings by preferences.proxySettings.collectAsState(initial = false to 10808)
    var proxyPortDraft by remember { mutableStateOf<String?>(null) }
    val userAgent by preferences.migratedSubscriptionUserAgent.collectAsState(initial = null)
    val scope = rememberCoroutineScope()
    val reduceMotion = LocalReduceMotion.current

    // A null draft means "not edited": the field shows the stored value.
    var endpointDraft by remember { mutableStateOf<String?>(null) }
    var bootstrapDraft by remember { mutableStateOf<String?>(null) }
    var rulesDraft by remember { mutableStateOf<String?>(null) }
    var blockedDraft by remember { mutableStateOf<String?>(null) }
    var userAgentDraft by remember { mutableStateOf<String?>(null) }
    var customOpen by rememberSaveable { mutableStateOf(false) }
    var rulesOpen by rememberSaveable { mutableStateOf(false) }
    var appsOpen by rememberSaveable { mutableStateOf(section == "apps") }
    var userAgentOpen by rememberSaveable { mutableStateOf(section == "subscriptions") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val unreadable = networkPreferences.routingRulesUnreadable

    fun save(replacesRules: Boolean = false, onSaved: () -> Unit = {}, change: (NetworkValues) -> NetworkValues) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                withContext(Dispatchers.Default) {
                    val stored = preferences.nativeNetworkPreferences.first()
                    // Saving anything else would silently drop rules that cannot be decrypted.
                    require(replacesRules || !stored.routingRulesUnreadable) {
                        "Replace or clear the unreadable custom rules first."
                    }
                    val next = change(
                        NetworkValues(
                            dnsMode = stored.dnsMode,
                            rules = stored.routingRules,
                            endpoint = stored.customDnsEndpoint,
                            bootstrap = stored.customDnsBootstrap,
                            blocked = preferences.blockedApplications.first(),
                            userAgent = preferences.migratedSubscriptionUserAgent.first(),
                        ),
                    )
                    NativeXrayDnsPolicy.fromPreferences(
                        mode = next.dnsMode ?: "profile",
                        customEndpoint = next.endpoint.orEmpty(),
                        customBootstrap = next.bootstrap.orEmpty(),
                    )
                    NativeXrayRoutingPolicy.parse(next.rules.orEmpty())
                    preferences.saveNativeNetworkPreferences(
                        dnsMode = next.dnsMode?.trim()?.takeIf(String::isNotEmpty),
                        routingRules = next.rules?.takeIf(String::isNotBlank),
                        customDnsEndpoint = next.endpoint?.trim()?.takeIf(String::isNotEmpty),
                        customDnsBootstrap = next.bootstrap?.trim()?.takeIf(String::isNotEmpty),
                        blockedApplications = next.blocked,
                        subscriptionUserAgent = next.userAgent?.trim()?.takeIf(String::isNotEmpty),
                    )
                }
                onSaved()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = failure.message ?: "Could not save network settings."
            } finally {
                busy = false
            }
        }
    }

    val selectedDns = dnsMode?.takeIf { it in setOf("cloudflare", "google", "quad9", "custom") } ?: "profile"
    val endpoint = endpointDraft ?: customDns.first
    val bootstrap = bootstrapDraft ?: customDns.second
    val rules = rulesDraft ?: savedRules.orEmpty()
    val blocked = blockedDraft ?: blockedApps.joinToString("\n")
    val agent = userAgentDraft ?: userAgent.orEmpty()

    val splitTunnelling: @Composable () -> Unit = {
        GlassCard {
            NavRow(
                R.drawable.ic_apps,
                "Per-app VPN",
                blocked.lineSequence().count { it.isNotBlank() }.let { if (it == 1) "1 app" else "$it apps" },
                onClick = { appsOpen = !appsOpen },
            )
            AnimatedVisibility(
                visible = appsOpen && !proxySettings.first,
                enter = NexoMotion.revealEnter(reduceMotion),
                exit = NexoMotion.revealExit(reduceMotion),
            ) {
                SplitTunnellingEditor(
                    value = blocked,
                    onValueChange = { blockedDraft = it },
                    enabled = !busy,
                    perAppProxyEnabled = perAppProxyEnabled,
                    bypassSelectedApps = bypassSelectedApps,
                    onPerAppProxyEnabledChange = { enabled ->
                        scope.launch {
                            runCatching { preferences.savePerAppProxySettings(enabled, bypassSelectedApps) }
                                .onFailure { error = it.message ?: "Could not save per-app settings." }
                        }
                    },
                    onBypassSelectedAppsChange = { bypass ->
                        scope.launch {
                            runCatching { preferences.savePerAppProxySettings(perAppProxyEnabled, bypass) }
                                .onFailure { error = it.message ?: "Could not save per-app settings." }
                        }
                    },
                    onSave = {
                        val packages = blocked.lineSequence().map(String::trim).filter(String::isNotEmpty).toList()
                        save(onSaved = { blockedDraft = null }) { it.copy(blocked = packages) }
                    },
                )
            }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).screenInsetsPadding()
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BackHeader(
            onBack,
            when (section) {
                "routing" -> "Routing"
                "apps" -> "Per-app VPN"
                "subscriptions" -> "Subscriptions"
                else -> "DNS"
            },
        )
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        GlassCard {
            SwitchRow(
                "Proxy Only mode",
                checked = proxySettings.first,
                enabled = !busy,
                onCheckedChange = { enabled ->
                    scope.launch {
                        runCatching { preferences.setProxyOnlyMode(enabled) }
                            .onFailure { error = it.message ?: "Could not save connection mode." }
                    }
                },
            )
            Text(
                if (proxySettings.first)
                    "No VPN or TUN is created. Configure apps manually to use 127.0.0.1:${proxyPortDraft ?: proxySettings.second} as their SOCKS/HTTP proxy."
                else
                    "VPN mode routes device traffic through Android VPN. Per-app proxy selection is available in VPN mode.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (proxySettings.first) {
                val portText = proxyPortDraft ?: proxySettings.second.toString()
                NexoTextField(portText, { proxyPortDraft = it.filter(Char::isDigit).take(5) }, "Local proxy port")
                TextButton(
                    enabled = !busy && proxyPortDraft != null,
                    onClick = {
                        val port = proxyPortDraft?.toIntOrNull()
                        if (port == null || port !in 1024..65535) {
                            error = "Port must be between 1024 and 65535."
                        } else {
                            scope.launch {
                                runCatching {
                                    preferences.setLocalProxyPort(port)
                                    proxyPortDraft = null
                                }.onFailure { error = it.message ?: "Could not save proxy port." }
                            }
                        }
                    },
                ) { Text("Save proxy port") }
            }
        }
        if (unreadable) {
            Text(
                "Saved routing rules could not be decrypted. Open Routing → Custom rules and replace or clear them; connecting is blocked until then.",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        when (section) {
            "routing" -> {
                GlassCard {
                    RoutingPreset.entries.forEach { preset ->
                        SwitchRow(
                            preset.label,
                            checked = preset.isEnabled(savedRules),
                            enabled = !busy && !unreadable,
                            onCheckedChange = { enabled ->
                                rulesDraft = rulesDraft?.let { preset.apply(it, enabled) }
                                save { it.copy(rules = preset.apply(it.rules, enabled)) }
                            },
                        )
                        InsetDivider(16.dp)
                    }
                    NavRow(R.drawable.ic_route, "Custom rules", RoutingPreset.summary(savedRules), onClick = { rulesOpen = !rulesOpen })
                    AnimatedVisibility(
                visible = rulesOpen,
                enter = NexoMotion.revealEnter(reduceMotion),
                exit = NexoMotion.revealExit(reduceMotion),
            ) {
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "One rule per line, for example: domain:example.com => direct. Matchers: domain, ip, cidr, geoip, geosite. " +
                                "Actions: proxy, direct, block. Rules run before imported config rules.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            NexoTextField(rules, { rulesDraft = it.takeUtf8Bytes(64 * 1024) }, "Custom routing rules", minLines = 5, enabled = !busy)
                            TextButton(
                                enabled = !busy && (rulesDraft != null || unreadable),
                                onClick = {
                                    val text = rules
                                    save(replacesRules = true, onSaved = { rulesDraft = null }) { it.copy(rules = text) }
                                },
                            ) { Text(if (unreadable && rules.isBlank()) "Clear rules" else "Save rules") }
                        }
                    }
                }
            }
            "apps" -> if (proxySettings.first) {
                GlassCard {
                    Text(
                        "Per-app selection is available only in VPN mode. Proxy Only exposes a local listener that apps must configure manually.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else splitTunnelling()
            "subscriptions" -> GlassCard {
                NavRow(
                    R.drawable.ic_cloud,
                    "Subscription User-Agent",
                    if (userAgent.isNullOrBlank()) "Default" else "Custom",
                    onClick = { userAgentOpen = !userAgentOpen },
                )
                AnimatedVisibility(
                visible = userAgentOpen,
                enter = NexoMotion.revealEnter(reduceMotion),
                exit = NexoMotion.revealExit(reduceMotion),
            ) {
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        NexoTextField(agent, { userAgentDraft = it.take(512) }, "User-Agent", enabled = !busy)
                        TextButton(
                            enabled = !busy && !unreadable && userAgentDraft != null,
                            onClick = {
                                val text = agent
                                save(onSaved = { userAgentDraft = null }) { it.copy(userAgent = text) }
                            },
                        ) { Text("Save User-Agent") }
                    }
                }
            }
            else -> {
                GlassCard {
                    listOf(
                        Triple("profile", "Config default", null),
                        Triple("cloudflare", "Cloudflare", "1.1.1.1"),
                        Triple("google", "Google", "8.8.8.8"),
                        Triple("quad9", "Quad9", "9.9.9.9"),
                    ).forEach { (mode, label, address) ->
                        CheckRow(label, address, selected = selectedDns == mode, enabled = !busy && !unreadable) {
                            customOpen = false
                            save { it.copy(dnsMode = mode) }
                        }
                        InsetDivider(16.dp)
                    }
                    CheckRow(
                        "Custom DoH",
                        if (customDns.first.isBlank()) "Not set ›" else "Set ›",
                        selected = selectedDns == "custom",
                        enabled = !busy,
                    ) { customOpen = !customOpen }
                    AnimatedVisibility(
                visible = customOpen,
                enter = NexoMotion.revealEnter(reduceMotion),
                exit = NexoMotion.revealExit(reduceMotion),
            ) {
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "HTTPS resolver URL, plus a numeric IP that pins the resolver hostname before Xray starts.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            NexoTextField(endpoint, { endpointDraft = it.take(512) }, "Custom DNS endpoint", enabled = !busy)
                            NexoTextField(bootstrap, { bootstrapDraft = it.take(64) }, "DNS bootstrap IP", enabled = !busy)
                            TextButton(
                                enabled = !busy && !unreadable && endpoint.isNotBlank(),
                                onClick = {
                                    val url = endpoint
                                    val ip = bootstrap
                                    save(onSaved = { endpointDraft = null; bootstrapDraft = null; customOpen = false }) {
                                        it.copy(dnsMode = "custom", endpoint = url, bootstrap = ip)
                                    }
                                },
                            ) { Text("Use custom DoH") }
                        }
                    }
                }
            }
        }
        if (section != "subscriptions") {
            Text(
                "Changes apply on the next connection.",
                Modifier.padding(horizontal = 6.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Package list plus an installed-app picker. */
@Composable
private fun SplitTunnellingEditor(
    value: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean,
    perAppProxyEnabled: Boolean,
    bypassSelectedApps: Boolean,
    onPerAppProxyEnabledChange: (Boolean) -> Unit,
    onBypassSelectedAppsChange: (Boolean) -> Unit,
    onSave: () -> Unit,
) {
    val context = LocalContext.current
    val launchableApps by produceState(initialValue = emptyList<Pair<String, String>>(), key1 = context) {
        this.value = withContext(Dispatchers.IO) {
            runCatching {
                context.packageManager.queryIntentActivities(
                    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
                    0,
                ).mapNotNull { resolve ->
                    val packageName = resolve.activityInfo?.packageName ?: return@mapNotNull null
                    if (packageName == context.packageName) return@mapNotNull null
                    packageName to resolve.loadLabel(context.packageManager).toString()
                }.distinctBy { it.first }.sortedBy { it.second.lowercase() }
            }.getOrDefault(emptyList())
        }
    }
    var pickerOpen by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }

    if (pickerOpen) {
        val selected = value.lineSequence().map(String::trim).filter(String::isNotEmpty).toSet()
        val filteredApps = launchableApps.filter { (packageName, label) ->
            query.isBlank() || label.contains(query, ignoreCase = true) ||
                packageName.contains(query, ignoreCase = true)
        }
        val selectAllPackages = selected + filteredApps.map { it.first }
        val canSelectAll = filteredApps.any { it.first !in selected } && selectAllPackages.size <= 2048
        NexoDialog(
            onDismissRequest = { pickerOpen = false },
            title = { Text("Select installed apps") },
            text = {
                if (launchableApps.isEmpty()) {
                    Text("No launchable apps could be listed. You can still enter package names manually.")
                } else {
                    Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                        NexoTextField(query, { query = it.take(100) }, "Search apps")
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(
                                enabled = canSelectAll,
                                onClick = {
                                    onValueChange(selectAllPackages.toSortedSet().joinToString("\n"))
                                },
                            ) { Text("Select all") }
                            TextButton(
                                enabled = selected.isNotEmpty(),
                                onClick = { onValueChange("") },
                            ) { Text("Clear all") }
                        }
                        if (selectAllPackages.size > 2048 || selected.size >= 2048) {
                            Text("The app selection limit is 2048. Clear some selections to add more.", style = MaterialTheme.typography.bodySmall)
                        }
                        filteredApps.forEach { (packageName, label) ->
                            Row(
                                Modifier.fillMaxWidth()
                                    .toggleable(
                                        value = packageName in selected,
                                        role = Role.Checkbox,
                                        onValueChange = { checked ->
                                            onValueChange(updateExcludedPackageNames(value, packageName, checked))
                                        },
                                    )
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(checked = packageName in selected, onCheckedChange = null)
                                Column(Modifier.weight(1f).padding(start = 8.dp)) {
                                    Text(label, style = MaterialTheme.typography.bodyMedium)
                                    Text(packageName, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { DialogConfirm(onClick = { pickerOpen = false }) { Text("Done") } },
        )
    }

    Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SwitchRow(
            "Enable per-app proxy",
            checked = perAppProxyEnabled,
            enabled = enabled,
            onCheckedChange = onPerAppProxyEnabledChange,
        )
        AnimatedVisibility(
            visible = perAppProxyEnabled,
            enter = NexoMotion.revealEnter(LocalReduceMotion.current),
            exit = NexoMotion.revealExit(LocalReduceMotion.current),
        ) {
            SwitchRow(
                "Bypass mode",
                checked = bypassSelectedApps,
                enabled = enabled,
                onCheckedChange = onBypassSelectedAppsChange,
            )
        }
        Text(
            if (!perAppProxyEnabled) "All apps use the VPN. Enable per-app proxy to choose apps."
            else if (bypassSelectedApps) "Selected apps bypass the VPN; all other apps use the proxy."
            else "Only selected apps use the VPN; all other apps connect directly.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        NexoTextField(value, { onValueChange(it.takeUtf8Bytes(64 * 1024)) }, if (bypassSelectedApps) "Apps to bypass" else "Apps to proxy", minLines = 3, enabled = enabled)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(enabled = enabled, onClick = { query = ""; pickerOpen = true }) { Text("Choose installed apps") }
            TextButton(enabled = enabled, onClick = onSave) { Text("Save apps") }
        }
    }
}

/** Truncate by encoded byte size without cutting a UTF-16 surrogate pair. */
internal fun String.takeUtf8Bytes(maxBytes: Int): String {
    require(maxBytes >= 0)
    var index = 0
    var byteCount = 0
    while (index < length) {
        val codePoint = codePointAt(index)
        val charCount = Character.charCount(codePoint)
        val encodedBytes = when {
            codePoint <= 0x7F -> 1
            codePoint <= 0x7FF -> 2
            codePoint <= 0xFFFF -> 3
            else -> 4
        }
        if (byteCount + encodedBytes > maxBytes) break
        byteCount += encodedBytes
        index += charCount
    }
    return substring(0, index)
}


/** Add or remove one package from the editable split-tunnel selection. */
internal fun updateExcludedPackageNames(currentText: String, packageName: String, checked: Boolean, maxCount: Int = 2048): String {
    require(maxCount >= 0)
    val packages = currentText.lineSequence().map(String::trim).filter(String::isNotEmpty).toMutableSet()
    if (checked) {
        if (packageName !in packages && packages.size >= maxCount) return packages.sorted().joinToString("\n")
        packages.add(packageName)
    } else {
        packages.remove(packageName)
    }
    return packages.sorted().joinToString("\n")
}
