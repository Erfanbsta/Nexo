package com.nexo.nativeapp

import com.nexo.nativeapp.ui.components.screenInsetsPadding
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.nexo.nativeapp.ui.components.NexoDialog
import com.nexo.nativeapp.ui.components.DialogConfirm
import com.nexo.nativeapp.ui.components.DialogDismiss
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nexo.nativeapp.domain.QrCode
import com.nexo.nativeapp.migration.NativeProfilePayloadParser
import com.nexo.nativeapp.migration.ShareLinkFields
import com.nexo.nativeapp.migration.ShareLinkValues
import com.nexo.nativeapp.ui.components.ActionBar
import com.nexo.nativeapp.ui.components.BackHeader
import com.nexo.nativeapp.ui.components.BarAction
import com.nexo.nativeapp.ui.components.GlassCard
import com.nexo.nativeapp.ui.components.InsetDivider
import com.nexo.nativeapp.ui.components.LabeledField
import com.nexo.nativeapp.ui.components.NavRow
import com.nexo.nativeapp.ui.components.NexoTextField
import com.nexo.nativeapp.ui.components.PrimaryButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class Notice(val title: String, val text: String)

/**
 * Field editor for a share link, with the raw config behind "Advanced". The plaintext payload
 * is held only in this screen's transient state and re-encrypted on save.
 */
@Composable
internal fun NativeProfileEditScreen(
    profileName: String,
    groupName: String?,
    initialPayload: String,
    onSavePayload: suspend (String) -> Unit,
    onRename: suspend (String) -> Unit,
    onSetGroup: suspend (String) -> Unit,
    onTest: suspend () -> String,
    onExport: suspend () -> String,
    onDuplicate: suspend () -> Unit,
    onDelete: suspend () -> Unit,
    onBack: () -> Unit,
) {
    var name by remember(profileName) { mutableStateOf(profileName) }
    // [base] is the raw text; [fields] holds what the user typed on top of it.
    var base by remember(initialPayload) { mutableStateOf(initialPayload) }
    var fields by remember(initialPayload) { mutableStateOf(ShareLinkFields.read(initialPayload)) }
    var secretVisible by remember { mutableStateOf(false) }
    var advancedOpen by remember { mutableStateOf(fields == null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<Notice?>(null) }
    var qr by remember { mutableStateOf<Array<BooleanArray>?>(null) }
    var groupDraft by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    fun payload(): String = fields?.let { ShareLinkFields.write(base, it) } ?: base
    val rawText = runCatching { payload() }.getOrDefault(base)
    val dirty = name != profileName || rawText != initialPayload ||
        fields?.let { it != ShareLinkFields.read(base) } == true

    fun edit(change: (ShareLinkValues) -> ShareLinkValues) {
        fields = fields?.let(change)
        error = null
    }

    fun attempt(failureTitle: String, block: suspend CoroutineScope.() -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                // Raw exception text can echo parts of a config, so it is not shown.
                notice = Notice(failureTitle, "Please try again.")
            } finally {
                busy = false
            }
        }
    }

    // Leaving with edits asks first; leaving while a save is running is ignored.
    fun requestBack() {
        if (busy) return
        if (dirty) {
            confirmDiscard = true
            return
        }
        onBack()
    }
    BackHandler(enabled = dirty || busy) { requestBack() }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).screenInsetsPadding().padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        BackHeader({ requestBack() }, "Edit config")
        GlassCard {
            LabeledField("Name", name, { name = it.take(120); error = null }, enabled = !busy)
            fields?.let { values ->
                InsetDivider(16.dp)
                LabeledField("Address", values.address, { text -> edit { it.copy(address = text.take(253)) } }, enabled = !busy, keyboardType = KeyboardType.Uri)
                InsetDivider(16.dp)
                LabeledField("Port", values.port, { text -> edit { it.copy(port = text.filter(Char::isDigit).take(5)) } }, enabled = !busy, keyboardType = KeyboardType.Number)
                values.secret?.let { secret ->
                    InsetDivider(16.dp)
                    LabeledField(
                        ShareLinkFields.secretLabel(base),
                        secret,
                        { text -> edit { it.copy(secret = text.take(1024)) } },
                        enabled = !busy,
                        masked = !secretVisible,
                        trailing = {
                            TextButton(onClick = { secretVisible = !secretVisible }) { Text(if (secretVisible) "Hide" else "Show") }
                        },
                    )
                }
                values.sni?.let { sni ->
                    InsetDivider(16.dp)
                    LabeledField("SNI", sni, { text -> edit { it.copy(sni = text.take(253)) } }, enabled = !busy, keyboardType = KeyboardType.Uri)
                }
            }
        }
        GlassCard {
            NavRow(
                R.drawable.ic_chip,
                if (testing) "Testing…" else "Test config",
                if (dirty) "Save first" else null,
                onClick = {
                    if (!dirty) {
                        attempt("Config test failed") {
                            testing = true
                            try {
                                notice = Notice("Xray config test", onTest())
                            } finally {
                                testing = false
                            }
                        }
                    }
                },
            )
            InsetDivider()
            NavRow(R.drawable.ic_file, "Advanced (raw config)", if (advancedOpen) "Hide" else null, onClick = { advancedOpen = !advancedOpen })
            if (advancedOpen) {
                Text(
                    "Keep the full configuration intact when changing one value. Removing transport, TLS or authentication fields can stop the config from connecting.",
                    Modifier.padding(horizontal = 16.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                NexoTextField(
                    value = rawText,
                    onValueChange = {
                        base = it.takeUtf8Bytes(NativeProfilePayloadParser.MAX_PAYLOAD_BYTES)
                        fields = ShareLinkFields.read(base)
                        error = null
                    },
                    placeholder = "Share link or Xray JSON",
                    minLines = 6,
                    enabled = !busy,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
            InsetDivider()
            NavRow(R.drawable.ic_list, "Group", groupName?.takeIf(String::isNotBlank) ?: "None", onClick = { groupDraft = groupName.orEmpty() })
            InsetDivider()
            NavRow(
                R.drawable.ic_clipboard,
                "Duplicate",
                onClick = {
                    attempt("Could not duplicate") {
                        onDuplicate()
                        notice = Notice("Config duplicated", "A copy was added to your configs.")
                    }
                },
            )
        }
        ActionBar(
            listOf(
                BarAction("Share QR", { attempt("Cannot show QR code") {
                    val link = onExport()
                    val modules = withContext(Dispatchers.Default) { runCatching { QrCode.encode(link) }.getOrNull() }
                    qr = modules
                    if (modules == null) notice = Notice("Cannot show QR code", "This config is too long for a QR code. Use Copy link instead.")
                } }, enabled = !busy),
                BarAction("Copy link", {
                    attempt("Copy failed") {
                        clipboard.setText(AnnotatedString(onExport()))
                        notice = Notice("Link copied", "It contains your connection credentials. Share it only with people you trust.")
                    }
                }, enabled = !busy),
                BarAction("Delete", { confirmDelete = true }, enabled = !busy, destructive = true),
            ),
        )
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        PrimaryButton(
            if (busy && !testing) "Please wait…" else "Save changes",
            enabled = !busy && dirty,
            onClick = save@{
                val newName = name.trim()
                val newPayload = runCatching {
                    require(newName.isNotEmpty()) { "Name cannot be empty." }
                    payload()
                }.getOrElse {
                    error = it.message ?: "Check the fields and try again."
                    return@save
                }
                busy = true
                error = null
                scope.launch {
                    try {
                        // Payload first: a rejected config must not leave a half-saved edit.
                        if (newPayload != initialPayload) {
                            withContext(Dispatchers.Default) { NativeProfilePayloadParser.parse(newPayload) }
                            onSavePayload(newPayload)
                        }
                        if (newName != profileName) onRename(newName)
                        onBack()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        error = "Could not save this configuration. Check that it uses a supported format and is not already saved, then try again."
                    } finally {
                        busy = false
                    }
                }
            },
        )
    }

    notice?.let {
        NexoDialog(
            onDismissRequest = { notice = null },
            title = { Text(it.title) },
            text = { Text(it.text) },
            confirmButton = { DialogConfirm(onClick = { notice = null }) { Text("OK") } },
        )
    }
    qr?.let { modules ->
        NexoDialog(
            onDismissRequest = { qr = null },
            title = { Text("Share QR") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    QrImage(modules)
                    Text("This code contains your connection credentials. Show it only to people you trust.", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { DialogConfirm(onClick = { qr = null }) { Text("Done") } },
        )
    }
    groupDraft?.let { draft ->
        NexoDialog(
            onDismissRequest = { groupDraft = null },
            title = { Text("Config group") },
            text = { NexoTextField(draft, { groupDraft = it.take(120) }, "Group name (blank clears)") },
            confirmButton = {
                DialogConfirm(onClick = {
                    groupDraft = null
                    attempt("Group update failed") { onSetGroup(draft.trim()) }
                }) { Text("Save") }
            },
            dismissButton = { DialogDismiss(onClick = { groupDraft = null }) { Text("Cancel") } },
        )
    }
    if (confirmDiscard) {
        NexoDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Discard unsaved changes?") },
            text = { Text("Your edits have not been saved.") },
            confirmButton = {
                DialogConfirm(destructive = true, onClick = {
                    confirmDiscard = false
                    onBack()
                }) { Text("Discard") }
            },
            dismissButton = { DialogDismiss(onClick = { confirmDiscard = false }) { Text("Keep editing") } },
        )
    }
    if (confirmDelete) {
        NexoDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this config?") },
            text = { Text("\"$profileName\" will be removed from this device.") },
            confirmButton = {
                DialogConfirm(destructive = true, onClick = {
                    confirmDelete = false
                    attempt("Delete failed") {
                        onDelete()
                        onBack()
                    }
                }) { Text("Delete") }
            },
            dismissButton = { DialogDismiss(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

/** Black on white regardless of theme, with the four-module quiet zone scanners expect. */
@Composable
private fun QrImage(modules: Array<BooleanArray>) {
    Canvas(
        Modifier.fillMaxWidth().aspectRatio(1f).background(Color.White)
            .semantics { contentDescription = "QR code for this config" },
    ) {
        val cell = size.minDimension / (modules.size + 8)
        modules.forEachIndexed { y, row ->
            row.forEachIndexed { x, dark ->
                if (dark) {
                    drawRect(
                        Color.Black,
                        topLeft = Offset((x + 4) * cell, (y + 4) * cell),
                        // Slight overlap avoids hairline gaps between neighbouring modules.
                        size = Size(cell + 0.5f, cell + 0.5f),
                    )
                }
            }
        }
    }
}
