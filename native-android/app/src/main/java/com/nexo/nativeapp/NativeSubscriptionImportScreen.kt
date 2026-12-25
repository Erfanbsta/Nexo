package com.nexo.nativeapp

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.Dispatchers
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import com.nexo.nativeapp.migration.NativeSubscriptionImporter
import com.nexo.nativeapp.migration.NativeSubscriptionContentParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun NativeSubscriptionImportScreen(
    importer: NativeSubscriptionImporter,
    onBack: () -> Unit,
) {
    var content by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<String?>(null) }
    var importing by remember { mutableStateOf(false) }
    var loadingFile by remember { mutableStateOf(false) }
    var loadingClipboard by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val openSubscriptionDocument = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            loadingFile = true
            scope.launch {
                try {
                    val loaded = withContext(Dispatchers.IO) {
                        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                            val output = WipingByteArrayOutputStream()
                            try {
                                val buffer = ByteArray(8192)
                                try {
                                    var total = 0
                                    while (true) {
                                        kotlinx.coroutines.currentCoroutineContext().ensureActive()
                                        val count = input.read(buffer)
                                        if (count < 0) break
                                        total += count
                                        require(total <= NativeSubscriptionContentParser.MAX_CONTENT_BYTES) {
                                            "Subscription file is too large (maximum 1 MB)."
                                        }
                                        output.write(buffer, 0, count)
                                    }
                                } finally {
                                    buffer.fill(0)
                                }
                                output.toByteArray()
                            } finally {
                                // Subscription files can contain server credentials and tokens.
                                output.wipe()
                            }
                        } ?: error("Could not read selected subscription file.")
                        try {
                            decodeUtf8Strict(bytes, "Selected subscription file is not valid UTF-8.")
                        } finally {
                            bytes.fill(0)
                        }
                    }
                    withContext(Dispatchers.Default) { NativeSubscriptionContentParser.parse(loaded) }
                    content = loaded
                    error = null
                    result = null
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    error = failure.message ?: "Could not load subscription content."
                } finally {
                    loadingFile = false
                }
            }
        } else {
            loadingFile = false
        }
    }

    Surface(Modifier.fillMaxSize(), color = androidx.compose.ui.graphics.Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Import subscription", style = MaterialTheme.typography.headlineLarge)
                TextButton(onClick = onBack) { Text("Done") }
            }
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "Paste already-downloaded plain-text or Base64 VLESS subscription content. " +
                    "All entries are validated and encrypted before an atomic metadata import. " +
                    "This screen does not fetch a URL, refresh a subscription, or connect VPN.",
                style = MaterialTheme.typography.bodyMedium,
            )
            OutlinedButton(modifier = Modifier.fillMaxWidth(), enabled = !importing && !loadingFile && !loadingClipboard, onClick = { openSubscriptionDocument.launch(arrayOf("text/*", "application/octet-stream")) }) { Text("Open subscription file") }
            OutlinedButton(modifier = Modifier.fillMaxWidth(), enabled = !importing && !loadingFile && !loadingClipboard, onClick = {
                val clipboardText = clipboard.getText()?.text?.trim().orEmpty()
                if (clipboardText.isBlank()) {
                    error = "Clipboard is empty."
                } else {
                    loadingClipboard = true
                    scope.launch {
                        try {
                            withContext(Dispatchers.Default) { NativeSubscriptionContentParser.parse(clipboardText) }
                            content = clipboardText
                            error = null
                            result = null
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            error = failure.message ?: "Clipboard does not contain valid subscription content."
                        } finally {
                            loadingClipboard = false
                        }
                    }
                }
            }) { Text(if (loadingClipboard) "Checking clipboard…" else "Paste from clipboard") }
            TextField(
                value = content,
                onValueChange = { content = it.takeUtf8Bytes(NativeSubscriptionContentParser.MAX_CONTENT_BYTES); error = null; result = null },
                label = { Text("Subscription content") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 5,
            )
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            result?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            Button(enabled = !importing && !loadingFile && !loadingClipboard && content.isNotBlank(), onClick = {
                importing = true
                error = null
                result = null
                scope.launch {
                    try {
                        val imported = withContext(Dispatchers.Default) { importer.importContentDetailed(content) }
                        result = "Imported ${imported.profiles.size} profiles; ${imported.skippedCount} invalid or unsupported entries skipped."
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        error = failure.message ?: "Subscription content import failed."
                    } finally {
                        importing = false
                    }
                }
            }) { Text(if (importing) "Validating and importing…" else "Validate and import") }
            }
            }
        }
    }
}
