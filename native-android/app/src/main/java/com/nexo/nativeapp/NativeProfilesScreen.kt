package com.nexo.nativeapp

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
import androidx.compose.material3.AlertDialog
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
    onShareProfiles: suspend (List<String>) -> String,
    onBack: () -> Unit,
) {
    val profileList by profiles.collectAsState(initial = emptyList())
    val selectedId by selectedProfileId.collectAsState(initial = null)
    val summaries = rememberProfileSummaries(profileList, cipher)
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    var search by rememberSaveable { mutableStateOf("") }
    var sortByName by rememberSaveable { mutableStateOf(false) }
    var reordering by rememberSaveable { mutableStateOf(false) }
    var selectionMode by rememberSaveable { mutableStateOf(false) }
    var selectedProfiles by rememberSaveable { mutableStateOf(setOf<String>()) }
    var confirmDelete by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val visible = remember(profileList, search, sortByName) {
        filterAndSortProfiles(profileList, search, sortByName)
    }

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

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp),
        contentPadding = PaddingValues(top = 16.dp, bottom = 28.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                BackHeader(onBack, if (selectionMode) "${selectedProfiles.size} selected" else "Profiles")
                NexoTextField(search, { search = it.take(120) }, "Search profiles and groups")
                if (selectionMode) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { selectedProfiles = visible.map { it.id }.toSet() }) { Text("Select all") }
                        TextButton(onClick = { selectedProfiles = emptySet(); selectionMode = false }) { Text("Cancel") }
                        TextButton(enabled = selectedProfiles.isNotEmpty(), onClick = { attempt { val shareText = onShareProfiles(selectedProfiles.toList()); context.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, shareText), "Share profiles")) } }) { Text("Share") }
                        TextButton(enabled = selectedProfiles.isNotEmpty(), onClick = { confirmDelete = true }) { Text("Delete") }
                    }
                } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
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
                    isMultiSelected = profile.id in selectedProfiles,
                    onLongClick = { selectionMode = true; selectedProfiles = selectedProfiles + profile.id },
                    latencyMillis = null,
                    onClick = { if (selectionMode) selectedProfiles = if (profile.id in selectedProfiles) selectedProfiles - profile.id else selectedProfiles + profile.id else attempt { onSelectProfile(profile.id) } },
                    onEdit = { onEditProfile(profile.id) },
                    detail = profile.groupName?.takeIf(String::isNotBlank),
                    trailing = if (selectionMode) null else if (reordering && !sortByName) {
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

    if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false }, title = { Text("Delete ${selectedProfiles.size} profiles?") }, text = { Text("This permanently removes the selected saved profiles. The active VPN tunnel is not changed.") }, confirmButton = { TextButton(onClick = { confirmDelete = false; attempt { onDeleteProfiles(selectedProfiles.toList()); selectedProfiles = emptySet(); selectionMode = false } }) { Text("Delete") } }, dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } })

    error?.let { message ->
        AlertDialog(
            onDismissRequest = { error = null },
            title = { Text("Profile action failed") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { error = null }) { Text("OK") } },
        )
    }
}

@Composable
private fun MoveButton(icon: Int, description: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(painterResource(icon), description, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
    }
}
