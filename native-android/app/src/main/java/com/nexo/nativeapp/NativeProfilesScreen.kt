package com.nexo.nativeapp

import com.nexo.nativeapp.ui.components.GlassCard
import com.nexo.nativeapp.ui.components.NexoTextField

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nexo.nativeapp.domain.ProfileReference
import com.nexo.nativeapp.domain.filterAndSortProfiles
import com.nexo.nativeapp.nativeengine.NativeProfileConfigValidationUseCase
import com.nexo.nativeapp.nativeengine.toSafeUiMessage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun NativeProfilesScreen(
    profiles: Flow<List<ProfileReference>>,
    selectedProfileId: Flow<String?>,
    onSelectProfile: suspend (String) -> Unit,
    onImportProfile: () -> Unit,
    onImportLegacySnapshot: () -> Unit,
    onValidateProfile: suspend (String) -> NativeProfileConfigValidationUseCase.Outcome,
    onEditProfile: (String) -> Unit,
    onExportProfile: suspend (String) -> String,
    onMoveProfile: suspend (String, Int) -> Unit,
    onDuplicateProfile: suspend (String) -> Unit,
    onRenameProfile: suspend (String, String) -> Unit,
    onSetProfileGroup: suspend (String, String) -> Unit,
    onDeleteProfile: suspend (String) -> Unit,
    onBack: () -> Unit,
) {
    val profileList by profiles.collectAsState(initial = emptyList())
    val selectedId by selectedProfileId.collectAsState(initial = null)
    val scope = rememberCoroutineScope()
    var pendingDelete by remember { mutableStateOf<ProfileReference?>(null) }
    var exportMessage by remember { mutableStateOf<String?>(null) }
    var moveMessage by remember { mutableStateOf<String?>(null) }
    var renameTarget by remember { mutableStateOf<ProfileReference?>(null) }
    var renameValue by remember { mutableStateOf("") }
    var renameError by remember { mutableStateOf<String?>(null) }
    var groupTarget by remember { mutableStateOf<ProfileReference?>(null) }
    var groupValue by remember { mutableStateOf("") }
    var groupError by remember { mutableStateOf<String?>(null) }
    var validationMessage by remember { mutableStateOf<String?>(null) }
    var validatingProfileId by remember { mutableStateOf<String?>(null) }
    var profileActionError by remember { mutableStateOf<String?>(null) }
    var profileSearch by remember { mutableStateOf("") }
    var sortProfilesByName by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val visibleProfiles = remember(profileList, profileSearch, sortProfilesByName) {
        filterAndSortProfiles(profileList, profileSearch, sortProfilesByName)
    }

    Surface(Modifier.fillMaxSize(), color = androidx.compose.ui.graphics.Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            com.nexo.nativeapp.ui.components.BackHeader(onBack, "Profiles")
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Manage servers", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    "Choose your active server, organize profiles, and review Xray configuration compatibility.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            NexoTextField(
                value = profileSearch,
                onValueChange = { profileSearch = it.take(120) },
                placeholder = "Search profiles and groups",
                modifier = Modifier.fillMaxWidth(),
            )
            GlassCard {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("Connection safety", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Selecting a different server here only changes the profile for your next connection. The running VPN tunnel stays on its current configuration. Editing a saved configuration does not update the active tunnel.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            GlassCard {
                Column(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Your profiles", style = MaterialTheme.typography.titleMedium)
                            Text("${visibleProfiles.size} of ${profileList.size} shown", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = { sortProfilesByName = !sortProfilesByName }) {
                            Text(if (sortProfilesByName) "A–Z" else "Custom order")
                        }
                    }
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = onImportProfile,
                    ) { Text("Add profile") }
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        TextButton(onClick = onImportLegacySnapshot) { Text("Migrate old data") }
                    }
                }
            }
            if (profileList.isEmpty()) {
                GlassCard {
                    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("No servers added yet", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Import a configuration to create your first server. You can then select it on Home and manage it here.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(onClick = onImportProfile, modifier = Modifier.fillMaxWidth()) { Text("Import first server") }
                    }
                }
            } else if (visibleProfiles.isEmpty()) {
                GlassCard {
                    Text(
                        "No servers match “$profileSearch”. Try another search term.",
                        Modifier.fillMaxWidth().padding(18.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                visibleProfiles.forEach { profile ->
                    GlassCard {
                    Column(
                        Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                            Text(profile.displayName, style = MaterialTheme.typography.titleMedium, maxLines = 2)
                            if (selectedId == profile.id) {
                                Text("ACTIVE SERVER", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                            profile.groupName?.takeIf { it.isNotBlank() }?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        }
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            TextButton(onClick = {
                                scope.launch {
                                    try {
                                        onSelectProfile(profile.id)
                                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                        throw cancelled
                                    } catch (failure: Exception) {
                                        profileActionError = "Could not select this server. Please try again."
                                    }
                                }
                            }) {
                                Text(if (selectedId == profile.id) "Selected" else "Select")
                            }
                            if (!sortProfilesByName) {
                                TextButton(onClick = { scope.launch { try { onMoveProfile(profile.id, -1); moveMessage = "Profile order updated." } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled } catch (failure: Exception) { moveMessage = "Could not change server order. Please try again." } } }) { Text("Move up") }
                                TextButton(onClick = { scope.launch { try { onMoveProfile(profile.id, 1); moveMessage = "Profile order updated." } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled } catch (failure: Exception) { moveMessage = "Could not change server order. Please try again." } } }) { Text("Move down") }
                            }
                            TextButton(onClick = {
                                scope.launch {
                                    try {
                                        onDuplicateProfile(profile.id)
                                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                        throw cancelled
                                    } catch (failure: Exception) {
                                        profileActionError = "Could not duplicate this server. Please try again."
                                    }
                                }
                            }) { Text("Duplicate") }
                            TextButton(onClick = { onEditProfile(profile.id) }) { Text("Edit config") }
                            TextButton(
                                enabled = validatingProfileId == null,
                                onClick = {
                                    validatingProfileId = profile.id
                                    scope.launch {
                                        validationMessage = try {
                                            when (val validation = onValidateProfile(profile.id)) {
                                                NativeProfileConfigValidationUseCase.Outcome.ConfigAcceptedByEngine ->
                                                    "Xray accepted this profile configuration. No VPN connection was started."
                                                is NativeProfileConfigValidationUseCase.Outcome.ProfileResolutionFailed ->
                                                    validation.failure.toSafeUiMessage()
                                                NativeProfileConfigValidationUseCase.Outcome.UnsupportedProfileProtocol ->
                                                    "This profile protocol is not supported by the Xray-only engine."
                                                NativeProfileConfigValidationUseCase.Outcome.InvalidConfig ->
                                                    "The profile configuration is empty or invalid."
                                                NativeProfileConfigValidationUseCase.Outcome.UnsupportedFeature ->
                                                    "This config uses an Xray feature or field combination that Native Nexo does not support yet."
                                                NativeProfileConfigValidationUseCase.Outcome.SessionAssemblyFailed ->
                                                    "Native could not prepare the Xray TUN session configuration for this profile."
                                                NativeProfileConfigValidationUseCase.Outcome.ConfigTooLarge ->
                                                    "The profile configuration exceeds the size limit."
                                                NativeProfileConfigValidationUseCase.Outcome.RuntimeUnavailable ->
                                                    "The packaged Xray runtime is unavailable."
                                                NativeProfileConfigValidationUseCase.Outcome.AssetsUnavailable ->
                                                    "Required private Xray geodata assets could not be prepared."
                                                NativeProfileConfigValidationUseCase.Outcome.ValidationStorageFailure ->
                                                    "Private validation storage failed or could not be cleaned."
                                                NativeProfileConfigValidationUseCase.Outcome.EngineTestTimedOut ->
                                                    "Xray configuration validation timed out."
                                                NativeProfileConfigValidationUseCase.Outcome.EngineRejectedConfig ->
                                                    "Xray rejected this profile configuration."
                                            }
                                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                            throw cancelled
                                        } catch (_: Exception) {
                                            "Native profile validation failed safely."
                                        } finally {
                                            validatingProfileId = null
                                        }
                                    }
                                },
                            ) { Text(if (validatingProfileId == profile.id) "Testing…" else "Test Xray config") }
                            TextButton(onClick = { renameTarget = profile; renameValue = profile.displayName; renameError = null }) { Text("Rename") }
                            TextButton(onClick = { groupTarget = profile; groupValue = profile.groupName.orEmpty(); groupError = null }) { Text("Group") }
                            TextButton(onClick = { scope.launch { try { clipboard.setText(AnnotatedString(onExportProfile(profile.id))); exportMessage = "Profile payload copied. It contains sensitive server credentials; share only with trusted recipients." } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled } catch (failure: Exception) { exportMessage = "Could not export this server configuration. Please try again." } } }) { Text("Export profile") }
                            TextButton(onClick = { pendingDelete = profile }) { Text("Delete") }
                        }
                    }
                    }
                }
            }
            Text(
                "This screen manages Native profile metadata and encrypted profile import/export. " +
                    "Xray config testing checks engine acceptance only; it never activates a VPN connection.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }

    renameTarget?.let { profile ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename profile") },
            text = { Column { NexoTextField(value = renameValue, onValueChange = { renameValue = it.take(120); renameError = null }, placeholder = "Profile name"); renameError?.let { Text(it, color = MaterialTheme.colorScheme.error) } } },
            confirmButton = { TextButton(onClick = {
                val name = renameValue.trim()
                if (name.isBlank() || name.length > 120) { renameError = "Name must contain 1–120 characters." }
                else { scope.launch { try { onRenameProfile(profile.id, name); renameTarget = null } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled } catch (failure: Exception) { renameError = "Could not rename this server. Please try again." } } }
            }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Cancel") } },
        )
    }
    groupTarget?.let { profile ->
        AlertDialog(
            onDismissRequest = { groupTarget = null },
            title = { Text("Profile group") },
            text = { Column { NexoTextField(value = groupValue, onValueChange = { groupValue = it.take(120); groupError = null }, placeholder = "Group name (blank clears)"); groupError?.let { Text(it, color = MaterialTheme.colorScheme.error) } } },
            confirmButton = { TextButton(onClick = {
                val group = groupValue.trim()
                if (group.length > 120) groupError = "Group name must be at most 120 characters."
                else { scope.launch { try { onSetProfileGroup(profile.id, group); groupTarget = null } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled } catch (failure: Exception) { groupError = "Could not update this server group. Please try again." } } }
            }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { groupTarget = null }) { Text("Cancel") } },
        )
    }
    validationMessage?.let { message ->
        AlertDialog(
            onDismissRequest = { validationMessage = null },
            title = { Text("Native Xray config test") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { validationMessage = null }) { Text("OK") } },
        )
    }
    moveMessage?.let { message ->
        AlertDialog(
            onDismissRequest = { moveMessage = null },
            title = { Text("Profile ordering") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { moveMessage = null }) { Text("OK") } },
        )
    }
    exportMessage?.let { message ->
        AlertDialog(
            onDismissRequest = { exportMessage = null },
            title = { Text("Profile export") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { exportMessage = null }) { Text("OK") } },
        )
    }
    pendingDelete?.let { profile ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete native profile?") },
            text = {
                Text(
                    "Remove \"${profile.displayName}\" from Native profile metadata? " +
                        "This does not modify existing Native profiles or start/change the Native VPN connection."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingDelete = null
                    scope.launch {
                        try {
                            onDeleteProfile(profile.id)
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            profileActionError = "Could not delete this server. Please try again."
                        }
                    }
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Cancel") }
            },
        )
    }
    profileActionError?.let { message ->
        AlertDialog(
            onDismissRequest = { profileActionError = null },
            title = { Text("Profile action failed") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { profileActionError = null }) { Text("OK") } },
        )
    }
}
