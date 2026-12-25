package com.nexo.nativeapp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nexo.nativeapp.data.NativeSubscriptionSource
import com.nexo.nativeapp.data.NativeSubscriptionSourceRepository
import com.nexo.nativeapp.domain.ProfileReference
import com.nexo.nativeapp.migration.NativeSubscriptionFetcher
import com.nexo.nativeapp.migration.NativeSubscriptionImporter
import com.nexo.nativeapp.ui.components.CircleIconButton
import com.nexo.nativeapp.ui.components.GlassCard
import com.nexo.nativeapp.ui.components.PrimaryButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Saved HTTPS sources are encrypted at rest. Refresh only ever adds profiles. */
@Composable
fun NativeSubscriptionSourcesScreen(
    sources: NativeSubscriptionSourceRepository,
    fetcher: NativeSubscriptionFetcher,
    importer: NativeSubscriptionImporter,
    profiles: Flow<List<ProfileReference>>,
    subscriptionUserAgent: Flow<String?>,
    onImportContent: () -> Unit,
    onRefreshCompleted: () -> Unit,
) {
    val sourceList by sources.sources.collectAsState(initial = emptyList())
    val links by sources.links.collectAsState(initial = emptyMap())
    val profileList by profiles.collectAsState(initial = emptyList())
    val userAgent by subscriptionUserAgent.collectAsState(initial = null)
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    // null = closed; empty id = new source.
    var editTarget by remember { mutableStateOf<String?>(null) }
    var editName by remember { mutableStateOf("") }
    var editUrl by remember { mutableStateOf("") }
    var editError by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<String?>(null) }
    var expandedSources by remember { mutableStateOf<Set<String>>(emptySet()) }

    fun runBusy(onError: (String) -> Unit = { status = it }, block: suspend () -> Unit) {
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

    suspend fun refresh(source: NativeSubscriptionSource) {
        status = "Refreshing ${source.displayName}…"
        try {
            val content = fetcher.fetch(sources.getUrl(source.id), userAgent)
            val result = withContext(Dispatchers.Default) { importer.refreshContent(content, source.id) }
            sources.setLinkedProfiles(source.id, result.sourceProfileIds)
            sources.recordFetchResult(source.id, true, "OK")
            onRefreshCompleted()
            status = "Added ${result.addedProfiles.size} new servers; ${result.alreadyPresentCount} already existed; ${result.skippedCount} invalid or unsupported entries skipped. Existing servers were kept."
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            sources.recordFetchResult(source.id, false, "")
            throw failure
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Subscriptions", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
        Text("Manage your subscription sources", color = MaterialTheme.colorScheme.onSurfaceVariant)
        PrimaryButton("Add Subscription", {
            editTarget = ""
            editName = ""
            editUrl = ""
            editError = null
        }, enabled = !busy, icon = R.drawable.ic_plus)

        status?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium) }

        sourceList.forEach { source ->
            val members = profileList.filter { it.id in links[source.id].orEmpty() }
            GlassCard {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(painterResource(R.drawable.ic_globe), null, Modifier.size(34.dp), tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f)) {
                            Text(source.displayName, style = MaterialTheme.typography.titleMedium)
                            val updated = source.lastFetchAtMillis?.let {
                                java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
                                    .format(java.util.Date(it))
                            }
                            val failed = source.lastFetchStatus?.startsWith("ERROR:") == true
                            Text(
                                when {
                                    updated == null -> "Never updated"
                                    failed -> "Update failed • $updated"
                                    else -> "Updated $updated"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text("${members.size} servers", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
                        CircleIconButton(R.drawable.ic_refresh, "Refresh ${source.displayName}", { runBusy { refresh(source) } }, enabled = !busy)
                        CircleIconButton(R.drawable.ic_edit, "Edit ${source.displayName}", {
                            runBusy {
                                editName = source.displayName
                                editUrl = sources.getUrl(source.id)
                                editError = null
                                editTarget = source.id
                            }
                        }, enabled = !busy)
                        CircleIconButton(R.drawable.ic_trash, "Delete ${source.displayName}", { pendingDelete = source.id }, enabled = !busy)
                    }
                    if (source.id in expandedSources) {
                        if (members.isEmpty()) {
                            Text("No servers imported from this source yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            members.forEach {
                                Text("• ${it.displayName}", style = MaterialTheme.typography.bodySmall, maxLines = 1)
                            }
                        }
                    } else {
                        members.take(3).forEach {
                            Text("• ${it.displayName}", style = MaterialTheme.typography.bodySmall, maxLines = 1)
                        }
                    }
                    if (members.size > 3 || members.isEmpty()) {
                        TextButton(onClick = {
                            expandedSources = if (source.id in expandedSources) expandedSources - source.id
                            else expandedSources + source.id
                        }) {
                            Text(if (source.id in expandedSources) "Hide details" else "Show details")
                        }
                    }
                }
            }
        }
        TextButton(onClick = onImportContent) { Text("Import subscription content from text or file") }
    }

    editTarget?.let { id ->
        AlertDialog(
            onDismissRequest = { editTarget = null },
            title = { Text(if (id.isEmpty()) "Add subscription" else "Edit subscription") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextField(editName, { editName = it.take(120) }, label = { Text("Name") }, singleLine = true, enabled = !busy)
                    TextField(editUrl, { editUrl = it.take(2048) }, label = { Text("HTTPS URL (encrypted)") }, singleLine = true, enabled = !busy)
                    editError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(enabled = !busy && editName.isNotBlank() && editUrl.isNotBlank(), onClick = {
                    var saved = false
                    runBusy(onError = { if (saved) status = it else editError = it }) {
                        if (id.isEmpty()) {
                            val created = sources.add(editUrl, editName)
                            saved = true
                            editTarget = null
                            refresh(created)
                        } else {
                            sources.update(id, editName, editUrl)
                            editTarget = null
                            status = "Subscription updated."
                        }
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editTarget = null }) { Text("Cancel") } },
        )
    }

    pendingDelete?.let { id ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete subscription?") },
            text = { Text("The saved URL is removed. Imported servers are kept as local profiles.") },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    pendingDelete = null
                    runBusy {
                        sources.remove(id)
                        status = "Subscription deleted."
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } },
        )
    }
}
