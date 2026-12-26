package com.nexo.nativeapp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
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
    LaunchedEffect(initialLink) { if (initialLink.isNotBlank()) link = initialLink }
    var displayName by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var importing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        BackHeader(onBack)
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(painterResource(R.drawable.ic_link), null, Modifier.size(84.dp), tint = MaterialTheme.colorScheme.primary)
            Text("Import manually", style = MaterialTheme.typography.headlineMedium)
            Text("Enter a configuration link or profile text", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text("CONFIGURATION", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        NexoTextField(
            value = link,
            onValueChange = { link = it.takeUtf8Bytes(NativeProfilePayloadParser.MAX_PAYLOAD_BYTES); error = null },
            placeholder = "Enter a configuration link, base64 text or Xray JSON.",
            minLines = 4,
            enabled = !importing,
        )
        NexoTextField(
            value = displayName,
            onValueChange = { displayName = it.take(120) },
            placeholder = "Profile name (optional)",
            enabled = !importing,
        )
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        PrimaryButton(
            if (importing) "Importing…" else "Import configuration",
            {
                val text = link
                val name = displayName
                importing = true
                error = null
                scope.launch {
                    try {
                        importConfiguration(text, name, importer, subscriptionImporter)
                        onBack()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        error = failure.message ?: "Import failed. Please verify the text."
                    } finally {
                        importing = false
                    }
                }
            },
            enabled = !importing && link.isNotBlank(),
            icon = R.drawable.ic_download,
        )
        GlassCard {
            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(painterResource(R.drawable.ic_info), null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
                Text(
                    "Supported: VLESS • VMess • Trojan • Shadowsocks • SOCKS/HTTP proxy links • Base64 lists • Xray JSON",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
