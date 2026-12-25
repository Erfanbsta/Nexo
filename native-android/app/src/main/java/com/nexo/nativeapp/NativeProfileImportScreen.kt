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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.nexo.nativeapp.migration.NativeProfileImporter
import com.nexo.nativeapp.migration.NativeProfilePayloadParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

@Composable
internal fun NativeProfileImportScreen(
    importer: NativeProfileImporter,
    initialLink: String,
    onBack: () -> Unit,
) {
    var link by remember { mutableStateOf(initialLink) }
    LaunchedEffect(initialLink) { if (initialLink.isNotBlank()) link = initialLink }
    var displayName by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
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
                    withContext(Dispatchers.Default) { NativeProfilePayloadParser.parse(importedText) }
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

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Import profile", style = MaterialTheme.typography.headlineLarge)
                TextButton(onClick = onBack) { Text("Done") }
            }
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Paste a supported VLESS, VMess, Trojan, Shadowsocks or SOCKS share link, or raw Xray JSON config. Unsupported formats/options are rejected. The payload is validated and encrypted before Native metadata is saved; import does not connect or change the active VPN.", style = MaterialTheme.typography.bodyMedium)
            TextField(value = displayName, onValueChange = { displayName = it.take(120) }, label = { Text("Profile name (optional)") }, modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !importing && !loadingFile && !loadingClipboard && !scanningQr)
            OutlinedButton(modifier = Modifier.fillMaxWidth(), enabled = !importing && !loadingFile && !loadingClipboard && !scanningQr, onClick = { openProfileDocument.launch(arrayOf("text/*", "application/octet-stream")) }) { Text(if (loadingFile) "Loading profile file…" else "Open profile link or Xray JSON file") }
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
                                            NativeProfilePayloadParser.parse(scannedText)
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
                            withContext(Dispatchers.Default) { NativeProfilePayloadParser.parse(clipboardText) }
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
            TextField(value = link, onValueChange = { link = it.takeUtf8Bytes(NativeProfilePayloadParser.MAX_PAYLOAD_BYTES); error = null }, label = { Text("Profile link or Xray JSON config") }, modifier = Modifier.fillMaxWidth(), minLines = 3, enabled = !importing && !loadingFile && !loadingClipboard && !scanningQr)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(enabled = !importing && !loadingFile && !loadingClipboard && !scanningQr && link.isNotBlank(), onClick = {
                val payloadToImport = link
                val nameToImport = displayName
                importing = true
                error = null
                scope.launch {
                    try {
                        withContext(Dispatchers.Default) { importer.importPayload(payloadToImport, nameToImport) }
                        onBack()
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        error = failure.message ?: "Import failed. Please verify the link."
                    } finally {
                        importing = false
                    }
                }
            }) { Text(if (importing) "Importing…" else "Encrypt and import") }
            }
            }
        }
    }
}
