package com.nexo.nativeapp

import android.os.Build
import kotlinx.coroutines.Dispatchers
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import com.nexo.nativeapp.ui.components.GlassCard
import com.nexo.nativeapp.ui.components.NavRow
import com.nexo.nativeapp.ui.components.SegmentedTabs
import com.nexo.nativeapp.ui.components.SectionHeader
import com.nexo.nativeapp.data.AppPreferencesRepository
import com.nexo.nativeapp.data.ThemePreference
import com.nexo.nativeapp.nativeengine.NativeLibXrayApi
import com.nexo.nativeapp.nativeengine.NativeDiagnosticsLogStore
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun NativeSettingsScreen(
    preferences: AppPreferencesRepository,
    onOpenNetworkSettings: () -> Unit,
    onOpenProfiles: () -> Unit,
    onOpenAbout: () -> Unit,
    forceReduceMotion: Boolean = false,
) {
    val theme by preferences.theme.collectAsState(initial = ThemePreference.SYSTEM)
    val hapticsEnabled by preferences.hapticsEnabled.collectAsState(initial = true)
    val dnsMode by preferences.migratedDnsMode.collectAsState(initial = null)
    val routingRules by preferences.migratedRoutingRules.collectAsState(initial = null)
    val blockedApps by preferences.blockedApplications.collectAsState(initial = emptyList())
    val customDns by preferences.migratedCustomDns.collectAsState(initial = "" to "")
    val reduceMotionPreference by preferences.reduceMotionEnabled.collectAsState(initial = false)
    val reduceMotion = reduceMotionPreference || forceReduceMotion
    val textScale by preferences.textScaleFactor.collectAsState(initial = 1f)
    var textScaleDraft by remember(textScale) { mutableStateOf(textScale.coerceIn(0.8f, 1.4f)) }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val appVersion = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "unknown"
        }.getOrDefault("unknown")
    }
    val diagnosticEntries by NativeDiagnosticsLogStore.entries.collectAsState()
    var runtimeStatus by remember { mutableStateOf<String?>(null) }
    var runtimeChecking by remember { mutableStateOf(false) }
    var confirmClearLogs by remember { mutableStateOf(false) }

    Surface(Modifier.fillMaxSize(), color = androidx.compose.ui.graphics.Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Settings", style = MaterialTheme.typography.headlineLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                Text(
                    "Personalize your connection and manage Nexo.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            GlassCard {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(R.drawable.ic_settings_filled, "Appearance", "Theme, motion, haptics and text size")
                    SegmentedTabs(
                        ThemePreference.entries.map { it.name.lowercase().replaceFirstChar(Char::uppercase) },
                        ThemePreference.entries.indexOf(theme),
                        { index -> scope.launch { preferences.setTheme(ThemePreference.entries[index]) } },
                        reduceMotion = reduceMotion,
                    )
                    HorizontalDivider()
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Haptic feedback", style = MaterialTheme.typography.titleMedium)
                            Text("Vibration feedback for supported actions.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = hapticsEnabled, onCheckedChange = { enabled -> scope.launch { preferences.setHapticsEnabled(enabled) } })
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Reduce motion", style = MaterialTheme.typography.titleMedium)
                            Text(if (forceReduceMotion) "Reduced by Android system animation settings." else "Minimize non-essential motion effects.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = reduceMotion, enabled = !forceReduceMotion, onCheckedChange = { enabled -> scope.launch { preferences.setReduceMotionEnabled(enabled) } })
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            enabled = textScaleDraft > 0.8f,
                            onClick = {
                                textScaleDraft = (textScaleDraft - 0.1f).coerceAtLeast(0.8f)
                                scope.launch { preferences.setTextScaleFactor(textScaleDraft) }
                            },
                        ) { Text("−", style = MaterialTheme.typography.titleLarge) }
                        Text("Text size · " + (textScaleDraft * 100).toInt() + "%", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        TextButton(
                            enabled = textScaleDraft < 1.4f,
                            onClick = {
                                textScaleDraft = (textScaleDraft + 0.1f).coerceAtMost(1.4f)
                                scope.launch { preferences.setTextScaleFactor(textScaleDraft) }
                            },
                        ) { Text("+", style = MaterialTheme.typography.titleLarge) }
                    }
                }
            }
            GlassCard {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(R.drawable.ic_globe, "Network", "DNS, routing and traffic controls")
                    SettingSummaryRow("DNS resolver", when (dnsMode) {
                        "cloudflare" -> "Cloudflare"
                        "google" -> "Google"
                        "quad9" -> "Quad9"
                        "custom" -> "Custom DNS"
                        else -> "Profile default"
                    })
                    SettingSummaryRow("Custom DNS", if (customDns.first.isBlank()) "Not configured" else "Configured")
                    SettingSummaryRow("Custom routing rules", (routingRules?.lineSequence()?.count { it.isNotBlank() } ?: 0).toString() + " rules")
                    SettingSummaryRow("Excluded apps", blockedApps.size.toString() + " apps")
                    Text("Changes apply on the next connection.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    NavRow(R.drawable.ic_globe, "DNS, routing & split tunnelling", "Configure", onOpenNetworkSettings)
                }
            }
            GlassCard {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(R.drawable.ic_list, "Server management", "Profiles and saved configurations")
                    NavRow(R.drawable.ic_list, "Manage profiles", "View and edit", onOpenProfiles)
                }
            }
            GlassCard {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(R.drawable.ic_chip, "Diagnostics", "Local runtime checks")
                    Text("Check that the Xray core runs, without connecting.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    NavRow(
                        R.drawable.ic_chip,
                        if (runtimeChecking) "Checking Xray runtime…" else "Check Xray runtime",
                        if (runtimeChecking) "Running" else "Check",
                        onClick = {
                            if (runtimeChecking) return@NavRow
                            runtimeChecking = true
                            runtimeStatus = null
                            scope.launch {
                                try {
                                    val version = withContext(Dispatchers.IO) {
                                        NativeLibXrayApi().xrayVersion()
                                    }
                                    runtimeStatus = "Xray runtime: " + version + ". VPN was not started."
                                } catch (failure: Exception) {
                                    runtimeStatus = "Xray runtime check failed. The core may be unavailable or could not be initialized."
                                } finally {
                                    runtimeChecking = false
                                }
                            }
                        },
                    )
                    runtimeStatus?.let {
                        Text(it, color = if (it.contains("failed", true) || it.contains("unavailable", true)) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                    }
                    HorizontalDivider()
                    Text("Connection log", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Detailed VPN, profile validation and Xray engine diagnostics. Entries stay on this device in memory only; Copy logs exports the full available history.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(
                            enabled = diagnosticEntries.isNotEmpty(),
                            onClick = {
                                val reportHeader = buildString {
                                    appendLine("Nexo diagnostic report")
                                    appendLine("App version: $appVersion")
                                    appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
                                    appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
                                    appendLine("Supported ABIs: ${Build.SUPPORTED_ABIS.take(4).joinToString()}")
                                    appendLine("Captured at: ${java.util.Date()}")
                                    appendLine("Entries included: ${diagnosticEntries.size}")
                                    appendLine("Sensitive profile data and network endpoints are redacted.")
                                    appendLine()
                                }
                                clipboard.setText(
                                    AnnotatedString(
                                        reportHeader + diagnosticEntries.joinToString("\n") { "[${it.time}] ${it.level}: ${it.message}" },
                                    ),
                                )
                            },
                        ) { Text("Copy logs") }
                        TextButton(
                            enabled = diagnosticEntries.isNotEmpty(),
                            onClick = { confirmClearLogs = true },
                        ) { Text("Clear") }
                    }
                    if (diagnosticEntries.isEmpty()) {
                        Text("No connection logs yet. Try connecting, then return here.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            diagnosticEntries.takeLast(100).forEach { entry ->
                                Text(
                                    "[${entry.time}] ${entry.level}: ${entry.message}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (entry.level == "WARN" || entry.level == "ERROR") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
            GlassCard {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(R.drawable.ic_info, "About & support", "App details and project information")
                    SettingSummaryRow("Version", appVersion)
                    Text("Nexo is an open-source Android VPN client. Review app information and project details here.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    NavRow(R.drawable.ic_info, "About Nexo", "View details", onOpenAbout)
                }
            }
        }
        if (confirmClearLogs) {
            AlertDialog(
                onDismissRequest = { confirmClearLogs = false },
                title = { Text("Clear connection logs?") },
                text = { Text("This removes the diagnostic history currently stored in memory on this device. It cannot be restored.") },
                confirmButton = {
                    TextButton(onClick = {
                        NativeDiagnosticsLogStore.clear()
                        confirmClearLogs = false
                    }) { Text("Clear logs") }
                },
                dismissButton = {
                    TextButton(onClick = { confirmClearLogs = false }) { Text("Cancel") }
                },
            )
        }
    }
}

@Composable
private fun SettingSummaryRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}
