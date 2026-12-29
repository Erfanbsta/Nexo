package com.nexo.nativeapp

import com.nexo.nativeapp.ui.components.LocalScreenInsets
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import com.nexo.nativeapp.ui.components.NexoDialog
import com.nexo.nativeapp.ui.components.DialogConfirm
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.nexo.nativeapp.domain.ProfileReference
import com.nexo.nativeapp.domain.filterAndSortProfiles
import com.nexo.nativeapp.security.ProfilePayloadCipher
import com.nexo.nativeapp.ui.components.BackHeader
import com.nexo.nativeapp.ui.components.GroupedRow
import com.nexo.nativeapp.ui.components.NexoTextField
import com.nexo.nativeapp.ui.components.PrimaryButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/** Search, select and reorder profiles. Per-profile actions live on the Edit server screen. */
@Composable
internal fun NativeProfilesScreen(
    profiles: Flow<List<ProfileReference>>,
    selectedProfileId: Flow<String?>,
    cipher: ProfilePayloadCipher,
    onSelectProfile: suspend (String) -> Unit,
    onImportProfile: () -> Unit,
    onImportLegacySnapshot: () -> Unit,
    onEditProfile: (String) -> Unit,
    onMoveProfile: suspend (String, Int) -> Unit,
    onDeleteProfiles: suspend (List<String>) -> Unit,
    onExportProfiles: suspend (List<String>) -> List<String>,
    onBack: () -> Unit,
) {
    val profileList by profiles.collectAsState(initial = emptyList())
    val selectedId by selectedProfileId.collectAsState(initial = null)
    val summaries = rememberProfileSummaries(profileList, cipher)
    val scope = rememberCoroutineScope()
    var search by rememberSaveable { mutableStateOf("") }
    var sortByName by rememberSaveable { mutableStateOf(false) }
    var reordering by rememberSaveable { mutableStateOf(false) }
    var checkedIds by rememberSaveable { mutableStateOf(listOf<String>()) }
    var error by remember { mutableStateOf<String?>(null) }
    val visible = remember(profileList, search, sortByName) {
        filterAndSortProfiles(profileList, search, sortByName)
    }

    val checked = checkedIds.filter { id -> visible.any { it.id == id } }
    val selecting = checked.isNotEmpty()
    fun toggle(id: String) {
        checkedIds = if (id in checked) checked - id else checked + id
    }
    BackHandler(enabled = selecting) { checkedIds = emptyList() }

    fun attempt(block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = "Please try again."
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp),
        contentPadding = PaddingValues(
            top = LocalScreenInsets.current.top + 16.dp,
            bottom = LocalScreenInsets.current.bottom + if (selecting) 180.dp else 28.dp,
        ),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                BackHeader({ if (selecting) checkedIds = emptyList() else onBack() }, "Profiles")
                NexoTextField(search, { search = it.take(120) }, "Search profiles and groups")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { sortByName = !sortByName; reordering = false }) {
                        Text(if (sortByName) "Sorted A–Z" else "Custom order")
                    }
                    TextButton(onClick = { reordering = !reordering }, enabled = !sortByName) {
                        Text(if (reordering) "Done" else "Reorder")
                    }
                }
            }
        }
        if (visible.isEmpty()) {
            item {
                Text(
                    if (profileList.isEmpty()) "No profiles yet." else "No profiles match “$search”.",
                    Modifier.padding(vertical = 16.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        itemsIndexed(visible, key = { _, it -> it.id }) { index, profile ->
            GroupedRow(index, visible.size, Modifier.animateItem()) {
                ProfileRow(
                    profile = profile,
                    summary = summaries[profile.id],
                    selected = profile.id == selectedId,
                    selectionMode = selecting,
                    checked = profile.id in checked,
                    onLongClick = { if (profile.id !in checked) toggle(profile.id) },
                    latencyMillis = null,
                    onClick = { if (selecting) toggle(profile.id) else attempt { onSelectProfile(profile.id) } },
                    onEdit = { onEditProfile(profile.id) },
                    detail = profile.groupName?.takeIf(String::isNotBlank),
                    trailing = if (reordering && !sortByName) {
                        {
                            Row {
                                MoveButton(R.drawable.ic_up, "Move ${profile.displayName} up") { attempt { onMoveProfile(profile.id, -1) } }
                                MoveButton(R.drawable.ic_down, "Move ${profile.displayName} down") { attempt { onMoveProfile(profile.id, 1) } }
                            }
                        }
                    } else null,
                )
            }
        }
        item {
            Column(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "Selecting or editing a server here does not change a VPN tunnel that is already running.",
                    Modifier.padding(start = 6.dp, end = 6.dp, bottom = 12.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                PrimaryButton("Add profile", onImportProfile)
                Box { TextButton(onClick = onImportLegacySnapshot) { Text("Migrate old data") } }
            }
        }
    }

    if (selecting) {
        ProfileSelectionPanel(
            selected = checked,
            selectableCount = visible.size,
            onSelectAll = { checkedIds = visible.map { it.id } },
            onClear = { checkedIds = emptyList() },
            onExport = onExportProfiles,
            onDelete = onDeleteProfiles,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = LocalScreenInsets.current.bottom),
        )
    }
    }

    error?.let { message ->
        NexoDialog(
            onDismissRequest = { error = null },
            title = { Text("Profile action failed") },
            text = { Text(message) },
            confirmButton = { DialogConfirm(onClick = { error = null }) { Text("OK") } },
        )
    }
}

@Composable
private fun MoveButton(icon: Int, description: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(painterResource(icon), description, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
    }
}
