package com.nexo.nativeapp

import kotlinx.coroutines.Dispatchers
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import com.nexo.nativeapp.ui.components.GlassCard
import com.nexo.nativeapp.data.AppPreferencesRepository
import com.nexo.nativeapp.data.ThemePreference
import com.nexo.nativeapp.nativeengine.NativeXrayRuntimeProbe
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun NativeSettingsScreen(
    preferences: AppPreferencesRepository,
    onOpenProfiles: () -> Unit,
    onOpenSubscriptions: () -> Unit,
    onOpenNetworkSettings: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    val theme by preferences.theme.collectAsState(initial = ThemePreference.SYSTEM)
    val hapticsEnabled by preferences.hapticsEnabled.collectAsState(initial = true)
    val dnsMode by preferences.migratedDnsMode.collectAsState(initial = null)
    val routingRules by preferences.migratedRoutingRules.collectAsState(initial = null)
    val blockedApps by preferences.blockedApplications.collectAsState(initial = emptyList())
    val customDns by preferences.migratedCustomDns.collectAsState(initial = "" to "")
    val reduceMotion by preferences.reduceMotionEnabled.collectAsState(initial = false)
    val textScale by preferences.textScaleFactor.collectAsState(initial = 1f)
    var textScaleDraft by remember(textScale) { mutableStateOf(textScale.coerceIn(0.8f, 1.4f)) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var runtimeStatus by remember { mutableStateOf<String?>(null) }
    var runtimeChecking by remember { mutableStateOf(false) }

    Surface(Modifier.fillMaxSize(), color = androidx.compose.ui.graphics.Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Settings", style = MaterialTheme.typography.headlineLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
            GlassCard {
                TextButton(onClick = onOpenSubscriptions, modifier = Modifier.fillMaxWidth().padding(6.dp)) { Text("Subscriptions") }
                HorizontalDivider()
                TextButton(onClick = onOpenProfiles, modifier = Modifier.fillMaxWidth().padding(6.dp)) { Text("Manage profiles") }
            }
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Appearance", style = MaterialTheme.typography.titleLarge)
                    Text("Choose how Nexo looks on this device.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    ThemePreference.entries.forEach { option ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = theme == option, onClick = { scope.launch { preferences.setTheme(option) } })
                            Text(option.name.lowercase().replaceFirstChar { it.uppercase() })
                        }
                    }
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
                            Text("Minimize non-essential motion effects.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = reduceMotion, onCheckedChange = { enabled -> scope.launch { preferences.setReduceMotionEnabled(enabled) } })
                    }
                    Text("Text size · " + (textScaleDraft * 100).toInt() + "%", style = MaterialTheme.typography.titleMedium)
                    Slider(
                        value = textScaleDraft,
                        onValueChange = { value -> textScaleDraft = (value * 10).toInt() / 10f },
                        onValueChangeFinished = { scope.launch { preferences.setTextScaleFactor(textScaleDraft) } },
                        valueRange = 0.8f..1.4f,
                        steps = 5,
                    )
                }
            }
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Network configuration", style = MaterialTheme.typography.titleLarge)
                    Text("Native VPN preferences saved on this device.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                    Text(
                        "DNS, routing and split-tunnel preferences are saved for Native sessions. Changes apply when the next VPN session starts; real-device behavior still needs acceptance testing.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(modifier = Modifier.fillMaxWidth(), onClick = onOpenNetworkSettings) { Text("DNS, routing & split tunnelling") }
                }
            }
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Diagnostics", style = MaterialTheme.typography.titleLarge)
                    Text("Check the packaged Xray executable without starting a VPN session.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !runtimeChecking,
                        onClick = {
                            runtimeChecking = true
                            runtimeStatus = null
                            scope.launch {
                                try {
                                    val info = withContext(Dispatchers.IO) {
                                        val privateDir = java.io.File(context.noBackupFilesDir, "native_xray_probe").apply {
                                            if (!exists()) check(mkdirs()) { "Could not create private runtime probe directory." }
                                        }
                                        NativeXrayRuntimeProbe(java.io.File(context.applicationInfo.nativeLibraryDir), privateDir).inspect()
                                    }
                                    runtimeStatus = "Xray runtime: " + info.version + ". VPN was not started."
                                } catch (failure: Exception) {
                                    runtimeStatus = failure.message ?: "Native runtime probe failed."
                                } finally { runtimeChecking = false }
                            }
                        },
                    ) { Text(if (runtimeChecking) "Checking…" else "Check Xray runtime") }
                    runtimeStatus?.let {
                        Text(it, color = if (it.contains("failed", true) || it.contains("unavailable", true)) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                    }
                }
            }
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("About", style = MaterialTheme.typography.titleLarge)
                    Text("Version, Android compatibility and Native readiness information.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = onOpenAbout) { Text("About Nexo") }
                }
            }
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
