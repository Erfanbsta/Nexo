package com.nexo.nativeapp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.shape.RoundedCornerShape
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
    val scope = rememberCoroutineScope()

    Surface(Modifier.fillMaxSize(), color = androidx.compose.ui.graphics.Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Edit profile", style = MaterialTheme.typography.headlineLarge)
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(profileName, style = MaterialTheme.typography.titleLarge)
                    Text("VLESS / VMess / Trojan / Shadowsocks / SOCKS link or raw Xray JSON. Hysteria2 is not supported yet. The payload is decrypted only for this screen, validated on save, and re-encrypted before persistence. Editing does not activate or change VPN.", style = MaterialTheme.typography.bodyMedium)
                    TextField(
                value = payload,
                onValueChange = { payload = it.takeUtf8Bytes(NativeProfilePayloadParser.MAX_PAYLOAD_BYTES); error = null; status = null },
                label = { Text("Profile payload") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 8,
                enabled = !saving,
            )
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            status?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
            Button(modifier = Modifier.fillMaxWidth(), enabled = !saving && payload.isNotBlank(), onClick = {
                val payloadToSave = payload
                saving = true
                error = null
                scope.launch {
                    try {
                        withContext(Dispatchers.Default) { NativeProfilePayloadParser.parse(payloadToSave) }
                        onSave(payloadToSave)
                        status = "Validated and saved encrypted. Profile metadata and selected VPN remain unchanged."
                        onBack()
                    } catch (failure: CancellationException) {
                        throw failure
                    } catch (failure: Exception) {
                        error = failure.message ?: "Profile update failed."
                    } finally { saving = false }
                }
            }) { Text(if (saving) "Validating and saving…" else "Validate and save encrypted") }
                }
            }
            OutlinedButton(modifier = Modifier.fillMaxWidth(), enabled = !saving, onClick = onBack) { Text("Cancel") }
        }
    }
}
