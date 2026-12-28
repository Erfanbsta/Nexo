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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nexo.nativeapp.data.AppPreferencesRepository
import com.nexo.nativeapp.data.ThemePreference
import com.nexo.nativeapp.domain.RoutingPreset
import com.nexo.nativeapp.ui.components.GlassCard
import com.nexo.nativeapp.ui.components.InsetDivider
import com.nexo.nativeapp.ui.components.NavRow
import com.nexo.nativeapp.ui.components.SectionCaption
import com.nexo.nativeapp.ui.components.SwitchRow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
internal fun NativeSettingsScreen(
    preferences: AppPreferencesRepository,
    onOpenNetworkSection: (String) -> Unit,
    onOpenLogs: () -> Unit,
    onOpenAbout: () -> Unit,
    forceReduceMotion: Boolean = false,
) {
    val theme by preferences.theme.collectAsState(initial = ThemePreference.SYSTEM)
    val hapticsEnabled by preferences.hapticsEnabled.collectAsState(initial = true)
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
    var sortOpen by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun setTextScale(scale: Float) {
        // Rounded to tenths so repeated steps cannot drift outside the accepted range.
        val next = ((scale * 10).roundToInt() / 10f).coerceIn(0.8f, 1.4f)
        scope.launch { preferences.setTextScaleFactor(next) }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).screenInsetsPadding()
            .padding(horizontal = 18.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)

        SectionCaption("Connection")
        GlassCard {
            NavRow(
                R.drawable.ic_globe,
                "DNS",
                when (dnsMode) {
                    "cloudflare" -> "Cloudflare"
                    "google" -> "Google"
                    "quad9" -> "Quad9"
                    "custom" -> "Custom DoH"
                    else -> "Profile default"
                },
                { onOpenNetworkSection("dns") },
            )
            InsetDivider()
            NavRow(
                R.drawable.ic_route,
                "Routing",
                if (routingRules?.trim() == RoutingPreset.LOCAL_NETWORK.rules.single()) "Bypass LAN"
                else RoutingPreset.summary(routingRules),
                { onOpenNetworkSection("routing") },
            )
            InsetDivider()
            NavRow(
                R.drawable.ic_apps,
                "Split tunnelling",
                if (blockedApps.size == 1) "1 app" else "${blockedApps.size} apps",
                { onOpenNetworkSection("apps") },
            )
        }

        SectionCaption("Profiles")
        GlassCard {
            NavRow(R.drawable.ic_list, "Sort by", serverSort.label, onClick = { sortOpen = !sortOpen })
            if (sortOpen) {
                ServerSort.entries.forEach { choice ->
                    InsetDivider()
                    CheckRow(choice.label, null, selected = choice == serverSort) {
                        scope.launch { preferences.setServerSort(choice.key) }
                    }
                }
                if (serverSort == ServerSort.PING) {
                    Text(
                        "Uses the last ping test on Home.",
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            InsetDivider()
            NavRow(
                R.drawable.ic_cloud,
                "Subscriptions",
                if (userAgent.isNullOrBlank()) "Default agent" else "Custom agent",
                { onOpenNetworkSection("subscriptions") },
            )
        }

        SectionCaption("Notifications")
        GlassCard {
            SwitchRow(
                "Server name",
                supporting = "Show which server is connected.",
                checked = notificationProfileDetails,
                onCheckedChange = { enabled -> scope.launch { preferences.setNotificationProfileDetailsEnabled(enabled) } },
                icon = R.drawable.ic_globe,
            )
            InsetDivider()
            SwitchRow(
                "Traffic speed",
                supporting = "Show live download and upload.",
                checked = notificationTrafficSpeed,
                onCheckedChange = { enabled -> scope.launch { preferences.setNotificationTrafficSpeedEnabled(enabled) } },
                icon = R.drawable.ic_download,
            )
        }

        SectionCaption("Appearance")
        GlassCard {
            ThemeRow(theme) { choice -> scope.launch { preferences.setTheme(choice) } }
            InsetDivider()
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Icon(painterResource(R.drawable.ic_text_size), null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
                Text("Text size", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                StepButton("−", "Decrease text size", textScale > 0.81f) { setTextScale(textScale - 0.1f) }
                Text("${(textScale * 100).roundToInt()}%", style = MaterialTheme.typography.bodyMedium)
                StepButton("+", "Increase text size", textScale < 1.39f) { setTextScale(textScale + 0.1f) }
            }
            InsetDivider()
            SwitchRow(
                "Haptic feedback",
                checked = hapticsEnabled,
                onCheckedChange = { scope.launch { preferences.setHapticsEnabled(it) } },
                icon = R.drawable.ic_vibrate,
            )
            InsetDivider()
            SwitchRow(
                "Reduce motion",
                checked = reduceMotionPreference || forceReduceMotion,
                onCheckedChange = { scope.launch { preferences.setReduceMotionEnabled(it) } },
                enabled = !forceReduceMotion,
                icon = R.drawable.ic_motion,
                supporting = if (forceReduceMotion) "Set by Android animation settings" else null,
            )
        }

        SectionCaption("Diagnostics")
        GlassCard {
            NavRow(R.drawable.ic_log, "Connection log", onClick = onOpenLogs)
        }

        SectionCaption("About Nexo")
        GlassCard {
            NavRow(R.drawable.ic_info, "About and updates", onClick = onOpenAbout)
        }
    }
}

/** Theme chips sit beside the label, or under it when the text is enlarged. */
@Composable
private fun ThemeRow(selected: ThemePreference, onSelect: (ThemePreference) -> Unit) {
    val stacked = LocalDensity.current.fontScale > 1.15f
    val label: @Composable (Modifier) -> Unit = { modifier ->
        Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(painterResource(R.drawable.ic_moon), null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
            Text("Theme", style = MaterialTheme.typography.bodyLarge)
        }
    }
    val chips: @Composable () -> Unit = {
        Row(Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant).padding(3.dp)) {
            ThemePreference.entries.forEach { choice ->
                val on = choice == selected
                Text(
                    when (choice) {
                        ThemePreference.SYSTEM -> "Auto"
                        ThemePreference.LIGHT -> "Light"
                        ThemePreference.DARK -> "Dark"
                    },
                    Modifier.clip(CircleShape)
                        .background(if (on) MaterialTheme.colorScheme.surface else androidx.compose.ui.graphics.Color.Transparent)
                        .selectable(selected = on, role = Role.RadioButton) { onSelect(choice) }
                        .padding(horizontal = 11.dp, vertical = 7.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
    val padding = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)
    if (stacked) {
        Column(padding, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            label(Modifier)
            chips()
        }
    } else {
        Row(padding, verticalAlignment = Alignment.CenterVertically) {
            label(Modifier.weight(1f))
            chips()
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
