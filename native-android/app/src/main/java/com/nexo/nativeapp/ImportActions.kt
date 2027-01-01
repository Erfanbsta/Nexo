package com.nexo.nativeapp

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.nexo.nativeapp.migration.NativeProfileImporter
import com.nexo.nativeapp.migration.NativeProfilePayloadParser
import com.nexo.nativeapp.migration.NativeSubscriptionImporter
import com.nexo.nativeapp.migration.NativeSubscriptionFetcher
import com.nexo.nativeapp.nativeengine.NativeWireGuardConfigConverter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A single share link or Xray JSON config belongs to the profile importer.
 * Multi-line clipboard content must go through the subscription parser even if its
 * first line is itself a perfectly valid share link; otherwise only that first
 * profile is persisted and the remaining lines are silently ignored.
 */
internal fun isSingleProfileClipboardPayload(text: String): Boolean {
    val normalized = text.trim().removePrefix("\uFEFF")
    if (normalized.startsWith("{") && runCatching {
            val tokenizer = org.json.JSONTokener(normalized)
            tokenizer.nextValue() is org.json.JSONObject && tokenizer.nextClean() == '\u0000'
        }.getOrDefault(false)
    ) {
        return true // a complete pretty-printed Xray JSON object is one profile.
    }
    if (NativeWireGuardConfigConverter.isQuickConfig(normalized)) return true
    if (normalized.startsWith("[")) return false // an array of configs
    val entries = normalized.lineSequence()
        .map { it.trim().removePrefix("\uFEFF") }
        .filter { it.isNotEmpty() && !it.startsWith("#") }
        .toList()
    return entries.size == 1 &&
        Regex("(?i)[a-z0-9+.-]+://").findAll(entries.single()).count() <= 1
}

/** Imports one profile, or a list of links (plain or Base64), and describes the result. */
internal suspend fun importConfiguration(
    text: String,
    name: String,
    importer: NativeProfileImporter,
    subscriptionImporter: NativeSubscriptionImporter,
): String = withContext(Dispatchers.Default) {
    // A single link or config goes straight to the importer, so a failure says what is wrong.
    if (isSingleProfileClipboardPayload(text) && ("://" in text || text.trimStart().startsWith("{") ||
            NativeWireGuardConfigConverter.isQuickConfig(text))) {
        importer.importPayload(text, name)
        "Config imported."
    } else {
        val imported = subscriptionImporter.importContentDetailed(text)
        "Imported ${imported.profiles.size} configs; ${imported.alreadyPresentCount} already present; ${imported.skippedCount} invalid or unsupported entries skipped."
    }
}

internal class ImportActions(
    val scanQr: () -> Unit,
    val pasteClipboard: () -> Unit,
    val openFile: () -> Unit,
)

/** Direct imports used by the Home "+" menu. */
@Composable
internal fun rememberImportActions(
    importer: NativeProfileImporter,
    subscriptionImporter: NativeSubscriptionImporter,
    onSubscriptionUrl: (String) -> Unit,
    onResult: (message: String, success: Boolean) -> Unit,
): ImportActions {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }

    fun startImport(load: suspend () -> String) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                onResult(importConfiguration(load(), "", importer, subscriptionImporter), true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                onResult(failure.message ?: "Import failed.", false)
            } finally {
                busy = false
            }
        }
    }

    val document = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) startImport {
            withContext(Dispatchers.IO) {
                val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                    val output = WipingByteArrayOutputStream()
                    val buffer = ByteArray(4096)
                    try {
                        var total = 0
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            require(total <= NativeProfilePayloadParser.MAX_PAYLOAD_BYTES) {
                                "Selected file is too large (maximum 1 MB)."
                            }
                            output.write(buffer, 0, count)
                        }
                        output.toByteArray()
                    } finally {
                        buffer.fill(0)
                        output.wipe()
                    }
                } ?: error("Could not read selected file.")
                try {
                    decodeUtf8Strict(bytes, "Selected file is not valid UTF-8.").trim()
                } finally {
                    bytes.fill(0)
                }
            }
        }
    }

    return ImportActions(
        scanQr = {
            val unavailable = "QR scanner is unavailable. Check Google Play services, or use clipboard or file import."
            try {
                val options = GmsBarcodeScannerOptions.Builder()
                    .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                    .enableAutoZoom()
                    .build()
                GmsBarcodeScanning.getClient(context, options).startScan()
                    .addOnSuccessListener { barcode ->
                        val text = barcode.rawValue?.trim().orEmpty()
                        if (text.isBlank()) onResult("QR code did not contain any text.", false)
                        else startImport { text }
                    }
                    .addOnFailureListener { onResult(unavailable, false) }
                    .addOnCanceledListener { /* Closing the scanner is not a failure. */ }
            } catch (_: Exception) {
                onResult(unavailable, false)
            }
        },
        pasteClipboard = {
            val text = clipboard.getText()?.text?.trim().orEmpty()
            when {
                text.isBlank() -> onResult("Clipboard is empty.", false)
                text.toByteArray(Charsets.UTF_8).size > NativeProfilePayloadParser.MAX_PAYLOAD_BYTES ->
                    onResult("Clipboard content is too large (maximum 1 MB).", false)
                NativeSubscriptionFetcher.isHttpsSubscriptionUrl(text) -> onSubscriptionUrl(text)
                else -> startImport { text }
            }
        },
        openFile = { document.launch(arrayOf("text/*", "application/json", "application/octet-stream")) },
    )
}
