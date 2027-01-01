package com.nexo.nativeapp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nexo.nativeapp.domain.ProfileReference
import com.nexo.nativeapp.ui.components.DialogConfirm
import com.nexo.nativeapp.ui.components.NexoDialog
import com.nexo.nativeapp.ui.components.NavRow
import com.nexo.nativeapp.ui.components.InsetDivider

private data class GlobalSearchEntry(
    val title: String,
    val description: String,
    val keywords: String,
    val icon: Int,
    val destination: String,
)

private val globalSearchEntries = listOf(
    GlobalSearchEntry("Routing", "Network traffic rules and presets", "settings network route geoip geosite iran bypass proxy direct block", R.drawable.ic_route, "network:routing"),
    GlobalSearchEntry("DNS", "DNS provider and custom DoH", "settings resolver cloudflare google quad9 doh dns", R.drawable.ic_globe, "network:dns"),
    GlobalSearchEntry("Per-app VPN", "Choose apps that bypass the VPN", "settings application package split tunnelling apps", R.drawable.ic_apps, "network:apps"),
    GlobalSearchEntry("Subscriptions", "Manage subscription sources and User-Agent", "settings cloud update refresh user agent", R.drawable.ic_cloud, "network:subscriptions"),
    GlobalSearchEntry("Sort order", "Change how configurations are arranged", "settings profiles configs name ping order", R.drawable.ic_list, "settings"),
    GlobalSearchEntry("Theme", "Light, dark and system appearance", "settings appearance color light dark system", R.drawable.ic_moon, "settings"),
    GlobalSearchEntry("Text size", "Adjust interface text scale", "settings font typography scale accessibility appearance", R.drawable.ic_text_size, "settings"),
    GlobalSearchEntry("Animations", "Enable or reduce interface motion", "settings motion transition animation appearance", R.drawable.ic_motion, "settings"),
    GlobalSearchEntry("Haptic feedback", "Vibration feedback preferences", "settings vibration tactile feedback", R.drawable.ic_vibrate, "settings"),
    GlobalSearchEntry("Config name", "Show the active configuration in notifications", "settings notification connected profile name notifications", R.drawable.ic_info, "settings"),
    GlobalSearchEntry("Traffic speed", "Show live traffic speed in notifications", "settings notification download upload traffic notifications", R.drawable.ic_download, "settings"),
    GlobalSearchEntry("Asset files", "Manage GeoIP and GeoSite data", "settings assets file files geodata geoip geosite routing data update", R.drawable.ic_file, "settings"),
    GlobalSearchEntry("Logs", "Connection events and diagnostics", "diagnostics errors debug events", R.drawable.ic_log, "logs"),
    GlobalSearchEntry("Info", "Application version and update information", "about version updates release", R.drawable.ic_info, "about"),
    GlobalSearchEntry("Add configuration", "Import or create a configuration", "add import paste qr file manual config", R.drawable.ic_plus, "config:add"),
)

@Composable
internal fun GlobalSearchDialog(
    profiles: List<ProfileReference>,
    onDismiss: () -> Unit,
    onSelectProfile: (String) -> Unit,
    onNavigate: (String) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val normalized = query.trim()
    val results = remember(normalized, profiles) {
        val settings = globalSearchEntries.filter { entry ->
            normalized.isEmpty() || normalized.equals("settings", ignoreCase = true) || listOf(entry.title, entry.description, entry.keywords)
                .any { it.contains(normalized, ignoreCase = true) }
        }
        val configs = profiles.filter { profile ->
            normalized.isNotEmpty() && listOf(profile.displayName, profile.groupName.orEmpty(), profile.protocol)
                .any { it.contains(normalized, ignoreCase = true) }
        }
        settings to configs
    }
    NexoDialog(
        onDismissRequest = onDismiss,
        title = { Text("Search Nexo", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it.take(120) },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                        decorationBox = { inner ->
                            if (query.isEmpty()) Text(
                                "Search settings, features and configs",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            inner()
                        },
                    )
                }
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (results.first.isEmpty() && results.second.isEmpty()) {
                        Text(
                            if (normalized.isEmpty()) "Search across Nexo settings and configurations."
                            else "No matching settings or configurations.",
                            Modifier.padding(horizontal = 8.dp, vertical = 14.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    results.first.forEach { entry ->
                        NavRow(entry.icon, entry.title, entry.description, onClick = {
                            onDismiss()
                            onNavigate(entry.destination)
                        }, chevron = false)
                        InsetDivider(start = 16.dp)
                    }
                    results.second.forEach { profile ->
                        NavRow(
                            R.drawable.ic_list,
                            profile.displayName,
                            listOfNotNull(profile.groupName, profile.protocol).joinToString(" • "),
                            onClick = {
                                onDismiss()
                                onSelectProfile(profile.id)
                            },
                            chevron = false,
                        )
                        InsetDivider(start = 16.dp)
                    }
                }
            }
        },
        confirmButton = { DialogConfirm(onClick = onDismiss) { Text("Close") } },
    )
}
