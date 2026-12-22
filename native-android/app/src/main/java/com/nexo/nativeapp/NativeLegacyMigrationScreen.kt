package com.nexo.nativeapp

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import android.content.Context
import androidx.compose.ui.platform.LocalContext
import com.nexo.nativeapp.data.LegacyProfileMigrationExecutor
import com.nexo.nativeapp.data.LegacyProfileMigrationPreflight
import com.nexo.nativeapp.data.MigrationBackupStore
import com.nexo.nativeapp.data.ProfileRepository
import com.nexo.nativeapp.migration.LegacyProfileSnapshotCodec
import com.nexo.nativeapp.security.ProfilePayloadCipher
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.launch

/** User-confirmed import of a Flutter-exported snapshot with encrypted backup-before-write. */
@Composable
fun NativeLegacyMigrationScreen(
    repository: ProfileRepository,
    cipher: ProfilePayloadCipher,
    onMigrationComplete: suspend (String?) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var snapshotText by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var consent by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var snapshotHash by remember { mutableStateOf<String?>(null) }
    var migrationId by remember { mutableStateOf(UUID.randomUUID().toString()) }
    val openSnapshot = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val loaded = context.contentResolver.openInputStream(uri)?.use { input ->
                        val out = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        var total = 0
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            require(total <= LegacyProfileSnapshotCodec.MAX_SNAPSHOT_BYTES) { "Snapshot exceeds 16 MB." }
                            out.write(buffer, 0, count)
                        }
                        out.toByteArray().toString(Charsets.UTF_8)
                    } ?: error("Could not read migration snapshot.")
                    val decoded = LegacyProfileSnapshotCodec.decode(loaded)
                    val hash = sha256(loaded.toByteArray(Charsets.UTF_8))
                    val stableMigrationId = UUID.nameUUIDFromBytes(hash.toByteArray(Charsets.UTF_8)).toString()
                    val prior = repository.getMigrationRecord(stableMigrationId)
                    val plan = if (prior == null) LegacyProfileMigrationPreflight.prepare(decoded, repository.existingProfileIds()) else null
                    snapshotText = loaded
                    snapshotHash = hash
                    migrationId = stableMigrationId
                    preview = if (prior == null) {
                        "Schema ${decoded.schemaVersion}; ${plan!!.profiles.size} profiles; selected profile: ${plan.selectedProfileId ?: "none"}. Hash: $hash"
                    } else {
                        require(prior.snapshotSha256.equals(hash, ignoreCase = true)) { "Migration ID hash mismatch." }
                        "This exact snapshot was already imported successfully. Hash: $hash"
                    }
                    consent = false
                    error = null
                } catch (failure: Exception) {
                    snapshotText = ""
                    snapshotHash = null
                    preview = null
                    error = failure.message ?: "Snapshot validation failed."
                }
            }
        }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.padding(horizontal = 24.dp, vertical = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Import Flutter profile snapshot", style = MaterialTheme.typography.headlineLarge)
            Text("Choose a JSON file exported by Nexo's Flutter migration exporter. The snapshot is validated without writing; an encrypted, hash-verified backup is created before an atomic Room import. This does not migrate settings or subscriptions, activate VPN, or remove Flutter data.", style = MaterialTheme.typography.bodyMedium)
            Button(enabled = !busy, onClick = { openSnapshot.launch(arrayOf("application/json", "text/*", "application/octet-stream")) }) { Text("Choose migration JSON") }
            preview?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            if (snapshotText.isNotBlank()) {
                RowConsent(consent = consent, onChange = { consent = it })
                Text("I understand Native profiles will be imported after a verified encrypted backup, and the existing Flutter profile data will remain untouched.")
                Button(enabled = !busy && consent && snapshotHash != null, onClick = {
                    busy = true
                    error = null
                    scope.launch {
                        try {
                            val prior = repository.getMigrationRecord(migrationId)
                            if (prior != null) {
                                require(prior.snapshotSha256.equals(snapshotHash, ignoreCase = true)) { "Migration ID hash mismatch." }
                                preview = "This exact snapshot was already imported; no duplicate profiles were written."
                                snapshotText = ""
                                consent = false
                                return@launch
                            }
                            val decoded = LegacyProfileSnapshotCodec.decode(snapshotText)
                            val plan = LegacyProfileMigrationPreflight.prepare(decoded, repository.existingProfileIds())
                            val bytes = snapshotText.toByteArray(Charsets.UTF_8)
                            val backupStore = MigrationBackupStore(context, cipher)
                            val backupId = backupStore.createVerifiedBackup(bytes, snapshotHash!!)
                            val result = LegacyProfileMigrationExecutor(repository, cipher, backupStore)
                                .import(plan, migrationId, snapshotHash!!, userConsent = true, backupId = backupId)
                            result.selectedProfileId?.let { onMigrationComplete(it) }
                            preview = "Migration committed: ${result.importedProfileIds.size} profiles. Verified backup ID: $backupId. Flutter source remains intact."
                            snapshotText = ""
                            consent = false
                        } catch (failure: Exception) {
                            error = failure.message ?: "Migration failed; source snapshot was not deleted."
                        } finally { busy = false }
                    }
                }) { Text(if (busy) "Backing up and importing…" else "Create verified backup and import") }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(onClick = onBack) { Text("Back") }
        }
    }
}

@Composable
private fun RowConsent(consent: Boolean, onChange: (Boolean) -> Unit) {
    androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Checkbox(checked = consent, onCheckedChange = onChange)
        Text("I explicitly authorize importing this snapshot.")
    }
}

private fun sha256(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
