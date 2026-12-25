package com.nexo.nativeapp

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.CompletableDeferred
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import com.nexo.nativeapp.domain.ProfileReference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
internal fun HomeScreen(
    profiles: Flow<List<ProfileReference>>,
    selectedProfileId: Flow<String?>,
    onManageProfiles: () -> Unit,
    onOpenSettings: () -> Unit,
    migrationRecoveryMessage: String?,
    connectionSession: com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession,
) {
    val profileList by profiles.collectAsState(initial = emptyList())
    val selectedId by selectedProfileId.collectAsState(initial = null)
    val selectedProfile = profileList.firstOrNull { it.id == selectedId }
    val connectionState by connectionSession.state.collectAsState()
    val scope = rememberCoroutineScope()
    var pendingConsent by remember { mutableStateOf<CompletableDeferred<Boolean>?>(null) }
    var connectionMessage by remember { mutableStateOf<String?>(null) }
    val consentLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        pendingConsent?.complete(result.resultCode == android.app.Activity.RESULT_OK)
        pendingConsent = null
    }
    val connected = connectionState == com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession.State.Connected
    val canRetryCleanup = connectionSession.canRetryDisconnect
    val busy = connectionState == com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession.State.Connecting ||
        connectionState == com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession.State.Disconnecting
    val statusTitle = when (connectionState) {
        com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession.State.Disconnected -> "Not connected"
        com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession.State.Connecting -> "Connecting"
        com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession.State.Connected -> "Connected"
        com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession.State.Disconnecting -> "Disconnecting"
        is com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession.State.Failed -> "Connection failed"
    }
    val statusDescription = when (connectionState) {
        com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession.State.Disconnected -> if (selectedProfile == null) "Import a profile and select it before connecting." else "Your selected profile is ready. Connect to start the Native VPN session."
        com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession.State.Connecting -> "Preparing the Native runtime and verifying the packet path…"
        com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession.State.Connected -> "The authenticated packet path is verified."
        com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession.State.Disconnecting -> "Stopping the VPN session and releasing its resources…"
        is com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession.State.Failed -> "The session could not be established or recovered. You can safely retry."
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Image(
                        painter = painterResource(R.drawable.nexo_logo),
                        contentDescription = "Nexo logo",
                        modifier = Modifier.size(48.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Nexo", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.primary)
                        Text("Native Android", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                TextButton(onClick = onOpenSettings) { Text("Settings") }
            }
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Surface(shape = CircleShape, color = if (connected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface) {
                        Text(
                            if (connected) "VPN ACTIVE" else if (busy) "PLEASE WAIT" else "VPN STATUS",
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (connected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(statusTitle, style = MaterialTheme.typography.headlineMedium)
                    Text(statusDescription, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !busy && !connected && selectedProfile != null,
                        onClick = {
                            connectionMessage = null
                            scope.launch {
                                val result = connectionSession.connect { consentIntent ->
                                    val deferred = CompletableDeferred<Boolean>()
                                    pendingConsent = deferred
                                    consentLauncher.launch(consentIntent)
                                    deferred.await()
                                }
                                connectionMessage = when (result) {
                                    com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession.ConnectResult.Connected -> null
                                    com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession.ConnectResult.AlreadyConnected -> "Native VPN is already connected."
                                    com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession.ConnectResult.ConsentRequired -> "Android VPN consent is required."
                                    com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession.ConnectResult.StartFailed -> "Native VPN could not start. Check the runtime and profile, then retry."
                                    com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession.ConnectResult.SessionClosed -> "Native VPN session is no longer available."
                                    is com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession.ConnectResult.PreparationFailed -> "The selected profile or Native runtime failed validation."
                                }
                            }
                        },
                    ) { Text(if (connectionState is com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession.State.Failed) "Retry connection" else if (busy) "Connecting…" else "Connect") }
                    OutlinedButton(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = connected || canRetryCleanup,
                        onClick = {
                            connectionMessage = null
                            scope.launch {
                                runCatching { connectionSession.disconnect() }
                                    .onFailure { connectionMessage = "VPN cleanup could not be confirmed. Keep the app open and retry disconnect." }
                            }
                        },
                    ) { Text(if (canRetryCleanup) "Retry cleanup" else "Disconnect") }
                    connectionMessage?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                }
            }
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Your profiles", style = MaterialTheme.typography.titleLarge)
                        Text(profileList.size.toString(), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                    }
                    Text(
                        when {
                            profileList.isEmpty() -> "No profiles yet. Import a server link or subscription to get started."
                            selectedProfile == null -> "No profile is selected. Choose one before connecting."
                            else -> "Selected: " + selectedProfile.displayName
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(modifier = Modifier.fillMaxWidth(), onClick = onManageProfiles) {
                        Text(if (profileList.isEmpty()) "Add your first profile" else "Manage profiles")
                    }
                }
            }
            migrationRecoveryMessage?.let {
                Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer), shape = RoundedCornerShape(20.dp)) {
                    Text(it, modifier = Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onErrorContainer)
                }
            }
            Text(
                "Nexo uses the Native Android VPN service and Xray runtime. Connection status is shown as active only after the authenticated packet-path check succeeds.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
