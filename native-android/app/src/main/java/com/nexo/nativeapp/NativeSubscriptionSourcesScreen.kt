package com.nexo.nativeapp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nexo.nativeapp.data.NativeSubscriptionSourceRepository
import com.nexo.nativeapp.migration.NativeSubscriptionFetcher
import com.nexo.nativeapp.migration.NativeSubscriptionImporter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

/** Saved HTTPS sources are encrypted at rest. Fetch results are reviewed before import. */
@Composable
fun NativeSubscriptionSourcesScreen(
    sources: NativeSubscriptionSourceRepository,
    fetcher: NativeSubscriptionFetcher,
    importer: NativeSubscriptionImporter,
    subscriptionUserAgent: Flow<String?>,
    onBack: () -> Unit,
) {
    val sourceList by sources.sources.collectAsState(initial = emptyList())
    val userAgent by subscriptionUserAgent.collectAsState(initial = null)
    val scope = rememberCoroutineScope()
    var sourceName by remember { mutableStateOf("") }
    var sourceUrl by remember { mutableStateOf("") }
    var fetchedContent by remember { mutableStateOf("") }
    var fetchedSourceId by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<String?>(null) }
    var editTarget by remember { mutableStateOf<String?>(null) }
    var editName by remember { mutableStateOf("") }
    var editUrl by remember { mutableStateOf("") }
    var editOriginalUrl by remember { mutableStateOf("") }
    var editError by remember { mutableStateOf<String?>(null) }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Native subscription sources", style = MaterialTheme.typography.headlineLarge)
            Text(
                "Source URLs are encrypted with Android Keystore before DataStore persistence. " +
                    "Fetch is HTTPS-only and bounded. Fetched profiles are shown for review; " +
                    "safe refresh only adds new profiles and never changes the active VPN.",
                style = MaterialTheme.typography.bodyMedium,
            )
            TextField(sourceName, { sourceName = it.take(120) }, label = { Text("Source name") }, modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !busy)
            TextField(sourceUrl, { sourceUrl = it.take(2048); status = null }, label = { Text("HTTPS subscription URL") }, modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !busy)
            Button(enabled = !busy && sourceName.isNotBlank() && sourceUrl.isNotBlank(), onClick = {
                val nameToSave = sourceName
                val urlToSave = sourceUrl
                busy = true
                status = null
                scope.launch {
                    try {
                        sources.add(urlToSave, nameToSave)
                        sourceUrl = ""
                        sourceName = ""
                        status = "Subscription source saved encrypted."
                    } catch (failure: CancellationException) {
                        throw failure
                    } catch (failure: Exception) {
                        status = failure.message ?: "Could not save subscription source."
                    } finally { busy = false }
                }
            }) { Text("Save source") }

            sourceList.forEach { source ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(source.displayName, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    TextButton(enabled = !busy, onClick = {
                        busy = true
                        status = null
                        fetchedContent = ""
                        fetchedSourceId = null
                        scope.launch {
                            try {
                                val url = sources.getUrl(source.id)
                                val content = fetcher.fetch(url, userAgent)
                                sources.recordFetchResult(source.id, true, "Fetched and validated; review before import")
                                fetchedContent = content
                                fetchedSourceId = source.id
                                status = "Fetched and validated content. Review below before importing."
                            } catch (failure: CancellationException) {
                                throw failure
                            } catch (failure: Exception) {
                                val message = failure.message ?: "Subscription fetch failed."
                                try {
                                    sources.recordFetchResult(source.id, false, message)
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    // Preserve the original fetch failure without exposing URL-bearing storage errors.
                                }
                                fetchedContent = ""
                                fetchedSourceId = null
                                status = message
                            } finally { busy = false }
                        }
                    }) { Text("Fetch") }
                    TextButton(enabled = !busy, onClick = {
                        busy = true
                        scope.launch {
                            try {
                                editTarget = source.id
                                editName = source.displayName
                                editUrl = sources.getUrl(source.id)
                                editOriginalUrl = editUrl
                                editError = null
                            } catch (failure: CancellationException) { throw failure }
                            catch (failure: Exception) { status = failure.message ?: "Could not open source details." }
                            finally { busy = false }
                        }
                    }) { Text("Edit") }
                    TextButton(enabled = !busy, onClick = { pendingDelete = source.id }) { Text("Delete") }
                }
                source.lastFetchStatus?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = if (it.startsWith("ERROR:")) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary) }
                source.lastFetchAtMillis?.let { Text("Last fetch: ${java.text.DateFormat.getDateTimeInstance().format(java.util.Date(it))}", style = MaterialTheme.typography.labelSmall) }
            }

            if (fetchedContent.isNotBlank() && fetchedSourceId != null) {
                Text("Fetched content review", style = MaterialTheme.typography.titleMedium)
                Text("Review the fetched entries below. Safe refresh adds only previously unseen profiles; existing profiles and metadata remain untouched, and removed entries are not deleted automatically.")
                TextField(
                    value = fetchedContent,
                    onValueChange = { fetchedContent = it.takeUtf8Bytes(com.nexo.nativeapp.migration.NativeSubscriptionContentParser.MAX_CONTENT_BYTES) },
                    label = { Text("Review content (1 MB maximum)") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 4,
                    enabled = !busy,
                )
                Button(enabled = !busy, onClick = {
                    val contentToRefresh = fetchedContent
                    busy = true
                    status = null
                    scope.launch {
                        try {
                            val result = withContext(Dispatchers.Default) { importer.refreshContent(contentToRefresh) }
                            status = "Added ${result.addedProfiles.size} new profiles; kept ${result.alreadyPresentCount} existing profiles unchanged. Removed entries are never deleted automatically."
                            fetchedContent = ""
                            fetchedSourceId = null
                        } catch (failure: CancellationException) { throw failure }
                        catch (failure: Exception) {
                            status = failure.message ?: "Subscription refresh failed."
                        } finally { busy = false }
                    }
                }) { Text(if (busy) "Refreshing…" else "Refresh: add new profiles only") }
                Button(enabled = !busy, onClick = {
                    val contentToImport = fetchedContent
                    busy = true
                    status = null
                    scope.launch {
                        try {
                            val count = withContext(Dispatchers.Default) { importer.importContent(contentToImport).size }
                            status = "Imported $count profiles. Existing profiles and Flutter VPN were not modified."
                            fetchedContent = ""
                            fetchedSourceId = null
                        } catch (failure: CancellationException) { throw failure }
                        catch (failure: Exception) {
                            status = failure.message ?: "Import failed."
                        } finally { busy = false }
                    }
                }) { Text(if (busy) "Working…" else "Import reviewed content (strict)") }
            }
            status?.let { Text(it, color = if (it.contains("failed", true) || it.contains("Could not", true)) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) }
            Button(enabled = !busy, onClick = onBack) { Text("Back") }
        }
    }

    editTarget?.let { id ->
        AlertDialog(
            onDismissRequest = { editTarget = null },
            title = { Text("Edit subscription source") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextField(editName, { editName = it.take(120) }, label = { Text("Source name") }, singleLine = true, enabled = !busy)
                TextField(editUrl, { editUrl = it.take(2048) }, label = { Text("HTTPS URL (encrypted at rest)") }, singleLine = true, enabled = !busy)
                editError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            } },
            confirmButton = { TextButton(enabled = !busy, onClick = {
                val nameToSave = editName
                val urlToSave = editUrl
                busy = true
                scope.launch {
                    try {
                        sources.update(id, nameToSave, urlToSave)
                        if (fetchedSourceId == id && editOriginalUrl != urlToSave.trim()) {
                            fetchedContent = ""
                            fetchedSourceId = null
                        }
                        status = "Subscription source updated."
                        editTarget = null
                    } catch (failure: CancellationException) { throw failure }
                    catch (failure: Exception) { editError = failure.message ?: "Could not update source." }
                    finally { busy = false }
                }
            }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { editTarget = null }) { Text("Cancel") } },
        )
    }

    pendingDelete?.let { id ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete subscription source?") },
            text = { Text("Delete this saved source and its encrypted URL? Imported profiles remain unchanged.") },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    pendingDelete = null
                    busy = true
                    scope.launch {
                        try {
                            sources.remove(id)
                            if (fetchedSourceId == id) {
                                fetchedContent = ""
                                fetchedSourceId = null
                            }
                            status = "Source deleted. Imported profiles were kept."
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            status = failure.message ?: "Could not delete source."
                        } finally {
                            busy = false
                        }
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } },
        )
    }
}
