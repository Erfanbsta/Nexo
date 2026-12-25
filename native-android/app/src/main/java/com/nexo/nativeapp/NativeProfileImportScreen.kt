package com.nexo.nativeapp

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.Dispatchers
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.nexo.nativeapp.migration.NativeProfileImporter
import com.nexo.nativeapp.migration.NativeSubscriptionImporter
import com.nexo.nativeapp.migration.NativeSubscriptionContentParser
import com.nexo.nativeapp.ui.components.BackHeader
import com.nexo.nativeapp.ui.components.GlassCard
import com.nexo.nativeapp.ui.components.PrimaryButton
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.size
import com.nexo.nativeapp.migration.NativeProfilePayloadParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

@Composable
internal fun NativeProfileImportScreen(
    importer: NativeProfileImporter,
    subscriptionImporter: NativeSubscriptionImporter,
    initialLink: String,
    onBack: () -> Unit,
) {
    var link by remember { mutableStateOf(initialLink) }
    LaunchedEffect(initialLink) { if (initialLink.isNotBlank()) link = initialLink }
    var displayName by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }
    var importing by remember { mutableStateOf(false) }
    var loadingFile by remember { mutableStateOf(false) }
    var loadingClipboard by remember { mutableStateOf(false) }
    var scanningQr by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val openProfileDocument = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                loadingFile = true
                try {
                    val importedText = withContext(Dispatchers.IO) {
                        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                            val output = WipingByteArrayOutputStream()
                            try {
                                val buffer = ByteArray(4096)
                                try {
                                    var total = 0
                                    while (true) {
                                        currentCoroutineContext().ensureActive()
                                        val count = input.read(buffer)
                                        if (count < 0) break
                                        total += count
                                        require(total <= NativeProfilePayloadParser.MAX_PAYLOAD_BYTES) {
                                            "Selected profile payload is too large (maximum 1 MB)."
                                        }
                                        output.write(buffer, 0, count)
                                    }
                                } finally {
                                    buffer.fill(0)
                                }
                                output.toByteArray()
                            } finally {
                                output.wipe()
                            }
                        } ?: error("Could not read selected file.")
                        try {
                            decodeUtf8Strict(bytes, "Selected profile file is not valid UTF-8.").trim()
                        } finally {
                            bytes.fill(0)
                        }
                    }
                    withContext(Dispatchers.Default) { validateImportText(importedText) }
                    link = importedText
                    error = null
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    error = failure.message ?: "Could not load profile link from file."
                } finally {
                    loadingFile = false
                }
            }
        } else {
            loadingFile = false
        }
    }

    val idle = !importing && !loadingFile && !loadingClipboard && !scanningQr
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        BackHeader(onBack)
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(painterResource(R.drawable.ic_link), null, Modifier.size(84.dp), tint = MaterialTheme.colorScheme.primary)
            Text("Import manually", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text("Enter a configuration link or profile text", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text("CONFIGURATION", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextField(value = link, onValueChange = { link = it.takeUtf8Bytes(NativeProfilePayloadParser.MAX_PAYLOAD_BYTES); error = null; success = null }, placeholder = { Text("Enter a configuration link, base64 text or Xray JSON.") }, modifier = Modifier.fillMaxWidth(), minLines = 4, maxLines = 10, enabled = idle)
        TextField(value = displayName, onValueChange = { displayName = it.take(120) }, label = { Text("Profile name (optional, single profile)") }, modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = idle)
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        success?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium) }
        PrimaryButton(if (importing) "Importing…" else "Import configuration", {
            val payloadToImport = link
            val nameToImport = displayName
            importing = true
            error = null
            success = null
            scope.launch {
                try {
                    withContext(Dispatchers.Default) {
                        if (runCatching { NativeProfilePayloadParser.parse(payloadToImport) }.isSuccess) {
                            importer.importPayload(payloadToImport, nameToImport)
                            null
                        } else {
                            val imported = subscriptionImporter.importContentDetailed(payloadToImport)
                            "Imported ${imported.profiles.size} profiles; ${imported.skippedCount} invalid or unsupported entries skipped."
                        }
                    }?.let { success = it } ?: onBack()
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    error = failure.message ?: "Import failed. Please verify the text."
                } finally {
                    importing = false
                }
            }
        }, enabled = idle && link.isNotBlank())
        OutlinedButton(modifier = Modifier.fillMaxWidth(), enabled = idle, onClick = { openProfileDocument.launch(arrayOf("text/*", "application/octet-stream")) }) { Text(if (loadingFile) "Loading file…" else "Open file") }
            OutlinedButton(modifier = Modifier.fillMaxWidth(), enabled = !importing && !loadingFile && !loadingClipboard && !scanningQr, onClick = {
                scanningQr = true
                try {
                    val options = GmsBarcodeScannerOptions.Builder()
                        .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                        .enableAutoZoom()
                        .build()
                    GmsBarcodeScanning.getClient(context, options).startScan()
                        .addOnSuccessListener { barcode ->
                            val scannedText = barcode.rawValue?.trim().orEmpty()
                            if (scannedText.isBlank()) {
                                error = "QR code did not contain any text."
                                scanningQr = false
                            } else {
                                scope.launch {
                                    try {
                                        withContext(Dispatchers.Default) {
                                            validateImportText(scannedText)
                                        }
                                        link = scannedText
                                        error = null
                                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                        throw cancelled
                                    } catch (failure: Exception) {
                                        error = failure.message ?: "QR code does not contain a supported profile."
                                    } finally {
                                        scanningQr = false
                                    }
                                }
                            }
                        }
                        .addOnCanceledListener { scanningQr = false }
                        .addOnFailureListener {
                            scanningQr = false
                            error = "QR scanner is unavailable. Check Google Play services, or use clipboard/file import instead."
                        }
                } catch (_: Exception) {
                    scanningQr = false
                    error = "QR scanner could not be started. Use clipboard or file import instead."
                }
            }) { Text(if (scanningQr) "Opening QR scanner…" else "Scan profile QR code") }
            OutlinedButton(modifier = Modifier.fillMaxWidth(), enabled = !importing && !loadingFile && !loadingClipboard && !scanningQr, onClick = {
                val clipboardText = clipboard.getText()?.text?.trim().orEmpty()
                if (clipboardText.isBlank()) {
                    error = "Clipboard is empty."
                } else {
                    loadingClipboard = true
                    scope.launch {
                        try {
                            withContext(Dispatchers.Default) { validateImportText(clipboardText) }
                            link = clipboardText
                            error = null
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            error = failure.message ?: "Clipboard does not contain a supported profile."
                        } finally {
                            loadingClipboard = false
                        }
                    }
                }
            }) { Text(if (loadingClipboard) "Checking clipboard…" else "Paste from clipboard") }
        GlassCard {
            Text(
                "Supported: VLESS • VMess • Trojan • Shadowsocks • SOCKS links • Base64 lists • Xray JSON",
                Modifier.padding(16.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Accepts one profile or a list of links (plain or Base64). Throws when neither is valid. */
private fun validateImportText(text: String) {
    if (runCatching { NativeProfilePayloadParser.parse(text) }.isFailure) {
        NativeSubscriptionContentParser.parse(text)
    }
}
