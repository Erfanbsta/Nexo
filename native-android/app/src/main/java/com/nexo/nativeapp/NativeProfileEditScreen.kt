package com.nexo.nativeapp

import com.nexo.nativeapp.ui.components.GlassCard
import com.nexo.nativeapp.ui.components.BackHeader
import com.nexo.nativeapp.ui.components.NexoTextField

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nexo.nativeapp.migration.NativeProfilePayloadParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

/** Plaintext payload is held only in the editor's transient UI state and encrypted on save. */
@Composable
fun NativeProfileEditScreen(
    profileName: String,
    initialPayload: String,
    onSave: suspend (String) -> Unit,
    onBack: () -> Unit,
) {
    var payload by remember(initialPayload) { mutableStateOf(initialPayload) }
    var error by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    val hasUnsavedChanges = payload != initialPayload
    val requestBack = { if (hasUnsavedChanges && !saving) confirmDiscard = true else if (!saving) onBack() }
    val scope = rememberCoroutineScope()
    val detectedProtocol = remember(payload) {
        when {
            payload.trimStart().startsWith("vless://", true) -> "VLESS"
            payload.trimStart().startsWith("vmess://", true) -> "VMess"
            payload.trimStart().startsWith("trojan://", true) -> "Trojan"
            payload.trimStart().startsWith("ss://", true) -> "Shadowsocks"
            payload.trimStart().startsWith("socks://", true) -> "SOCKS"
            payload.trimStart().startsWith("http://", true) || payload.trimStart().startsWith("https://", true) -> "HTTP"
            payload.trimStart().startsWith("{") -> "Xray JSON"
            else -> "Auto detect"
        }
    }

    Surface(Modifier.fillMaxSize(), color = androidx.compose.ui.graphics.Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            BackHeader(requestBack, "Edit server")
            GlassCard {
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(profileName, style = MaterialTheme.typography.titleLarge)
                    Text("SERVER CONFIGURATION", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.primaryContainer) {
                        Text("Detected protocol  ·  $detectedProtocol", Modifier.padding(horizontal = 12.dp, vertical = 8.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                    Text("Configuration", style = MaterialTheme.typography.titleMedium)
                    Text("Edit the server URI or raw Xray JSON below. Nexo detects the protocol automatically and validates the configuration before saving.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Keep the full configuration intact when changing a single value. Removing transport, TLS, routing, or authentication fields may prevent the server from connecting.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    NexoTextField(value = payload, onValueChange = { payload = it.takeUtf8Bytes(NativeProfilePayloadParser.MAX_PAYLOAD_BYTES); error = null; status = null }, placeholder = "Paste a VLESS, VMess, Trojan, Shadowsocks link or Xray JSON", modifier = Modifier.fillMaxWidth(), minLines = 10, enabled = !saving)
                    Text("Supported: VLESS · VMess · Trojan · Shadowsocks · SOCKS/HTTP · Xray JSON", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    status?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
                    if (!hasUnsavedChanges) {\n                        Text("No changes yet. Update the configuration before saving.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)\n                    }\n                    Button(modifier = Modifier.fillMaxWidth(), enabled = !saving && hasUnsavedChanges && payload.isNotBlank(), onClick = {
                        val payloadToSave = payload
                        saving = true
                        error = null
                        scope.launch {
                            try {
                                withContext(Dispatchers.Default) { NativeProfilePayloadParser.parse(payloadToSave) }
                                onSave(payloadToSave)
                                status = "Validated and saved securely."
                                onBack()
                            } catch (failure: CancellationException) {
                                throw failure
                            } catch (failure: Exception) {
                                error = "Could not save this configuration. Check that it uses a supported format and try again."
                            } finally { saving = false }
                        }
                    }) { Text(if (saving) "Validating and saving…" else "Save changes") }
                    OutlinedButton(modifier = Modifier.fillMaxWidth(), enabled = !saving, onClick = requestBack) { Text("Cancel") }
                }
            }
            GlassCard {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Privacy & safety", style = MaterialTheme.typography.titleMedium)
                    Text("Your saved configuration is decrypted only while this editor is open. Nexo validates it, then encrypts it again before storage. Editing does not start or interrupt your VPN connection.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Discard unsaved changes?") },
            text = { Text("Your edited configuration has not been saved. Leave this screen and lose these changes?") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDiscard = false
                    onBack()
                }) { Text("Discard") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) { Text("Keep editing") }
            },
        )
    }
}
