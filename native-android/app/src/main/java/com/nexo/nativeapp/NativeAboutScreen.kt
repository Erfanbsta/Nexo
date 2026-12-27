package com.nexo.nativeapp

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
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
fun NativeAboutScreen(onBack: () -> Unit) {
    val core by produceState("Checking…") {
        value = withContext(Dispatchers.IO) {
            runCatching { "Xray " + NativeLibXrayApi().xrayVersion() }
                .getOrDefault("Unavailable")
        }
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        BackHeader(onBack, "About")
        GlassCard {
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Image(painterResource(R.drawable.nexo_logo), "Nexo logo", Modifier.size(96.dp))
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
}
