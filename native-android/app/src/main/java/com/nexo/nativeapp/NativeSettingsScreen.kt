package com.nexo.nativeapp

import com.nexo.nativeapp.ui.components.screenInsetsPadding
import com.nexo.nativeapp.ui.components.CheckRow
import com.nexo.nativeapp.domain.ServerSort
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.animation.AnimatedVisibility
import com.nexo.nativeapp.ui.components.NexoMotion
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nexo.nativeapp.nativeengine.NativeGeoDataUpdater
import com.nexo.nativeapp.data.AppPreferencesRepository
import com.nexo.nativeapp.data.ThemePreference
import com.nexo.nativeapp.data.NativeProxyPreferences
import com.nexo.nativeapp.domain.RoutingPreset
import com.nexo.nativeapp.ui.components.GlassCard
import com.nexo.nativeapp.ui.components.InsetDivider
import com.nexo.nativeapp.ui.components.NavRow
import com.nexo.nativeapp.ui.components.RowIcon
import com.nexo.nativeapp.ui.components.SectionCaption
import com.nexo.nativeapp.ui.components.SwitchRow
import com.nexo.nativeapp.ui.components.NexoTextField
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
internal fun NativeSettingsScreen(
    preferences: AppPreferencesRepository,
    geoDataUpdater: NativeGeoDataUpdater,
    onOpenNetworkSection: (String) -> Unit,
    onOpenLogs: () -> Unit,
    onOpenAbout: () -> Unit,
    forceReduceMotion: Boolean = false,
    onTabBarScrollingChanged: (Boolean) -> Unit = {},
) {
    val theme by preferences.theme.collectAsState(initial = ThemePreference.SYSTEM)
    val hapticsEnabled by preferences.hapticsEnabled.collectAsState(initial = true)
    val hapticContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val dnsMode by preferences.migratedDnsMode.collectAsState(initial = null)
    val routingRules by preferences.migratedRoutingRules.collectAsState(initial = null)
    val blockedApps by preferences.blockedApplications.collectAsState(initial = emptyList())
    val reduceMotionPreference by preferences.reduceMotionEnabled.collectAsState(initial = false)
    val textScale by preferences.textScaleFactor.collectAsState(initial = 1f)
    val notificationProfileDetails by preferences.notificationProfileDetailsEnabled.collectAsState(initial = true)
    val notificationTrafficSpeed by preferences.notificationTrafficSpeedEnabled.collectAsState(initial = true)
    val sortKey by preferences.serverSort.collectAsState(initial = null)
    val serverSort = ServerSort.fromKey(sortKey)
    val userAgent by preferences.migratedSubscriptionUserAgent.collectAsState(initial = null)
    val proxyPreferences by preferences.proxyPreferences.collectAsState(initial = NativeProxyPreferences())
    var socksPortDraft by rememberSaveable { mutableStateOf<String?>(null) }
    var httpPortDraft by rememberSaveable { mutableStateOf<String?>(null) }
    var proxySaveError by remember { mutableStateOf<String?>(null) }
    var sortOpen by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    LaunchedEffect(scrollState.isScrollInProgress) { onTabBarScrollingChanged(scrollState.isScrollInProgress) }

    fun setTextScale(scale: Float) {
        // Rounded to tenths so repeated steps cannot drift outside the accepted range.
        val next = ((scale * 10).roundToInt() / 10f).coerceIn(0.8f, 1.4f)
        scope.launch { preferences.setTextScaleFactor(next) }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(scrollState).screenInsetsPadding()
            .padding(horizontal = 18.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)

        SectionCaption("Network")
        GlassCard {
            NavRow(
                R.drawable.ic_route,
                "Routing",
                if (routingRules?.trim() == RoutingPreset.LOCAL_NETWORK.rules.single()) "Bypass LAN"
                else RoutingPreset.summary(routingRules),
                { onOpenNetworkSection("routing") },
            )
            InsetDivider()
            NavRow(
                R.drawable.ic_globe,
                "DNS",
                when (dnsMode) {
                    "cloudflare" -> "Cloudflare"
                    "google" -> "Google"
                    "quad9" -> "Quad9"
                    "custom" -> "Custom DoH"
                    else -> "Config default"
                },
                { onOpenNetworkSection("dns") },
            )
            InsetDivider()
            NavRow(
                R.drawable.ic_apps,
                "Per-app VPN",
                when (blockedApps.size) {
                    0 -> "All apps use the VPN"
                    1 -> "1 app bypasses the VPN"
                    else -> "${blockedApps.size} apps bypass the VPN"
                },
                { onOpenNetworkSection("apps") },
            )
        }

        SectionCaption("Connection")
        GlassCard {
            CheckRow(
                "VPN mode",
                "Standard full-device Nexo tunnel",
                selected = !proxyPreferences.enabled,
            ) {
                proxySaveError = null
                scope.launch {
                    runCatching {
                        preferences.saveProxyPreferences(proxyPreferences.copy(enabled = false))
                    }.onFailure { proxySaveError = it.message ?: "Could not save connection mode." }
                }
            }
            InsetDivider()
            CheckRow(
                "Proxy mode",
                "Full-device tunnel plus local SOCKS5 and HTTP ports",
                selected = proxyPreferences.enabled,
            ) {
                proxySaveError = null
                scope.launch {
                    runCatching {
                        preferences.saveProxyPreferences(proxyPreferences.copy(enabled = true))
                    }.onFailure { proxySaveError = it.message ?: "Could not save connection mode." }
                }
            }
            AnimatedVisibility(
                visible = proxyPreferences.enabled,
                enter = NexoMotion.revealEnter(reduceMotionPreference || forceReduceMotion),
                exit = NexoMotion.revealExit(reduceMotionPreference || forceReduceMotion),
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "All device traffic continues through Nexo. Other apps can also connect to these local proxy ports.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    NexoTextField(
                        socksPortDraft ?: proxyPreferences.socksPort.toString(),
                        { socksPortDraft = it.filter(Char::isDigit).take(5) },
                        "SOCKS5 port",
                    )
                    NexoTextField(
                        httpPortDraft ?: proxyPreferences.httpPort.toString(),
                        { httpPortDraft = it.filter(Char::isDigit).take(5) },
                        "HTTP port",
                    )
                    androidx.compose.material3.TextButton(
                        onClick = {
                            val socks = socksPortDraft?.toIntOrNull() ?: proxyPreferences.socksPort
                            val http = httpPortDraft?.toIntOrNull() ?: proxyPreferences.httpPort
                            scope.launch {
                                runCatching {
                                    preferences.saveProxyPreferences(
                                        proxyPreferences.copy(socksPort = socks, httpPort = http),
                                    )
                                }.onSuccess {
                                    socksPortDraft = null
                                    httpPortDraft = null
                                    proxySaveError = null
                                }.onFailure {
                                    proxySaveError = it.message ?: "Invalid proxy ports."
                                }
                            }
                        },
                    ) { Text("Save proxy ports") }
                    proxySaveError?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    Text(
                        "SOCKS5: 127.0.0.1:${proxyPreferences.socksPort}   •   HTTP: 127.0.0.1:${proxyPreferences.httpPort}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "Port changes apply on the next connection. Listeners are restricted to this device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        SectionCaption("Profiles")
        GlassCard {
            NavRow(R.drawable.ic_list, "Sort order", serverSort.label, onClick = { sortOpen = !sortOpen })
            AnimatedVisibility(
                visible = sortOpen,
                enter = NexoMotion.revealEnter(reduceMotionPreference || forceReduceMotion),
                exit = NexoMotion.revealExit(reduceMotionPreference || forceReduceMotion),
            ) {
                Column {
                    ServerSort.entries.forEach { choice ->
                        InsetDivider()
                        Box(Modifier.padding(start = 50.dp)) {
                            CheckRow(choice.label, null, selected = choice == serverSort) {
                                scope.launch { preferences.setServerSort(choice.key) }
                            }
                        }
                    }
                    if (serverSort == ServerSort.PING) {
                        Text(
                            "Uses the last ping test on Home.",
                            Modifier.padding(start = 66.dp, end = 16.dp, bottom = 10.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            InsetDivider()
            NavRow(
                R.drawable.ic_cloud,
                "Subscriptions",
                if (userAgent.isNullOrBlank()) "Default User-Agent" else "Custom User-Agent",
                { onOpenNetworkSection("subscriptions") },
            )
        }

        SectionCaption("Appearance")
        GlassCard {
            ThemeRow(theme) { choice -> scope.launch { preferences.setTheme(choice) } }
            InsetDivider()
            Row(
                Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                RowIcon(R.drawable.ic_text_size)
                Column(Modifier.weight(1f)) {
                    Text("Text size", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "${(textScale * 100).roundToInt()}%",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                StepButton("−", "Decrease text size", textScale > 0.81f) { setTextScale(textScale - 0.1f) }
                StepButton("+", "Increase text size", textScale < 1.39f) { setTextScale(textScale + 0.1f) }
            }
            InsetDivider()
            SwitchRow(
                "Animations",
                checked = !reduceMotionPreference && !forceReduceMotion,
                onCheckedChange = { enabled ->
                    scope.launch { preferences.setReduceMotionEnabled(!enabled) }
                },
                enabled = !forceReduceMotion,
                icon = R.drawable.ic_motion,
                supporting = if (forceReduceMotion) {
                    "Disabled by Android animation settings"
                } else {
                    "Enable smooth screen and interface transitions"
                },
            )
            InsetDivider()
            SwitchRow(
                "Haptic feedback",
                checked = hapticsEnabled,
                onCheckedChange = {
                    if (it) NexoHaptics.tick(hapticContext) // Lets the user feel it right away.
                    scope.launch { preferences.setHapticsEnabled(it) }
                },
                icon = R.drawable.ic_vibrate,
                supporting = "Vibrate on connect and when ping tests finish",
            )
        }

        SectionCaption("Notifications")
        GlassCard {
            SwitchRow(
                "Config name",
                supporting = "Show the connected config",
                checked = notificationProfileDetails,
                onCheckedChange = { enabled -> scope.launch { preferences.setNotificationProfileDetailsEnabled(enabled) } },
                icon = R.drawable.ic_info,
            )
            InsetDivider()
            SwitchRow(
                "Traffic speed",
                supporting = "Show live download and upload",
                checked = notificationTrafficSpeed,
                onCheckedChange = { enabled -> scope.launch { preferences.setNotificationTrafficSpeedEnabled(enabled) } },
                icon = R.drawable.ic_download,
            )
        }

        NativeGeoDataManagementCard(geoDataUpdater)

        SectionCaption("Diagnostics")
        GlassCard {
            NavRow(R.drawable.ic_log, "Logs", "Connection events and errors", onClick = onOpenLogs)
        }

        SectionCaption("About")
        GlassCard {
            NavRow(R.drawable.ic_info, "Info", "Version and updates", onClick = onOpenAbout)
        }
    }
}

/** Theme title with a full-width segmented control underneath. */
@Composable
private fun ThemeRow(selected: ThemePreference, onSelect: (ThemePreference) -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            RowIcon(R.drawable.ic_moon)
            Text("Theme", style = MaterialTheme.typography.bodyLarge)
        }
        Row(Modifier.fillMaxWidth().clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant).padding(3.dp)) {
            ThemePreference.entries.forEach { choice ->
                val on = choice == selected
                Text(
                    when (choice) {
                        ThemePreference.SYSTEM -> "System"
                        ThemePreference.LIGHT -> "Light"
                        ThemePreference.DARK -> "Dark"
                    },
                    Modifier.weight(1f).clip(CircleShape)
                        .background(if (on) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Transparent)
                        .selectable(selected = on, role = Role.RadioButton) { onSelect(choice) }
                        .padding(vertical = 8.dp),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun StepButton(symbol: String, description: String, enabled: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.semantics { contentDescription = description },
    ) {
        Box(Modifier.widthIn(min = 40.dp).heightIn(min = 40.dp), contentAlignment = Alignment.Center) {
            Text(
                symbol,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleLarge,
                color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
            )
        }
    }
}
