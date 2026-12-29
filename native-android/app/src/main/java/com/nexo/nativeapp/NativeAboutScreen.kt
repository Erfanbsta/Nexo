package com.nexo.nativeapp

import com.nexo.nativeapp.ui.components.NexoMotion
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.animation.togetherWith
import androidx.compose.animation.AnimatedContent
import androidx.activity.compose.BackHandler
import com.nexo.nativeapp.ui.components.screenInsetsPadding
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nexo.nativeapp.nativeengine.NativeLibXrayApi
import com.nexo.nativeapp.ui.components.BackHeader
import com.nexo.nativeapp.ui.components.GlassCard
import com.nexo.nativeapp.ui.components.InsetDivider
import com.nexo.nativeapp.ui.components.NavRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun NativeAboutScreen(onBack: () -> Unit, reduceMotion: Boolean = false) {
    var section by rememberSaveable { mutableStateOf(AboutSection.HOME) }
    // System Back returns to the About list before leaving the screen.
    BackHandler(enabled = section != AboutSection.HOME) { section = AboutSection.HOME }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).screenInsetsPadding().padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        BackHeader(
            onBack = { if (section == AboutSection.HOME) onBack() else section = AboutSection.HOME },
            title = when (section) {
                AboutSection.HOME -> "About"
                AboutSection.INFO -> "Info"
                AboutSection.UPDATES -> "Check for updates"
            },
        )
        AnimatedContent(
            targetState = section,
            transitionSpec = {
                val forward = targetState != AboutSection.HOME
                NexoMotion.enter(forward, reduceMotion) togetherWith NexoMotion.exit(forward, reduceMotion)
            },
            label = "about-section",
        ) { shown ->
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                when (shown) {
                    AboutSection.HOME -> {
                        GlassCard {
                            Column(
                                Modifier.fillMaxWidth().padding(22.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Image(painterResource(R.drawable.nexo_logo), "Nexo logo", Modifier.size(76.dp).clip(RoundedCornerShape(22.dp)))
                                Text("Nexo", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                                Text("Private connections, made simple.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        GlassCard {
                            NavRow(R.drawable.ic_info, "Info", "About Nexo", onClick = { section = AboutSection.INFO })
                            InsetDivider()
                            NavRow(R.drawable.ic_download, "Check for updates", "Find and install the latest version", onClick = { section = AboutSection.UPDATES })
                        }
                    }
                    AboutSection.INFO -> NativeAboutInfoContent()
                    AboutSection.UPDATES -> NativeUpdateCenter()
                }
            }
        }
    }
}

private enum class AboutSection { HOME, INFO, UPDATES }

@Composable
private fun NativeAboutInfoContent() {
    val core by produceState("Checking…") {
        value = withContext(Dispatchers.IO) {
            runCatching { "Xray " + NativeLibXrayApi().xrayVersion() }.getOrDefault("Unavailable")
        }
    }
    GlassCard {
        Column(
            Modifier.fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Image(painterResource(R.drawable.nexo_logo), "Nexo logo", Modifier.size(88.dp).clip(RoundedCornerShape(22.dp)))
            Text("Nexo", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text("Private connections, made simple.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Open-source Android VPN client", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
    }
    GlassCard {
        NavRow(R.drawable.ic_box, "Version", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        InsetDivider()
        NavRow(R.drawable.ic_lock, "Configuration storage", "Encrypted")
        InsetDivider()
        NavRow(R.drawable.ic_chip, "Core", core)
    }
    GlassCard {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Before connecting", style = MaterialTheme.typography.titleSmall)
            Text(
                "Nexo stores imported profiles locally on this device. Profile payloads are encrypted at rest. " +
                    "This beta still needs real-device leak, DNS, reconnect and network-switch testing before production use.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
