package com.nexo.nativeapp

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nexo.nativeapp.ui.components.ActionBar
import com.nexo.nativeapp.ui.components.BarAction
import com.nexo.nativeapp.ui.components.GlassCard
import com.nexo.nativeapp.ui.components.NexoMessages
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Floating controls for long-press selection: count, select all, share, copy and delete.
 * [onExport] returns the share links it could produce, which may be fewer than [selected].
 */
@Composable
internal fun ProfileSelectionPanel(
    selected: List<String>,
    selectableCount: Int,
    onSelectAll: () -> Unit,
    onClear: () -> Unit,
    onExport: suspend (List<String>) -> List<String>,
    onDelete: suspend (List<String>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val enabled = selected.isNotEmpty() && !busy

    fun attempt(failure: String, block: suspend () -> Unit) {
        busy = true
        scope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = failure
            } finally {
                busy = false
            }
        }
    }

    fun export(use: (String) -> Unit) = attempt("These configs could not be exported as share links.") {
        val ids = selected
        val links = onExport(ids)
        check(links.isNotEmpty())
        use(links.joinToString("\n"))
        if (links.size < ids.size) {
            NexoMessages.show("${ids.size - links.size} could not be exported")
        }
    }

    Column(modifier.padding(horizontal = 18.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        GlassCard {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${selected.size} selected", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = onSelectAll, enabled = selected.size < selectableCount) { Text("Select all") }
                TextButton(onClick = onClear) { Text("Cancel") }
            }
        }
        ActionBar(
            listOf(
                BarAction("Share", { export { shareText(context, it) } }, enabled),
                BarAction("Copy", { export { copySecret(context, it) } }, enabled),
                BarAction("Delete", { confirmDelete = true }, enabled, destructive = true),
            ),
        )
    }

    if (confirmDelete) {
        NexoDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(if (selected.size == 1) "Delete 1 config?" else "Delete ${selected.size} configs?") },
            text = { Text("This removes them from this device. Subscription configs may return on the next update. A running VPN connection is not changed.") },
            confirmButton = {
                DialogConfirm(destructive = true, onClick = {
                    confirmDelete = false
                    val ids = selected
                    attempt("The configs could not be deleted.") {
                        onDelete(ids)
                        onClear()
                    }
                }) { Text("Delete") }
            },
            dismissButton = { DialogDismiss(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }

    error?.let { message ->
        NexoDialog(
            onDismissRequest = { error = null },
            title = { Text("Action failed") },
            text = { Text(message) },
            confirmButton = { DialogConfirm(onClick = { error = null }) { Text("OK") } },
        )
    }
}

private fun shareText(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, "Share configs"))
}

/** Share links contain credentials, so Android is asked not to preview them. */
private fun copySecret(context: Context, text: String) {
    val clip = ClipData.newPlainText("Nexo configs", text)
    if (Build.VERSION.SDK_INT >= 24) {
        clip.description.extras = PersistableBundle().apply {
            val key = if (Build.VERSION.SDK_INT >= 33) ClipDescription.EXTRA_IS_SENSITIVE else "android.content.extra.IS_SENSITIVE"
            putBoolean(key, true)
        }
    }
    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
    if (Build.VERSION.SDK_INT < 33) NexoMessages.show("Copied")
}
