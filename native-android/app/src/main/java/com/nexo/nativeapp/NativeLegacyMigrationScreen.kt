package com.nexo.nativeapp

import com.nexo.nativeapp.ui.components.screenInsetsPadding
import com.nexo.nativeapp.ui.components.GlassCard

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import com.nexo.nativeapp.ui.components.NexoDialog
import com.nexo.nativeapp.ui.components.DialogConfirm
import com.nexo.nativeapp.ui.components.DialogDismiss
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import com.nexo.nativeapp.data.LegacyAppSettings
import com.nexo.nativeapp.data.LegacyProfileMigrationExecutor
import com.nexo.nativeapp.data.PendingLegacyMigration
import com.nexo.nativeapp.data.LegacyProfileMigrationPreflight
import com.nexo.nativeapp.data.MigrationBackupStore
import com.nexo.nativeapp.data.ProfileRepository
import com.nexo.nativeapp.migration.LegacyProfileSnapshotCodec
import com.nexo.nativeapp.security.ProfilePayloadCipher
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** User-confirmed import of a Flutter-exported snapshot with encrypted backup-before-write. */
@Composable
fun NativeLegacyMigrationScreen(
    repository: ProfileRepository,
    cipher: ProfilePayloadCipher,
    onMigrationStarting: suspend (PendingLegacyMigration) -> Unit,
    onMigrationComplete: suspend (String?, LegacyAppSettings?) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val backupStore = remember(context, cipher) { MigrationBackupStore(context, cipher) }
    var backupIds by remember { mutableStateOf(emptyList<String>()) }
    var recoveryBytes by remember { mutableStateOf<ByteArray?>(null) }
    var showRecoveryConfirmation by remember { mutableStateOf(false) }
    var snapshotText by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var consent by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var snapshotHash by remember { mutableStateOf<String?>(null) }
    var migrationId by remember { mutableStateOf(UUID.randomUUID().toString()) }
    LaunchedEffect(backupStore) {
        backupIds = withContext(Dispatchers.IO) { backupStore.listBackupIds() }
    }
    val saveRecovery = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val bytes = recoveryBytes
        if (uri == null || bytes == null) {
            bytes?.fill(0)
            recoveryBytes = null
        } else {
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                            ?: error("Could not create the recovery JSON file.")
                    }
                    preview = "Encrypted migration backup was verified and exported. The original encrypted backup remains in Native storage."
                } catch (failure: CancellationException) {
                    throw failure
                } catch (failure: Exception) {
                    error = failure.message ?: "Could not export the recovery backup."
                } finally {
                    bytes.fill(0)
                    recoveryBytes = null
                }
            }
        }
    }
    val openSnapshot = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                busy = true
                var snapshotBytes: ByteArray? = null
                try {
                    snapshotBytes = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            val out = java.io.ByteArrayOutputStream()
                            val buffer = ByteArray(8192)
                            try {
                                var total = 0
                                while (true) {
                                    val count = input.read(buffer)
                                    if (count < 0) break
                                    total += count
                                    require(total <= LegacyProfileSnapshotCodec.MAX_SNAPSHOT_BYTES) {
                                        "Snapshot exceeds 16 MB."
                                    }
                                    out.write(buffer, 0, count)
                                }
                                out.toByteArray()
                            } finally {
                                buffer.fill(0)
                            }
                        } ?: error("Could not read migration snapshot.")
                    }
                    val fileBytes = checkNotNull(snapshotBytes)
                    val decoded = withContext(Dispatchers.Default) {
                        LegacyProfileSnapshotCodec.decode(fileBytes)
                    }
                    val loaded = withContext(Dispatchers.Default) { strictUtf8(fileBytes) }
                    val hash = withContext(Dispatchers.Default) { sha256(fileBytes) }
                    val stableMigrationId = UUID.nameUUIDFromBytes(hash.toByteArray(Charsets.UTF_8)).toString()
                    val prior = repository.getMigrationRecord(stableMigrationId)
                    val plan = if (prior == null) {
                        LegacyProfileMigrationPreflight.prepare(decoded, repository.existingProfileIds())
                    } else null
                    snapshotText = loaded
                    snapshotHash = hash
                    migrationId = stableMigrationId
                    preview = if (prior == null) {
                        "Schema ${decoded.schemaVersion}; ${plan!!.profiles.size} profiles; settings: ${if (plan.settings == null) "not included" else "included"}; selected profile: ${plan.selectedProfileId ?: "none"}. Hash: $hash"
                    } else {
                        require(prior.snapshotSha256.equals(hash, ignoreCase = true)) {
                            "Migration ID hash mismatch."
                        }
                        require(
                            prior.importedCount == decoded.profiles.size &&
                                prior.selectedProfileId == decoded.selectedProfileId
                        ) { "The saved migration record does not match this snapshot." }
                        "This exact snapshot was already imported successfully. Hash: $hash"
                    }
                    consent = false
                    error = null
                } catch (failure: CancellationException) {
                    throw failure
                } catch (failure: Exception) {
                    snapshotText = ""
                    snapshotHash = null
                    preview = null
                    consent = false
                    error = failure.message ?: "Snapshot validation failed."
                } finally {
                    snapshotBytes?.fill(0)
                    busy = false
                }
            }
        }
    }

    Surface(Modifier.fillMaxSize(), color = androidx.compose.ui.graphics.Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).screenInsetsPadding().padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Migrate legacy data", style = MaterialTheme.typography.headlineLarge)
            GlassCard {
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Import a Flutter snapshot", style = MaterialTheme.typography.titleLarge)
            Text(
                "Choose a JSON file exported by Nexo. Version 2 includes profiles, DNS, routing, split-tunnel exclusions, appearance preferences and legacy engine options. Settings are preserved in Native storage; engine-specific options are archived for reviewed mapping and are not blindly applied to Xray. The import creates a verified encrypted backup before the atomic profile commit. Flutter data and the active VPN remain untouched.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Button(modifier = Modifier.fillMaxWidth(), enabled = !busy, onClick = {
                openSnapshot.launch(arrayOf("application/json", "text/*", "application/octet-stream"))
            }) { Text("Choose migration JSON") }
            preview?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            if (snapshotText.isNotBlank()) {
                RowConsent(consent = consent, onChange = { consent = it })
                Text(
                    "I understand Native profiles will be imported after a verified encrypted backup, and the existing Flutter profile data will remain untouched.",
                )
                Button(enabled = !busy && consent && snapshotHash != null, onClick = {
                    busy = true
                    error = null
                    scope.launch {
                        try {
                            val prior = repository.getMigrationRecord(migrationId)
                            if (prior != null) {
                                require(prior.snapshotSha256.equals(snapshotHash, ignoreCase = true)) {
                                    "Migration ID hash mismatch."
                                }
                                val decoded = withContext(Dispatchers.Default) {
                                    LegacyProfileSnapshotCodec.decode(snapshotText)
                                }
                                require(
                                    prior.importedCount == decoded.profiles.size &&
                                        prior.selectedProfileId == decoded.selectedProfileId
                                ) { "The saved migration record does not match this snapshot." }
                                onMigrationComplete(prior.selectedProfileId, decoded.settings)
                                preview = if (decoded.settings == null) {
                                    "This exact snapshot was already imported; no duplicate profiles were written."
                                } else {
                                    "This exact snapshot was already imported; selection and settings were safely reapplied without duplicating profiles."
                                }
                                snapshotText = ""
                                snapshotHash = null
                                consent = false
                                return@launch
                            }
                            val decoded = withContext(Dispatchers.Default) {
                                LegacyProfileSnapshotCodec.decode(snapshotText)
                            }
                            val plan = withContext(Dispatchers.Default) {
                                LegacyProfileMigrationPreflight.prepare(
                                    decoded,
                                    repository.existingProfileIds(),
                                )
                            }
                            val bytes = snapshotText.toByteArray(Charsets.UTF_8)
                            val result = try {
                                val backupId = withContext(Dispatchers.IO) {
                                    backupStore.createVerifiedBackup(bytes, snapshotHash!!)
                                }
                                preview = "Encrypted backup verified. Saving restart-recovery journal…"
                                onMigrationStarting(
                                    PendingLegacyMigration(
                                        migrationId = migrationId,
                                        snapshotSha256 = snapshotHash!!,
                                        profileCount = plan.profiles.size,
                                        selectedProfileId = plan.selectedProfileId,
                                        settings = plan.settings,
                                        schemaVersion = plan.schemaVersion,
                                    ),
                                )
                                preview = "Recovery journal saved. Committing the profile batch and migration marker…"
                                val imported = withContext(Dispatchers.IO) {
                                    LegacyProfileMigrationExecutor(repository, cipher, backupStore)
                                        .import(plan, migrationId, snapshotHash!!, userConsent = true, backupId = backupId)
                                }
                                preview = "Migration committed: ${imported.importedProfileIds.size} profiles and settings. Verified backup ID: $backupId. Flutter source remains intact."
                                imported
                            } finally {
                                bytes.fill(0)
                            }
                            // Apply null as well as non-null selection so stale native selection
                            // cannot survive an import whose source had no selected profile.
                            onMigrationComplete(result.selectedProfileId, plan.settings)
                            backupIds = withContext(Dispatchers.IO) { backupStore.listBackupIds() }
                            snapshotText = ""
                            snapshotHash = null
                            consent = false
                        } catch (failure: CancellationException) {
                            throw failure
                        } catch (failure: Exception) {
                            backupIds = runCatching {
                                withContext(Dispatchers.IO) { backupStore.listBackupIds() }
                            }.getOrDefault(backupIds)
                            error = failure.message ?: "Migration failed; source snapshot was not deleted."
                        } finally {
                            busy = false
                        }
                    }
                }) { Text(if (busy) "Backing up and importing…" else "Create verified backup and import") }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (backupIds.isNotEmpty()) {
                Text("Recovery", style = MaterialTheme.typography.titleLarge)
                Text(
                    "${backupIds.size} encrypted migration backup(s) are available. You can verify and export the newest original snapshot without changing Native profiles.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Button(enabled = !busy, onClick = { showRecoveryConfirmation = true }) {
                    Text("Recover latest encrypted backup")
                }
            }
                }
            }
            if (showRecoveryConfirmation) {
                NexoDialog(
                    onDismissRequest = { showRecoveryConfirmation = false },
                    title = { Text("Export recovery snapshot?") },
                    text = {
                        Text("The encrypted backup will be decrypted in memory, verified, and saved as plaintext JSON. It contains connection credentials. Keep it private. The encrypted original will not be deleted and Native profiles will not be changed.")
                    },
                    confirmButton = {
                        DialogConfirm(onClick = {
                            showRecoveryConfirmation = false
                            busy = true
                            scope.launch {
                                try {
                                    val (bytes, hash) = withContext(Dispatchers.IO) {
                                        backupStore.restoreVerified(backupIds.first())
                                    }
                                    recoveryBytes = bytes
                                    try {
                                        saveRecovery.launch("nexo-recovery-${hash.take(12)}.json")
                                    } catch (failure: Exception) {
                                        bytes.fill(0)
                                        recoveryBytes = null
                                        throw failure
                                    }
                                } catch (failure: CancellationException) {
                                    throw failure
                                } catch (failure: Exception) {
                                    error = failure.message ?: "Could not verify the migration backup."
                                } finally {
                                    busy = false
                                }
                            }
                        }) { Text("Verify and export") }
                    },
                    dismissButton = {
                        DialogDismiss(onClick = { showRecoveryConfirmation = false }) { Text("Cancel") }
                    },
                )
            }
            OutlinedButton(enabled = !busy, onClick = onBack) { Text("Back") }
        }
    }
}

@Composable
private fun RowConsent(consent: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Checkbox(checked = consent, onCheckedChange = onChange)
        Text("I explicitly authorize importing this snapshot.")
    }
}

private fun strictUtf8(bytes: ByteArray): String =
    Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
        .decode(ByteBuffer.wrap(bytes))
        .toString()

private fun sha256(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
