package com.nexo.nativeapp

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nexo.nativeapp.connection.ConnectionController
import com.nexo.nativeapp.data.NativeSubscriptionSource
import com.nexo.nativeapp.domain.ProfileReference
import com.nexo.nativeapp.nativeengine.NativeVpnConnectionSession.State
import com.nexo.nativeapp.security.ProfilePayloadCipher
import com.nexo.nativeapp.ui.components.CircleIconButton
import com.nexo.nativeapp.ui.components.GlassCard
import com.nexo.nativeapp.ui.components.PowerButton
import com.nexo.nativeapp.ui.components.SegmentedTabs
import com.nexo.nativeapp.ui.theme.NexoConnected
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

@Composable
internal fun HomeScreen(
    profiles: Flow<List<ProfileReference>>,
    selectedProfileId: Flow<String?>,
    sources: Flow<List<NativeSubscriptionSource>>,
    sourceLinks: Flow<Map<String, Set<String>>>,
    cipher: ProfilePayloadCipher,
    hapticsEnabled: Flow<Boolean>,
    reduceMotionEnabled: Flow<Boolean>,
    connection: ConnectionController,
    requestNotificationPermission: suspend () -> Unit,
    subscriptionRefreshVersion: Int,
    migrationRecoveryMessage: String?,
    onSelectProfile: suspend (String) -> Unit,
    onAddProfile: () -> Unit,
    onEditProfile: (String) -> Unit,
    onManageProfiles: () -> Unit,
    onOpenSubscriptions: () -> Unit,
) {
    val profileList by profiles.collectAsState(initial = emptyList())
    val selectedId by selectedProfileId.collectAsState(initial = null)
    val sourceList by sources.collectAsState(initial = emptyList())
    val links by sourceLinks.collectAsState(initial = emptyMap())
    val haptics by hapticsEnabled.collectAsState(initial = true)
    val reduceMotion by reduceMotionEnabled.collectAsState(initial = false)
    val state by connection.state.collectAsState()
    val connectedSince by connection.connectedSince.collectAsState()
    val message by connection.message.collectAsState()
    val summaries = rememberProfileSummaries(profileList, cipher)
    var latencies by remember { mutableStateOf(emptyMap<String, Long>()) }
    var testing by remember { mutableStateOf(false) }
    var requestingNotificationPermission by remember { mutableStateOf(false) }
    var latencyJob by remember { mutableStateOf<Job?>(null) }
    var chosenTab by rememberSaveable { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    LaunchedEffect(subscriptionRefreshVersion, profileList, state) {
        if (subscriptionRefreshVersion > 0 && state == State.Disconnected && profileList.isNotEmpty() && !testing) {
            latencyJob?.cancel()
            testing = true
            latencyJob = scope.launch {
                try { latencies = measureTcpLatency(summaries) }
                finally { testing = false; latencyJob = null }
            }
        }
    }

    val linkedIds = links.values.flatten().toSet()
    val tab = chosenTab ?: if (selectedId != null && selectedId in linkedIds) 1 else 0
    val local = profileList.filterNot { it.id in linkedIds }.sortedBy { it.sortOrder }

    val connected = state == State.Connected
    val busy = state == State.Connecting || state == State.Disconnecting
    val cleanupRetry = connection.canRetryDisconnect
    val canConnect = profileList.any { it.id == selectedId }
    val status = when (state) {
        State.Disconnected -> if (canConnect) "Tap to connect" else "Select a server first"
        State.Connecting -> "Connecting…"
        State.Connected -> "Connected"
        State.Disconnecting -> "Disconnecting…"
        is State.Failed -> if (cleanupRetry) "Tap to retry cleanup" else "Connection failed • tap to retry"
    }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Box(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                Text("Nexo", Modifier.align(Alignment.Center), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                CircleIconButton(R.drawable.ic_plus, "Add profile", onAddProfile, Modifier.align(Alignment.CenterEnd))
            }
        }
        item {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                ConnectionTimer(connectedSince)
                PowerButton(
                    connected = connected,
                    busy = busy,
                    enabled = !busy && !requestingNotificationPermission && (connected || cleanupRetry || canConnect),
                    reduceMotion = reduceMotion,
                    description = if (connected) "Disconnect" else "Connect",
                ) {
                    if (haptics) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    if (connected) connection.disconnect() else {
                        requestingNotificationPermission = true
                        scope.launch {
                            try {
                                requestNotificationPermission()
                                connection.connect()
                            } finally {
                                requestingNotificationPermission = false
                            }
                        }
                    }
                }
                val statusColor = when {
                    connected -> NexoConnected
                    state is State.Failed -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Surface(shape = CircleShape, color = statusColor.copy(alpha = 0.12f)) {
                    Text(status, Modifier.padding(horizontal = 18.dp, vertical = 8.dp), color = statusColor, style = MaterialTheme.typography.labelLarge)
                }
                (message ?: migrationRecoveryMessage)?.let {
                    Text(it, Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item { SegmentedTabs(listOf("Local Profiles", "Subscriptions"), tab) { chosenTab = it } }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(
                    // A test made while connected would go through the tunnel and mislead.
                    enabled = (testing || (state == State.Disconnected && summaries.isNotEmpty())),
                    onClick = {
                        if (testing) {
                            latencyJob?.cancel()
                            latencyJob = null
                            testing = false
                        } else {
                            testing = true
                            latencyJob = scope.launch {
                                try { latencies = measureTcpLatency(summaries) }
                                finally { testing = false; latencyJob = null }
                            }
                        }
                    },
                ) { Text(if (testing) "Cancel test" else "Test TCP ping") }
                TextButton(onClick = if (tab == 0) onManageProfiles else onOpenSubscriptions) { Text("Manage") }
            }
        }
        val row: @Composable (ProfileReference) -> Unit = { profile ->
            ProfileRow(
                profile = profile,
                summary = summaries[profile.id],
                selected = profile.id == selectedId,
                latencyMillis = latencies[profile.id],
                // Switching servers while a tunnel is up would not affect it, so it is blocked.
                onClick = { if (!connected && !busy) scope.launch { runCatching { onSelectProfile(profile.id) } } },
                onEdit = { onEditProfile(profile.id) },
            )
        }
        if (tab == 0) {
            if (local.isEmpty()) item { EmptyHint("No local profiles. Tap + to import one.") }
            else items(local, key = { it.id }) { GlassCard { row(it) } }
        } else {
            if (sourceList.isEmpty()) item { EmptyHint("No subscriptions yet. Tap Manage to add one.") }
            sourceList.forEach { source ->
                val members = profileList.filter { it.id in links[source.id].orEmpty() }.sortedBy { it.sortOrder }
                item(key = "source-${source.id}") {
                    Text("${source.displayName} • ${members.size}", style = MaterialTheme.typography.titleMedium)
                }
                items(members, key = { "${source.id}-${it.id}" }) { GlassCard { row(it) } }
            }
        }
        item { Box(Modifier.size(8.dp)) }
    }
}

@Composable
private fun ConnectionTimer(since: Long?) {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(since) {
        while (since != null) {
            now = SystemClock.elapsedRealtime()
            delay(1_000)
        }
    }
    val seconds = if (since == null) 0L else ((now - since) / 1_000).coerceAtLeast(0)
    Text("Connection Time", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(
        "%02d:%02d:%02d".format(java.util.Locale.US, seconds / 3600, seconds / 60 % 60, seconds % 60),
        style = MaterialTheme.typography.headlineLarge,
        fontWeight = FontWeight.Bold,
    )
}

@Composable
private fun EmptyHint(text: String) {
    GlassCard { Text(text, Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
}
