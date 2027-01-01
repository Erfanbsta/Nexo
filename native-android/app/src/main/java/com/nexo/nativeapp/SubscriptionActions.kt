package com.nexo.nativeapp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import com.nexo.nativeapp.ui.components.NexoDialog
import com.nexo.nativeapp.ui.components.DialogConfirm
import com.nexo.nativeapp.ui.components.DialogDismiss
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import com.nexo.nativeapp.data.NativeSubscriptionSource
import com.nexo.nativeapp.data.NativeSubscriptionSourceRepository
import com.nexo.nativeapp.migration.NativeSubscriptionFetcher
import com.nexo.nativeapp.migration.NativeSubscriptionImporter
import com.nexo.nativeapp.ui.components.NexoTextField
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class SubscriptionActions(
    val busy: Boolean,
    /** Source being updated right now, so only its button spins. */
    val refreshingId: String?,
    val add: () -> Unit,
    val addFromClipboard: (String) -> Unit,
    val refresh: (NativeSubscriptionSource) -> Unit,
    val refreshAll: (List<NativeSubscriptionSource>) -> Unit,
    val edit: (NativeSubscriptionSource) -> Unit,
    val delete: (NativeSubscriptionSource) -> Unit,
)

/** Add, refresh, edit and delete of saved sources, including their dialogs. */
@Composable
internal fun rememberSubscriptionActions(
    sources: NativeSubscriptionSourceRepository,
    fetcher: NativeSubscriptionFetcher,
    importer: NativeSubscriptionImporter,
    userAgent: String?,
    selectedProfileId: String?,
    onRefreshed: (String) -> Unit,
): SubscriptionActions {
    val scope = rememberCoroutineScope()
    val selectedId by rememberUpdatedState(selectedProfileId)
    val clipboard = LocalClipboardManager.current
    var failure by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var refreshingId by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    // null = closed; empty id = new source.
    var editTarget by remember { mutableStateOf<String?>(null) }
    var editName by remember { mutableStateOf("") }
    var editUrl by remember { mutableStateOf("") }
    var editError by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<NativeSubscriptionSource?>(null) }

    fun runBusy(onError: (String) -> Unit = { failure = it }, block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                onError(failure.message ?: "The action failed.")
            } finally {
                busy = false
            }
        }
    }

    suspend fun refreshSource(source: NativeSubscriptionSource, pingAfter: Boolean = true): com.nexo.nativeapp.migration.SubscriptionRefreshResult {
        refreshingId = source.id
        try {
            val content = fetcher.fetch(sources.getUrl(source.id), userAgent)
            // Leaving the screen must not separate imported profiles from their source.
            val result = withContext(NonCancellable + Dispatchers.Default) {
                importer.refreshContent(content, source.id).also {
                    sources.replaceLinkedProfiles(
                        source.id,
                        it.sourceProfileIds,
                        keepProfileId = selectedId,
                        // An entry Nexo could not read may still be a known config, so nothing is removed then.
                        removeMissing = it.skippedCount == 0,
                    )
                    sources.recordFetchResult(source.id, true, "OK")
                }
            }
            if (pingAfter) onRefreshed(source.id)
            return result
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            sources.recordFetchResult(source.id, false, "")
            throw failure
        } finally {
            refreshingId = null
        }
    }

    notice?.let { message ->
        NexoDialog(
            onDismissRequest = { notice = null },
            title = { Text("Subscription updated") },
            text = { Text(message) },
            confirmButton = { DialogConfirm(onClick = { notice = null }) { Text("OK") } },
        )
    }

    fun refreshSummary(name: String, result: com.nexo.nativeapp.migration.SubscriptionRefreshResult): String =
        buildString {
            append("${name}: ${result.addedProfiles.size} added, ${result.alreadyPresentCount} already present.")
            if (result.skippedCount > 0) {
                append(" ${result.skippedCount} invalid or unsupported entries skipped; existing profiles were preserved.")
            }
        }

    editTarget?.let { id ->
        NexoDialog(
            onDismissRequest = { editTarget = null },
            title = { Text(if (id.isEmpty()) "Add subscription" else "Edit subscription") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NexoTextField(editName, { editName = it.take(120) }, "Name", enabled = !busy)
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        NexoTextField(
                            editUrl,
                            { editUrl = it.take(2048); editError = null },
                            "HTTPS URL (stored encrypted)",
                            enabled = !busy,
                            modifier = androidx.compose.ui.Modifier.weight(1f),
                        )
                        TextButton(
                            enabled = !busy,
                            onClick = {
                                val pasted = clipboard.getText()?.text?.trim().orEmpty()
                                if (NativeSubscriptionFetcher.isHttpsSubscriptionUrl(pasted)) {
                                    editUrl = pasted
                                    editError = null
                                } else {
                                    editError = "Clipboard does not contain a valid HTTPS subscription URL."
                                }
                            },
                        ) { Text("Paste") }
                    }
                    editError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                DialogConfirm(enabled = !busy && editName.isNotBlank() && editUrl.isNotBlank(), onClick = {
                    var saved = false
                    runBusy(onError = { if (saved) failure = it else editError = it }) {
                        if (id.isEmpty()) {
                            val created = sources.add(editUrl, editName)
                            saved = true
                            editTarget = null
                            val result = refreshSource(created)
                            notice = refreshSummary(created.displayName, result)
                        } else {
                            sources.update(id, editName, editUrl)
                            editTarget = null
                        }
                    }
                }) { Text("Save") }
            },
            dismissButton = { DialogDismiss(onClick = { editTarget = null }) { Text("Cancel") } },
        )
    }

    pendingDelete?.let { source ->
        NexoDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete ${source.displayName}?") },
            text = { Text("The saved URL is removed. Imported configs are kept as local configs.") },
            confirmButton = {
                DialogConfirm(destructive = true, enabled = !busy, onClick = {
                    pendingDelete = null
                    runBusy {
                        sources.remove(source.id)
                    }
                }) { Text("Delete") }
            },
            dismissButton = { DialogDismiss(onClick = { pendingDelete = null }) { Text("Cancel") } },
        )
    }

    failure?.let { text ->
        NexoDialog(
            onDismissRequest = { failure = null },
            title = { Text("Subscription problem") },
            text = { Text(text) },
            confirmButton = { DialogConfirm(onClick = { failure = null }) { Text("OK") } },
        )
    }

    return SubscriptionActions(
        busy = busy,
        refreshingId = refreshingId,
        add = {
            editName = ""
            editUrl = ""
            editError = null
            editTarget = ""
        },
        addFromClipboard = { url ->
            editName = runCatching { java.net.URI(url).host?.removePrefix("www.") }
                .getOrNull()?.takeIf(String::isNotBlank)?.take(120) ?: "Subscription"
            editUrl = url
            editError = null
            editTarget = ""
        },
        refresh = { source ->
            runBusy {
                val result = refreshSource(source)
                notice = refreshSummary(source.displayName, result)
            }
        },
        refreshAll = { all ->
            runBusy {
                var failed = 0
                var succeeded = 0
                var added = 0
                var present = 0
                var skipped = 0
                // One at a time: each import checks the whole list for duplicates.
                for (source in all) {
                    try {
                        // The automatic ping follows a single source, so it is left to the user here.
                        val result = refreshSource(source, pingAfter = false)
                        succeeded++
                        added += result.addedProfiles.size
                        present += result.alreadyPresentCount
                        skipped += result.skippedCount
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        failed++
                    }
                }
                check(succeeded > 0) { "Could not update any of the ${all.size} subscriptions." }
                notice = buildString {
                    append("Updated $succeeded of ${all.size} subscriptions: $added added, $present already present.")
                    if (skipped > 0) append(" $skipped invalid or unsupported entries skipped; existing profiles were preserved.")
                    if (failed > 0) append(" $failed subscriptions could not be updated.")
                }
            }
        },
        edit = { source ->
            runBusy {
                editName = source.displayName
                editUrl = sources.getUrl(source.id)
                editError = null
                editTarget = source.id
            }
        },
        delete = { pendingDelete = it },
    )
}
