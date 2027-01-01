package com.nexo.nativeapp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nexo.nativeapp.migration.NativeProfileImporter
import com.nexo.nativeapp.nativeengine.NativeMasterDnsLink
import com.nexo.nativeapp.nativeengine.NativeMasterDnsProfile
import com.nexo.nativeapp.ui.components.CheckRow
import com.nexo.nativeapp.ui.components.GlassCard
import com.nexo.nativeapp.ui.components.NexoTextField
import com.nexo.nativeapp.ui.components.PrimaryButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val ENCRYPTION_METHODS = listOf("None", "XOR", "ChaCha20", "AES-128-GCM", "AES-192-GCM", "AES-256-GCM")

/** Creates a MasterDnsVPN config; it is stored as the same `masterdns://` link other clients share. */
@Composable
internal fun MasterDnsForm(importer: NativeProfileImporter, onSaved: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var domains by remember { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    var method by remember { mutableStateOf(1) }
    var resolvers by remember { mutableStateOf(NativeMasterDnsProfile.DEFAULT_RESOLVERS.joinToString("\n")) }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        NexoTextField(name, { name = it.take(120) }, "Name", enabled = !saving)
        NexoTextField(domains, { domains = it.take(4096); error = null }, "Tunnel domains", minLines = 2, enabled = !saving)
        NexoTextField(key, { key = it.take(256); error = null }, "Encryption key (not required for None)", enabled = !saving)
        Text("Encryption method (must match the server)", style = MaterialTheme.typography.bodyMedium)
        GlassCard {
            ENCRYPTION_METHODS.forEachIndexed { index, label ->
                CheckRow(label, null, selected = method == index, enabled = !saving) { method = index }
            }
        }
        NexoTextField(
            resolvers,
            { resolvers = it.take(16 * 1024); error = null },
            "DNS resolvers (IP, IP:port or CIDR; one per line)",
            minLines = 3,
            enabled = !saving,
        )
        Text(
            "MasterDNS carries TCP and DNS through DNS queries. It is slow and meant for networks where other protocols are blocked.",
            Modifier.padding(horizontal = 6.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        PrimaryButton(
            if (saving) "Saving…" else "Save",
            enabled = !saving && domains.isNotBlank() && (method == 0 || key.isNotBlank()),
            onClick = {
                saving = true
                error = null
                scope.launch {
                    try {
                        val domainList = NativeMasterDnsProfile.splitList(domains)
                            .map { it.trimEnd('.').lowercase() }
                        val profileName = name.trim().ifEmpty { domainList.firstOrNull().orEmpty().take(120) }
                        val link = NativeMasterDnsLink.encode(
                            NativeMasterDnsProfile(
                                profileName,
                                domainList,
                                key.trim(),
                                method,
                                NativeMasterDnsProfile.splitList(resolvers),
                            ),
                        )
                        withContext(Dispatchers.Default) { importer.importPayload(link, profileName) }
                        onSaved()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: IllegalArgumentException) {
                        // Validation messages name the field and never include the key.
                        error = failure.message ?: "Check the fields and try again."
                    } catch (_: Exception) {
                        error = "Could not save this config."
                    } finally {
                        saving = false
                    }
                }
            },
        )
    }
}
