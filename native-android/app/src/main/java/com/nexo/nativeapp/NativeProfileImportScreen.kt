package com.nexo.nativeapp

import com.nexo.nativeapp.ui.components.screenInsetsPadding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nexo.nativeapp.migration.NativeProfileImporter
import com.nexo.nativeapp.migration.NativeProfilePayloadParser
import com.nexo.nativeapp.migration.NativeSubscriptionImporter
import com.nexo.nativeapp.ui.components.BackHeader
import com.nexo.nativeapp.ui.components.GlassCard
import com.nexo.nativeapp.ui.components.NexoTextField
import com.nexo.nativeapp.ui.components.PrimaryButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun NativeProfileImportScreen(
    importer: NativeProfileImporter,
    subscriptionImporter: NativeSubscriptionImporter,
    initialLink: String,
    onBack: () -> Unit,
) {
    var link by remember { mutableStateOf(initialLink) }
    var displayName by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<String?>(null) }
    var importing by remember { mutableStateOf(false) }
    LaunchedEffect(initialLink) {
        if (initialLink.isNotBlank()) {
            link = initialLink
            displayName = ""
            error = null
            result = null
        }
    }
    val scope = rememberCoroutineScope()

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).screenInsetsPadding().padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        BackHeader(onBack, "Import config")
        GlassCard {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Configuration", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                NexoTextField(
                    value = link,
                    onValueChange = { link = it.takeUtf8Bytes(NativeProfilePayloadParser.MAX_PAYLOAD_BYTES); error = null },
                    placeholder = "Link, Base64 text or Xray JSON",
                    minLines = 5,
                    enabled = !importing && result == null,
                )
                Text("Name", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                NexoTextField(
                    value = displayName,
                    onValueChange = { displayName = it.take(120) },
                    placeholder = "Optional",
                    enabled = !importing && result == null,
                )
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        result?.let { message ->
            GlassCard {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Import complete", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    Text(message, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        PrimaryButton(
            when {
                importing -> "Importing…"
                result != null -> "Done"
                else -> "Import configuration"
            },
            {
                if (result != null) {
                    onBack()
                } else {
                    val text = link
                    val name = displayName
                    importing = true
                    error = null
                    scope.launch {
                        try {
                            result = importConfiguration(text, name, importer, subscriptionImporter)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            error = "Could not add this config. Check the link or configuration format and try again."
                        } finally {
                            importing = false
                        }
                    }
                }
            },
            enabled = !importing && (result != null || link.isNotBlank()),
        )
        Text(
            "Supported: VLESS, VMess, Trojan, Shadowsocks, Hysteria2, MASQUE, WireGuard, SOCKS and HTTP links, " +
                "Base64 lists, WireGuard .conf and Xray JSON. " +
                "Only import from sources you trust; links can contain private credentials.",
            Modifier.padding(horizontal = 6.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
