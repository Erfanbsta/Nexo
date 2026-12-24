package com.nexo.nativeapp.tunnel

import android.app.Activity
import android.net.VpnService
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

/** Temporary proof-of-concept control. The link is kept in memory only. */
@Composable
fun TunnelTestCard() {
    val context = LocalContext.current
    val status by TunnelState.status.collectAsState()
    var link by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            NexoTunnelService.start(context, link.trim())
        } else {
            message = "VPN permission was not granted."
        }
    }
    val idle = status.phase == TunnelState.Phase.STOPPED || status.phase == TunnelState.Phase.FAILED

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Connection test", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = link,
                onValueChange = { link = it; message = "" },
                label = { Text("VLESS link (tcp, ws or grpc)") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                enabled = idle,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                enabled = if (idle) link.isNotBlank() else status.phase == TunnelState.Phase.STARTED,
                onClick = {
                    message = ""
                    if (idle) {
                        // Reject an unsupported link before asking for VPN permission.
                        val error = runCatching {
                            TunnelConfig.xray(link.trim(), TunnelConfig.randomEndpoint(1080))
                        }.exceptionOrNull()
                        if (error != null) {
                            message = error.message ?: "Invalid link."
                        } else {
                            val request = VpnService.prepare(context)
                            if (request != null) consent.launch(request) else NexoTunnelService.start(context, link.trim())
                        }
                    } else {
                        NexoTunnelService.stop(context)
                    }
                },
            ) { Text(if (idle) "Connect" else "Disconnect") }
            Text("Status: ${status.phase.name.lowercase()}")
            val detail = message.ifBlank { status.detail }
            if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.bodySmall)
        }
    }
}
