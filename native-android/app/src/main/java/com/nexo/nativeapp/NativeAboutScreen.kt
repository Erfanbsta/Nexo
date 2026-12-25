package com.nexo.nativeapp

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nexo.nativeapp.nativeengine.NativeXrayRuntimeProbe
import com.nexo.nativeapp.ui.components.BackHeader
import com.nexo.nativeapp.ui.components.GlassCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun NativeAboutScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val core by produceState("Checking…") {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val directory = java.io.File(context.noBackupFilesDir, "native_xray_probe").apply { mkdirs() }
                "Xray " + NativeXrayRuntimeProbe(java.io.File(context.applicationInfo.nativeLibraryDir), directory)
                    .inspect().version
            }.getOrDefault("Unavailable")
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
            }
        }
        GlassCard {
            AboutRow("Version", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            HorizontalDivider()
            AboutRow("Configuration storage", "Encrypted")
            HorizontalDivider()
            AboutRow("Core", core)
        }
        Text(
            "Nexo stores your imported profiles locally on this device. No account is required. " +
                "This is a beta: real-device leak, DNS and reconnect tests are not finished.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun AboutRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label)
        Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
