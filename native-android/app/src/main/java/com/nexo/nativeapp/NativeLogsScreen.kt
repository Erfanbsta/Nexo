package com.nexo.nativeapp

import com.nexo.nativeapp.ui.components.screenInsetsPadding
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import com.nexo.nativeapp.ui.components.NexoDialog
import com.nexo.nativeapp.ui.components.DialogConfirm
import com.nexo.nativeapp.ui.components.DialogDismiss
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.nexo.nativeapp.nativeengine.NativeDiagnosticsLogStore
import com.nexo.nativeapp.ui.components.ActionBar
import com.nexo.nativeapp.ui.components.BackHeader
import com.nexo.nativeapp.ui.components.BarAction
import com.nexo.nativeapp.ui.components.GlassCard

@Composable
internal fun NativeLogsScreen(onBack: () -> Unit) {
    val entries by NativeDiagnosticsLogStore.entries.collectAsState()
    val clipboard = LocalClipboardManager.current
    var confirmClear by remember { mutableStateOf(false) }
    if (confirmClear) {
        NexoDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear connection logs?") },
            text = { Text("This removes the diagnostic history held in memory on this device. It cannot be restored.") },
            confirmButton = {
                DialogConfirm(destructive = true, onClick = {
                    NativeDiagnosticsLogStore.clear()
                    confirmClear = false
                }) { Text("Clear logs") }
            },
            dismissButton = { DialogDismiss(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).screenInsetsPadding().padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        BackHeader(onBack, "Connection log")
        GlassCard {
            if (entries.isEmpty()) {
                Text(
                    "No connection logs yet. Try connecting, then return here.",
                    Modifier.padding(16.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                SelectionContainer {
                    Column {
                        entries.takeLast(100).forEachIndexed { index, entry ->
                            if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                            val severe = entry.level == "WARN" || entry.level == "ERROR"
                            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(
                                        entry.level,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (severe) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                    )
                                    Text(entry.time, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(
                                    entry.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (severe) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
        }
        ActionBar(
            listOf(
                BarAction("Copy logs", { clipboard.setText(AnnotatedString(diagnosticReport(entries))) }, enabled = entries.isNotEmpty()),
                BarAction("Clear", { confirmClear = true }, enabled = entries.isNotEmpty(), destructive = true),
            ),
        )
        Text(
            "Logs stay in memory on this device only.",
            Modifier.padding(horizontal = 6.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun diagnosticReport(entries: List<NativeDiagnosticsLogStore.Entry>): String = buildString {
    appendLine("Nexo diagnostic report")
    appendLine("App version: ${BuildConfig.VERSION_NAME}")
    appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
    appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
    appendLine("Supported ABIs: ${Build.SUPPORTED_ABIS.take(4).joinToString()}")
    appendLine("Captured at: ${java.util.Date()}")
    appendLine("Entries included: ${entries.size}")
    appendLine("Sensitive profile data and network endpoints are redacted.")
    appendLine()
    append(entries.joinToString("\n") { "[${it.time}] ${it.level}: ${it.message}" })
}
