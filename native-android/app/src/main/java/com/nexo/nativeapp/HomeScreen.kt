package com.nexo.nativeapp

import com.nexo.nativeapp.ui.components.NexoMenuItem
import com.nexo.nativeapp.ui.components.NexoMenu
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.geometry.Rect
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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.plus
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import com.nexo.nativeapp.ui.components.NexoDialog
import com.nexo.nativeapp.ui.components.DialogConfirm
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.background
import com.nexo.nativeapp.ui.components.GroupedRow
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.input.nestedscroll.nestedScroll
import com.nexo.nativeapp.ui.components.SyncButton
import com.nexo.nativeapp.ui.components.NexoMessages
import com.nexo.nativeapp.ui.components.alive
import com.nexo.nativeapp.ui.components.rememberListLife
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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
    onSelectProfile: suspend (String) -> Unit,
    onImportManually: () -> Unit,
    onEditProfile: (String) -> Unit,
    onExportProfiles: suspend (List<String>) -> List<String>,
    onDeleteProfiles: suspend (List<String>) -> Unit,
    forceReduceMotion: Boolean = false,
    onTabBarScrollingChanged: (Boolean) -> Unit = {},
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
    var profileQuery by rememberSaveable { mutableStateOf("") }
    var profileSearchExpanded by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val hapticContext = LocalContext.current.applicationContext
    val latestHaptics = rememberUpdatedState(haptics)

    // Emit one light confirmation when a ping batch finishes or the VPN becomes connected.
    // Seed from the current state so restoring an already-running session does not vibrate.
    var connectionWasConnected by remember { mutableStateOf(state == State.Connected) }
    LaunchedEffect(state) {
        val connectedNow = state == State.Connected
        if (connectedNow && !connectionWasConnected && latestHaptics.value) {
            NexoHaptics.tick(hapticContext)
        }
        connectionWasConnected = connectedNow
    }
    var pingBatchWasRunning by remember { mutableStateOf(false) }
    var pingCancelledByUser by remember { mutableStateOf(false) }
    LaunchedEffect(testing) {
        if (testing) {
            pingBatchWasRunning = true
        } else if (pingBatchWasRunning) {
            // Give one subtle confirmation only after the entire ping batch has finished.
            if (latestHaptics.value && !pingCancelledByUser) NexoHaptics.tick(hapticContext)
            pingCancelledByUser = false
            pingBatchWasRunning = false
        }
    }

    var refreshedSubscriptionId by remember { mutableStateOf<String?>(null) }
    fun runPingTest(targets: List<ProfileReference> = profileList) = pingSession.toggleTest(targets)
    LaunchedEffect(refreshedSubscriptionId, links, state, testing, profileList, summaries) {
        val sourceId = refreshedSubscriptionId ?: return@LaunchedEffect
        if (state != State.Disconnected) {
            refreshedSubscriptionId = null
        } else if (!testing) {
            val ids = links[sourceId].orEmpty()
            val sourceProfiles = profileList.filter { it.id in ids }
            // Links, rows and summaries load separately; wait until the new configs are all readable.
            if (sourceProfiles.isNotEmpty() && sourceProfiles.all { it.id in summaries }) {
                refreshedSubscriptionId = null
                runPingTest(sourceProfiles)
            }
        }
    }
    var collapsedSourceIds by rememberSaveable { mutableStateOf(emptySet<String>()) }
    val userAgent by subscriptionUserAgent.collectAsState(initial = null)
    var menuOpen by remember { mutableStateOf(false) }
    var importMessage by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var profileSelectionError by remember { mutableStateOf(false) }
    val subscriptions = rememberSubscriptionActions(
        subscriptionSources,
        remember { NativeSubscriptionFetcher() },
        subscriptionImporter,
        userAgent,
        selectedId,
        onRefreshed = { sourceId -> refreshedSubscriptionId = sourceId },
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
    // Sorting is redone only when the list or the order changes, not on every ping reply.
    val local = remember(profileList, links, sort, ping.completed) {
        sortServers(profileList.filterNot { it.id in linkedIds }, sort, ping.completed)
    }
    val membersBySource = remember(profileList, links, sort, ping.completed) {
        links.mapValues { (_, ids) -> sortServers(profileList.filter { it.id in ids }, sort, ping.completed) }
    }
    val normalizedProfileQuery = profileQuery.trim()
    fun matchesProfile(profile: ProfileReference): Boolean = normalizedProfileQuery.isEmpty() ||
        profile.displayName.contains(normalizedProfileQuery, ignoreCase = true) ||
        profile.groupName.orEmpty().contains(normalizedProfileQuery, ignoreCase = true) ||
        profile.protocol.contains(normalizedProfileQuery, ignoreCase = true)
    val filteredLocal = remember(local, normalizedProfileQuery) {
        if (normalizedProfileQuery.isEmpty()) local else local.filter(::matchesProfile)
    }
    val filteredMembersBySource = remember(membersBySource, normalizedProfileQuery) {
        if (normalizedProfileQuery.isEmpty()) membersBySource
        else membersBySource.mapValues { (_, members) -> members.filter(::matchesProfile) }
    }

    // Long-press selection; it is active while at least one server is checked.
    var checkedIds by rememberSaveable { mutableStateOf(listOf<String>()) }
    val visibleIds = if (tab == 0) {
        filteredLocal.map { it.id }
    } else {
        sourceList.flatMap { filteredMembersBySource[it.id].orEmpty() }.map { it.id }.distinct()
    }
    // Ignore ids that were deleted or are on the other tab.
    val checked = checkedIds.filter { it in visibleIds }
    val selecting = checked.isNotEmpty()
    val failedCurrentTabIds = if (testing) emptyList() else visibleIds.filter { ping.latencies[it] == -1L }
    fun toggle(id: String) {
        checkedIds = if (id in checked) checked - id else checked + id
    }
    BackHandler(enabled = selecting) { checkedIds = emptyList() }

    val connected = state == State.Connected
    val busy = state == State.Connecting || state == State.Disconnecting
    val cleanupRetry = connection.canRetryDisconnect
    val canConnect = profileList.any { it.id == selectedId }
    val status = when (state) {
        State.Disconnected -> if (canConnect) "Tap to connect" else "Select a config first"
        State.Connecting -> "Connecting…"
        State.Connected -> "Connected"
        State.Disconnecting -> "Disconnecting…"
        is State.Failed -> if (cleanupRetry) "Tap to retry cleanup" else "Connection failed • tap to retry"
    }

    importMessage?.let { (text, success) ->
        NexoDialog(
            onDismissRequest = { importMessage = null },
            title = { Text(if (success) "Import complete" else "Import failed") },
            text = { Text(text) },
            confirmButton = { DialogConfirm(onClick = { importMessage = null }) { Text("OK") } },
        )
    }

    if (profileSelectionError) {
        NexoDialog(
            onDismissRequest = { profileSelectionError = false },
            title = { Text("Could not select config") },
            text = { Text("Nexo could not update the selected configuration. Please try again.") },
            confirmButton = { DialogConfirm(onClick = { profileSelectionError = false }) { Text("OK") } },
        )
    }

    var addAnchor by remember { mutableStateOf(Rect.Zero) }
    if (menuOpen) {
        NexoMenu(
            anchor = addAnchor,
            onDismiss = { menuOpen = false },
            items = listOf(
                NexoMenuItem(R.drawable.ic_clipboard, "Paste from clipboard") { imports.pasteClipboard() },
                NexoMenuItem(R.drawable.ic_qr, "Scan QR code") { imports.scanQr() },
                NexoMenuItem(R.drawable.ic_cloud, "Add subscription") {
                    chosenTab = 1
                    subscriptions.add()
                },
                NexoMenuItem(R.drawable.ic_file, "Open file") { imports.openFile() },
                NexoMenuItem(R.drawable.ic_edit, "Import manually") { onImportManually() },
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
    val listState = rememberLazyListState()
    LaunchedEffect(listState.isScrollInProgress) { onTabBarScrollingChanged(listState.isScrollInProgress) }
    val life = rememberListLife(listState, reduceMotion)
    // The gesture block is created once, so it must reach the latest tab state through this.
    val swipeTo by rememberUpdatedState<(Int) -> Unit>({ switchTab(it) })
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize()
                .pointerInput(Unit) {
                    var dragged = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { dragged = 0f },
                        onDragEnd = {
                            if (abs(dragged) > 72.dp.toPx()) swipeTo(if (dragged < 0) 1 else 0)
                        },
                    ) { _, amount -> dragged += amount }
                }
                .padding(horizontal = 18.dp)
                .padding(top = insets.top)
        ) {
            Box(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                Text("Nexo", Modifier.align(Alignment.Center), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Box(Modifier.align(Alignment.CenterStart)) {
                    PingTestButton(
                        onClick = {
                            if (testing) {
                                if (!ping.cancelling) {
                                    pingCancelledByUser = true
                                    if (haptics) NexoHaptics.tick(hapticContext)
                                    runPingTest()
                                }
                            } else if (state == State.Disconnected && summaries.isNotEmpty()) {
                                runPingTest()
                            }
                        },
                        enabled = (!ping.cancelling && (testing || state == State.Disconnected)) && summaries.isNotEmpty(),
                        loading = testing && !ping.cancelling,
                        reduceMotion = reduceMotion,
                    )
                }
                Box(
                    Modifier.align(Alignment.CenterEnd)
                        .onGloballyPositioned { addAnchor = Rect(it.positionOnScreen(), it.size.toSize()) },
                ) {
                    CircleIconButton(
                        R.drawable.ic_plus,
                        if (menuOpen) "Close add menu" else "Add",
                        { menuOpen = !menuOpen },
                        rotationDegrees = if (menuOpen) 45f else 0f,
                        reduceMotion = reduceMotion,
                    )
                }
            }
            Column(Modifier.fillMaxWidth().padding(bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                ConnectionTimer(connectedSince)
                PowerButton(
                    connected = connected,
                    busy = busy,
                    enabled = !busy && !requestingNotificationPermission && (connected || cleanupRetry || canConnect),
                    reduceMotion = reduceMotion,
                    description = if (connected) "Disconnect" else "Connect",
                ) {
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
                message?.let {
                    Text(it, Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
            SegmentedTabs(
                listOf("Local Configs", "Subscriptions"),
                tab,
                { switchTab(it) },
                icons = listOf(R.drawable.ic_list, R.drawable.ic_cloud),
                reduceMotion = reduceMotion,
            )
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth().weight(1f).nestedScroll(life.scrollConnection),
                contentPadding = PaddingValues(bottom = insets.bottom + if (selecting) 180.dp else 28.dp),
            ) {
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
                        else if (connected || busy) {
                            NexoMessages.show("Disconnect to switch configs")
                        } else scope.launch {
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
        item(key = "profile-search") {
            GlassCard {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    IconButton(
                        onClick = {
                            if (profileSearchExpanded || profileQuery.isNotEmpty()) {
                                profileSearchExpanded = false
                                profileQuery = ""
                            } else {
                                profileSearchExpanded = true
                            }
                        },
                        modifier = Modifier
                            .size(40.dp)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f), CircleShape),
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_search),
                            contentDescription = if (profileSearchExpanded) "Close profile search" else "Search profiles",
                            modifier = Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                    AnimatedVisibility(
                        visible = profileSearchExpanded || profileQuery.isNotEmpty(),
                        enter = if (reduceMotion) androidx.compose.animation.EnterTransition.None else
                            expandHorizontally(tween(NexoMotion.DURATION, easing = NexoMotion.Easing)) + fadeIn(tween(NexoMotion.DURATION, easing = NexoMotion.Easing)),
                        exit = if (reduceMotion) androidx.compose.animation.ExitTransition.None else
                            shrinkHorizontally(tween(NexoMotion.DURATION, easing = NexoMotion.Easing)) + fadeOut(tween(NexoMotion.DURATION, easing = NexoMotion.Easing)),
                        modifier = Modifier.weight(1f),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(Modifier.weight(1f)) {
                                if (profileQuery.isEmpty()) {
                                    Text(
                                        "Search profiles by name, group or protocol",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                                BasicTextField(
                                    value = profileQuery,
                                    onValueChange = { profileQuery = it.take(120) },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                                        color = MaterialTheme.colorScheme.onSurface,
                                    ),
                                )
                            }
                            if (profileQuery.isNotEmpty()) {
                                TextButton(onClick = { profileQuery = "" }) { Text("Clear") }
                            }
                        }
                    }
                    if (!selecting && failedCurrentTabIds.isNotEmpty()) {
                        TextButton(onClick = { checkedIds = failedCurrentTabIds }) {
                            Text("Select failed (${failedCurrentTabIds.size})")
                        }
                    }
                }
            }
        }
        item { Box(Modifier.size(12.dp)) }
        if (tab == 1 && sourceList.isNotEmpty()) item(key = "subscription-collapse-all") {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), horizontalArrangement = Arrangement.End) {
                if (sourceList.size > 1) {
                    TextButton(enabled = !subscriptions.busy, onClick = { subscriptions.refreshAll(sourceList) }) {
                        Text("Update all")
                    }
                }
                TextButton(onClick = {
                    collapsedSourceIds = if (collapsedSourceIds.containsAll(sourceList.map { it.id })) emptySet() else sourceList.map { it.id }.toSet()
                }) {
                    Text(if (collapsedSourceIds.containsAll(sourceList.map { it.id })) "Expand all subscriptions" else "Collapse all subscriptions")
                }
            }
        }
        if (tab == 0) {
            if (filteredLocal.isEmpty()) item {
                GlassCard {
                    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            if (normalizedProfileQuery.isEmpty()) "No local configs yet" else "No matching local configs",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            if (normalizedProfileQuery.isEmpty())
                                "Import a link, scan a QR code, paste from clipboard or open a file using the + menu."
                            else "Try another name, group or protocol.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (normalizedProfileQuery.isEmpty()) {
                            TextButton(onClick = onImportManually) { Text("Add config manually") }
                        }
                    }
                }
            }
            itemsIndexed(filteredLocal, key = { _, it -> it.id }) { index, profile -> row(profile, index, filteredLocal.size, Modifier.animateItem().alive(life, profile.id)) }
        } else {
            if (sourceList.isEmpty()) item { EmptyHint("No subscriptions yet. Tap Add subscription.") }
            else if (normalizedProfileQuery.isNotEmpty() && filteredMembersBySource.values.all { it.isEmpty() }) {
                item { EmptyHint("No matching subscription profiles. Try another name, group or protocol.") }
            }
            sourceList.filter { normalizedProfileQuery.isEmpty() || filteredMembersBySource[it.id].orEmpty().isNotEmpty() }.forEach { source ->
                val members = filteredMembersBySource[source.id].orEmpty()
                val expanded = source.id !in collapsedSourceIds
                item(key = "source-${source.id}") {
                    GroupedRow(0, members.size + 1, Modifier.alive(life, "source-${source.id}").then(slideIn)) {
                        SourceHeader(source, members.size, subscriptions, reduceMotion, expanded) {
                            collapsedSourceIds = if (expanded) collapsedSourceIds + source.id else collapsedSourceIds - source.id
                        }
                    }
                }
                itemsIndexed(members, key = { _, it -> "${source.id}-${it.id}" }) { index, profile ->
                    AnimatedVisibility(
                        visible = expanded,
                        enter = if (reduceMotion) androidx.compose.animation.EnterTransition.None else expandVertically(tween(NexoMotion.DURATION, easing = NexoMotion.Easing)),
                        exit = if (reduceMotion) androidx.compose.animation.ExitTransition.None else shrinkVertically(tween(NexoMotion.DURATION, easing = NexoMotion.Easing)),
                    ) {
                        row(profile, index + 1, members.size + 1, Modifier.animateItem().alive(life, "${source.id}-${profile.id}"))
                    }
                }
            }
        }
        item { Box(Modifier.size(8.dp)) }
    }
            }
        }

    if (selecting) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            ProfileSelectionPanel(
                selected = checked,
                selectableCount = visibleIds.size,
                onSelectAll = { checkedIds = visibleIds },
                onClear = { checkedIds = emptyList() },
                onExport = onExportProfiles,
                onDelete = onDeleteProfiles,
                modifier = Modifier.padding(bottom = insets.bottom),
            )
        }
    }
}

@Composable
private fun SourceHeader(
    source: NativeSubscriptionSource,
    serverCount: Int,
    actions: SubscriptionActions,
    reduceMotion: Boolean,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
) {
    val updated = source.lastFetchAtMillis?.let {
        java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(it))
    }
    val failed = source.lastFetchStatus?.startsWith("ERROR:") == true
    var moreOpen by remember { mutableStateOf(false) }
    var moreAnchor by remember { mutableStateOf(Rect.Zero) }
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
                else -> "Updated at $updated"
            }
            Text(
                "$serverCount ${if (serverCount == 1) "config" else "configs"} • $state",
                style = MaterialTheme.typography.bodySmall,
                color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onToggleExpanded, modifier = Modifier.size(42.dp)) {
            Icon(
                painterResource(R.drawable.ic_chevron),
                if (expanded) "Collapse ${source.displayName}" else "Expand ${source.displayName}",
                Modifier.size(20.dp).graphicsLayer { rotationZ = if (expanded) 90f else 0f },
            )
        }
        SyncButton(
            description = "Update ${source.displayName}",
            spinning = actions.refreshingId == source.id,
            enabled = !actions.busy,
            reduceMotion = reduceMotion,
            onClick = { actions.refresh(source) },
        )
        Box(Modifier.onGloballyPositioned { moreAnchor = Rect(it.positionOnScreen(), it.size.toSize()) }) {
            IconButton(onClick = { moreOpen = true }, enabled = !actions.busy) {
                Icon(painterResource(R.drawable.ic_more), "More actions for ${source.displayName}", Modifier.size(20.dp))
            }
            if (moreOpen) {
                NexoMenu(
                    anchor = moreAnchor,
                    onDismiss = { moreOpen = false },
                    items = listOf(
                        NexoMenuItem(R.drawable.ic_edit, "Edit") { actions.edit(source) },
                        NexoMenuItem(R.drawable.ic_trash, "Delete", destructive = true) { actions.delete(source) },
                    ),
                )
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
    Text(
        "%02d:%02d:%02d".format(java.util.Locale.US, seconds / 3600, seconds / 60 % 60, seconds % 60),
        style = MaterialTheme.typography.headlineLarge.copy(fontFeatureSettings = "tnum"),
    )
}

@Composable
private fun EmptyHint(text: String) {
    GlassCard { Text(text, Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
}
