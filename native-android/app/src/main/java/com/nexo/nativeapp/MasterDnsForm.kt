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
import com.nexo.nativeapp.nativeengine.NativeMasterDnsTuning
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
    var minUploadMtu by remember { mutableStateOf("38") }
    var minDownloadMtu by remember { mutableStateOf("100") }
    var maxUploadMtu by remember { mutableStateOf("150") }
    var maxDownloadMtu by remember { mutableStateOf("4000") }
    var mtuRetries by remember { mutableStateOf("2") }
    var mtuTimeout by remember { mutableStateOf("2.0") }
    var mtuParallelism by remember { mutableStateOf("8") }
    var baseEncode by remember { mutableStateOf(false) }
    var packetDuplication by remember { mutableStateOf("3") }
    var setupDuplication by remember { mutableStateOf("4") }
    var autoRemoveLowMtu by remember { mutableStateOf(true) }
    var recheckInactive by remember { mutableStateOf(true) }
    var autoSaveRanked by remember { mutableStateOf(true) }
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
            { resolvers = it.take(64 * 1024); error = null },
            "DNS resolvers (up to 1,024; IP, IP:port or CIDR)",
            minLines = 3,
            enabled = !saving,
        )
        GlassCard {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("MTU discovery", style = MaterialTheme.typography.titleMedium)
                Text("Resolvers are tested against your tunnel server before the DNS tunnel becomes ready.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                NexoTextField(minUploadMtu, { minUploadMtu = it.filter(Char::isDigit).take(4); error = null }, "Minimum upload MTU (0 = no lower bound)", enabled = !saving)
                NexoTextField(maxUploadMtu, { maxUploadMtu = it.filter(Char::isDigit).take(4); error = null }, "Maximum upload MTU (0 = no upper bound)", enabled = !saving)
                NexoTextField(minDownloadMtu, { minDownloadMtu = it.filter(Char::isDigit).take(4); error = null }, "Minimum download MTU (0 = no lower bound)", enabled = !saving)
                NexoTextField(maxDownloadMtu, { maxDownloadMtu = it.filter(Char::isDigit).take(4); error = null }, "Maximum download MTU (0 = no upper bound)", enabled = !saving)
                NexoTextField(mtuRetries, { mtuRetries = it.filter(Char::isDigit).take(2); error = null }, "MTU test retries", enabled = !saving)
                NexoTextField(mtuTimeout, { mtuTimeout = it.filter { c -> c.isDigit() || c == '.' }.take(5); error = null }, "MTU test timeout (seconds)", enabled = !saving)
                NexoTextField(mtuParallelism, { mtuParallelism = it.filter(Char::isDigit).take(2); error = null }, "MTU test parallelism (1–16)", enabled = !saving)
                CheckRow("Base64 DNS answers (for resolvers that alter binary data)", null, selected = baseEncode, enabled = !saving) { baseEncode = !baseEncode }
                NexoTextField(packetDuplication, { packetDuplication = it.filter(Char::isDigit).take(2) }, "Packet duplication (1–12)", enabled = !saving)
                NexoTextField(setupDuplication, { setupDuplication = it.filter(Char::isDigit).take(2) }, "Setup packet duplication (1–12)", enabled = !saving)
                CheckRow("Automatically remove low-MTU resolvers", null, selected = autoRemoveLowMtu, enabled = !saving) { autoRemoveLowMtu = !autoRemoveLowMtu }
                CheckRow("Recheck inactive resolvers", null, selected = recheckInactive, enabled = !saving) { recheckInactive = !recheckInactive }
                CheckRow("Save ranked resolvers for faster next startup", null, selected = autoSaveRanked, enabled = !saving) { autoSaveRanked = !autoSaveRanked }
            }
        }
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
                                tuning = NativeMasterDnsTuning(
                                    minUploadMtu = minUploadMtu.toInt(),
                                    minDownloadMtu = minDownloadMtu.toInt(),
                                    maxUploadMtu = maxUploadMtu.toInt(),
                                    maxDownloadMtu = maxDownloadMtu.toInt(),
                                    mtuTestRetries = mtuRetries.toInt(),
                                    mtuTestTimeoutSeconds = mtuTimeout.toDouble(),
                                    mtuTestParallelism = mtuParallelism.toInt(),
                                    baseEncodeData = baseEncode,
                                    packetDuplicationCount = packetDuplication.toInt(),
                                    setupPacketDuplicationCount = setupDuplication.toInt(),
                                    autoRemoveLowMtuResolvers = autoRemoveLowMtu,
                                    recheckInactiveResolversEnabled = recheckInactive,
                                    autoSaveRankedResolvers = autoSaveRanked,
                                ),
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
