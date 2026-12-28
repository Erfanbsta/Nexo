package com.nexo.nativeapp

import kotlin.math.abs
import com.nexo.nativeapp.ui.components.NexoMotion
import com.nexo.nativeapp.ui.components.LocalScreenInsets
import com.nexo.nativeapp.domain.sortServers
import com.nexo.nativeapp.domain.ServerSort
import com.nexo.nativeapp.connection.PingSession
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.animation.core.Animatable
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nexo.nativeapp.ui.components.GroupedRow
import com.nexo.nativeapp.ui.components.NavRow
import com.nexo.nativeapp.data.NativeSubscriptionSourceRepository
import com.nexo.nativeapp.migration.NativeProfileImporter
import com.nexo.nativeapp.migration.NativeSubscriptionFetcher
import com.nexo.nativeapp.migration.NativeSubscriptionImporter
import com.nexo.nativeapp.ui.components.InsetDivider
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
import com.nexo.nativeapp.ui.components.PingTestButton
import com.nexo.nativeapp.ui.components.SegmentedTabs
import com.nexo.nativeapp.ui.theme.NexoConnected
import kotlinx.coroutines.CancellationException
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
    pingSession: PingSession,
    serverSort: Flow<String?>,
    hapticsEnabled: Flow<Boolean>,
    reduceMotionEnabled: Flow<Boolean>,
    connection: ConnectionController,
    requestNotificationPermission: suspend () -> Unit,
    importer: NativeProfileImporter,
    subscriptionImporter: NativeSubscriptionImporter,
    subscriptionSources: NativeSubscriptionSourceRepository,
    subscriptionUserAgent: Flow<String?>,
    migrationRecoveryMessage: String?,
    onSelectProfile: suspend (String) -> Unit,
    onImportManually: () -> Unit,
    onEditProfile: (String) -> Unit,
    onExportProfiles: suspend (List<String>) -> List<String>,
    onDeleteProfiles: suspend (List<String>) -> Unit,
    forceReduceMotion: Boolean = false,
) {
    val profileList by profiles.collectAsState(initial = emptyList())
    val selectedId by selectedProfileId.collectAsState(initial = null)
    val sourceList by sources.collectAsState(initial = emptyList())
    val links by sourceLinks.collectAsState(initial = emptyMap())
    val haptics by hapticsEnabled.collectAsState(initial = true)
    val reduceMotionPreference by reduceMotionEnabled.collectAsState(initial = false)
    val reduceMotion = reduceMotionPreference || forceReduceMotion
    val state by connection.state.collectAsState()
    val connectedSince by connection.connectedSince.collectAsState()
    val message by connection.message.collectAsState()
    val summaries = rememberProfileSummaries(profileList, cipher)
    val ping by pingSession.state.collectAsState()
    val latencies = ping.latencies
    val testing = ping.testing
    val sortKey by serverSort.collectAsState(initial = null)
    val sort = ServerSort.fromKey(sortKey)
    val insets = LocalScreenInsets.current
    var requestingNotificationPermission by remember { mutableStateOf(false) }
    var chosenTab by rememberSaveable { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    var subscriptionRefreshVersion by remember { mutableStateOf(0) }
    fun runPingTest() = pingSession.test(profileList)
    LaunchedEffect(subscriptionRefreshVersion, summaries, state) {
        if (subscriptionRefreshVersion > 0 && state == State.Disconnected && profileList.isNotEmpty() && !testing) {
            runPingTest()
        }
    }
    val userAgent by subscriptionUserAgent.collectAsState(initial = null)
    var menuOpen by remember { mutableStateOf(false) }
    var importMessage by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var profileSelectionError by remember { mutableStateOf(false) }
    val subscriptions = rememberSubscriptionActions(
        subscriptionSources,
        remember { NativeSubscriptionFetcher() },
        subscriptionImporter,
        userAgent,
        onRefreshed = { subscriptionRefreshVersion++ },
    )
    val imports = rememberImportActions(
        importer,
        subscriptionImporter,
        onSubscriptionUrl = { url ->
            chosenTab = 1
            subscriptions.addFromClipboard(url)
        },
    ) { text, success ->
        if (success) chosenTab = 0
        importMessage = text to success
    }

    val linkedIds = links.values.flatten().toSet()
    val tab = chosenTab ?: if (selectedId != null && selectedId in linkedIds) 1 else 0
    val local = sortServers(profileList.filterNot { it.id in linkedIds }, sort, ping.completed)

    // Long-press selection; it is active while at least one server is checked.
    var checkedIds by rememberSaveable { mutableStateOf(listOf<String>()) }
    val visibleIds = if (tab == 0) {
        local.map { it.id }
    } else {
        val known = profileList.map { it.id }.toSet()
        sourceList.flatMap { links[it.id].orEmpty() }.filter { it in known }.distinct()
    }
    // Ignore ids that were deleted or are on the other tab.
    val checked = checkedIds.filter { it in visibleIds }
    val selecting = checked.isNotEmpty()
    fun toggle(id: String) {
        checkedIds = if (id in checked) checked - id else checked + id
    }
    BackHandler(enabled = selecting) { checkedIds = emptyList() }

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

    importMessage?.let { (text, success) ->
        AlertDialog(
            onDismissRequest = { importMessage = null },
            title = { Text(if (success) "Import complete" else "Import failed") },
            text = { Text(text) },
            confirmButton = { TextButton(onClick = { importMessage = null }) { Text("OK") } },
        )
    }

    if (profileSelectionError) {
        AlertDialog(
            onDismissRequest = { profileSelectionError = false },
            title = { Text("Could not select server") },
            text = { Text("Nexo could not update the selected server. Please try again.") },
            confirmButton = { TextButton(onClick = { profileSelectionError = false }) { Text("OK") } },
        )
    }

    if (menuOpen) {
        AddMenu(
            onDismiss = { menuOpen = false },
            entries = listOf(
                Triple(R.drawable.ic_clipboard, "Paste from clipboard") { imports.pasteClipboard() },
                Triple(R.drawable.ic_qr, "Scan QR code") { imports.scanQr() },
                Triple(R.drawable.ic_cloud, "Add subscription") {
                    chosenTab = 1
                    subscriptions.add()
                },
                Triple(R.drawable.ic_file, "Open file") { imports.openFile() },
                Triple(R.drawable.ic_edit, "Import manually") { onImportManually() },
            ),
        )
    }

    fun switchTab(next: Int) {
        if (next == tab) return
        checkedIds = emptyList()
        chosenTab = next
    }
    // Rows of the newly chosen tab glide in from its side.
    val tabSlide = remember { Animatable(0f) }
    var shownTab by remember { mutableStateOf(tab) }
    LaunchedEffect(tab) {
        if (shownTab != tab) {
            val from = if (tab > shownTab) 1f else -1f
            shownTab = tab
            if (!reduceMotion) {
                tabSlide.snapTo(from)
                tabSlide.animateTo(0f, tween(NexoMotion.DURATION, easing = NexoMotion.Easing))
            }
        }
    }
    val slideIn = Modifier.graphicsLayer {
        translationX = tabSlide.value * size.width * 0.35f
        alpha = 1f - abs(tabSlide.value)
    }
    Box(Modifier.fillMaxSize()) {
    LazyColumn(
        modifier = Modifier.fillMaxSize()
            .pointerInput(Unit) {
                var dragged = 0f
                detectHorizontalDragGestures(
                    onDragStart = { dragged = 0f },
                    onDragEnd = {
                        val threshold = 72.dp.toPx()
                        // Only state is written here, so this long-lived gesture never reads stale values.
                        if (abs(dragged) > threshold) {
                            checkedIds = emptyList()
                            chosenTab = if (dragged < 0) 1 else 0
                        }
                    },
                ) { _, amount -> dragged += amount }
            }
            .padding(horizontal = 18.dp),
        // Leave room to scroll the last rows above the selection panel.
        contentPadding = PaddingValues(top = insets.top, bottom = insets.bottom + if (selecting) 180.dp else 28.dp),
    ) {
        item {
            Box(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                Text("Nexo", Modifier.align(Alignment.Center), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Box(Modifier.align(Alignment.CenterStart)) {
                    PingTestButton(
                        onClick = {
                            if (!testing && state == State.Disconnected && summaries.isNotEmpty()) runPingTest()
                        },
                        enabled = !testing && state == State.Disconnected && summaries.isNotEmpty(),
                        loading = testing,
                        reduceMotion = reduceMotion,
                    )
                }
                Box(Modifier.align(Alignment.CenterEnd)) {
                    CircleIconButton(
                        R.drawable.ic_plus,
                        if (menuOpen) "Close add menu" else "Add",
                        { menuOpen = !menuOpen },
                        rotationDegrees = if (menuOpen) 45f else 0f,
                        reduceMotion = reduceMotion,
                    )
                }
            }
        }
        item {
            Column(Modifier.fillMaxWidth().padding(bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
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
                    AnimatedContent(
                        targetState = if (connected) "● $status" else status,
                        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                        label = "connection-status",
                    ) { animatedStatus ->
                        Text(animatedStatus, Modifier.padding(horizontal = 18.dp, vertical = 8.dp), color = statusColor, style = MaterialTheme.typography.labelLarge)
                    }
                }
                (message ?: migrationRecoveryMessage)?.let {
                    Text(it, Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item {
            SegmentedTabs(
                listOf("Local Profiles", "Subscriptions"),
                tab,
                { switchTab(it) },
                icons = listOf(R.drawable.ic_list, R.drawable.ic_cloud),
                reduceMotion = reduceMotion,
            )
        }
        val row: @Composable (ProfileReference, Int, Int, Modifier) -> Unit = { profile, index, count, itemModifier ->
            GroupedRow(index, count, itemModifier.then(slideIn)) {
                ProfileRow(
                    profile = profile,
                    summary = summaries[profile.id],
                    selected = profile.id == selectedId,
                    latencyMillis = latencies[profile.id],
                    // Switching servers while a tunnel is up would not affect it, so it is blocked.
                    reduceMotion = reduceMotion,
                    selectionMode = selecting,
                    checked = profile.id in checked,
                    onLongClick = { if (profile.id !in checked) toggle(profile.id) },
                    onClick = {
                        if (selecting) toggle(profile.id)
                        else if (!connected && !busy) scope.launch {
                            try {
                                onSelectProfile(profile.id)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                profileSelectionError = true
                            }
                        }
                    },
                    onEdit = { onEditProfile(profile.id) },
                    pending = testing && profile.id !in latencies,
                )
            }
        }
        if (testing) {
            item(key = "ping-progress") {
                val done = latencies.size.coerceAtMost(ping.total)
                Column(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 12.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Testing ping…", style = MaterialTheme.typography.labelMedium)
                        Text("$done of $ping.total", style = MaterialTheme.typography.labelMedium)
                    }
                    LinearProgressIndicator(
                        progress = { if (ping.total == 0) 0f else done.toFloat() / ping.total },
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    )
                }
            }
        }
        item { Box(Modifier.size(12.dp)) }
        if (tab == 0) {
            if (local.isEmpty()) item {
                GlassCard {
                    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("No local servers yet", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Import a link, scan a QR code, paste from clipboard or open a file using the + menu.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(onClick = onImportManually) { Text("Import first server") }
                    }
                }
            }
            itemsIndexed(local, key = { _, it -> it.id }) { index, profile -> row(profile, index, local.size, Modifier.animateItem()) }
        } else {
            subscriptions.status?.let { text ->
                item { Text(text, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
            }
            if (sourceList.isEmpty()) item { EmptyHint("No subscriptions yet. Tap Add subscription.") }
            sourceList.forEach { source ->
                val members = sortServers(profileList.filter { it.id in links[source.id].orEmpty() }, sort, ping.completed)
                item(key = "source-${source.id}") {
                    GroupedRow(0, members.size + 1, slideIn) { SourceHeader(source, members.size, subscriptions) }
                }
                itemsIndexed(members, key = { _, it -> "${source.id}-${it.id}" }) { index, profile ->
                    row(profile, index + 1, members.size + 1, Modifier.animateItem())
                }
            }
        }
        item { Box(Modifier.size(8.dp)) }
    }
    if (selecting) {
        ProfileSelectionPanel(
            selected = checked,
            selectableCount = visibleIds.size,
            onSelectAll = { checkedIds = visibleIds },
            onClear = { checkedIds = emptyList() },
            onExport = onExportProfiles,
            onDelete = onDeleteProfiles,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = insets.bottom),
        )
    }
    }
}

/** Add-server menu over a dimmed screen, anchored under the + button. */
@Composable
private fun AddMenu(onDismiss: () -> Unit, entries: List<Triple<Int, String, () -> Unit>>) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier.fillMaxSize()
                .clickable(interactionSource = null, indication = null, onClickLabel = "Close add menu", onClick = onDismiss)
                .statusBarsPadding()
                .padding(start = 18.dp, end = 18.dp, top = 64.dp),
            contentAlignment = Alignment.TopEnd,
        ) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                shadowElevation = 8.dp,
                modifier = Modifier.widthIn(max = 270.dp),
            ) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    entries.forEachIndexed { index, (icon, label, action) ->
                        NavRow(icon, label, onClick = { onDismiss(); action() }, chevron = false)
                        if (index < entries.lastIndex) InsetDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun SourceHeader(source: NativeSubscriptionSource, serverCount: Int, actions: SubscriptionActions) {
    val updated = source.lastFetchAtMillis?.let {
        java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
            .format(java.util.Date(it))
    }
    val failed = source.lastFetchStatus?.startsWith("ERROR:") == true
    var moreOpen by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f))
            .padding(top = 8.dp, bottom = 8.dp, start = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(source.displayName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val state = when {
                updated == null -> "Never updated"
                failed -> "Update failed $updated"
                else -> "Updated $updated"
            }
            Text(
                "$serverCount servers • $state",
                style = MaterialTheme.typography.bodySmall,
                color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = { actions.refresh(source) }, enabled = !actions.busy) { Text("Update") }
        Box {
            IconButton(onClick = { moreOpen = true }, enabled = !actions.busy) {
                Icon(painterResource(R.drawable.ic_more), "More actions for ${source.displayName}", Modifier.size(20.dp))
            }
            DropdownMenu(expanded = moreOpen, onDismissRequest = { moreOpen = false }) {
                DropdownMenuItem(text = { Text("Edit") }, onClick = { moreOpen = false; actions.edit(source) })
                DropdownMenuItem(text = { Text("Delete") }, onClick = { moreOpen = false; actions.delete(source) })
            }
        }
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
    AnimatedContent(
        targetState = "%02d:%02d:%02d".format(java.util.Locale.US, seconds / 3600, seconds / 60 % 60, seconds % 60),
        transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(100)) },
        label = "connection-timer",
    ) { time ->
        Text(time, style = MaterialTheme.typography.headlineLarge)
    }
}

@Composable
private fun EmptyHint(text: String) {
    GlassCard { Text(text, Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
}
