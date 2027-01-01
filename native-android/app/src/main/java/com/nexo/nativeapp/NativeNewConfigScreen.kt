package com.nexo.nativeapp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nexo.nativeapp.migration.ConfigDraft
import com.nexo.nativeapp.migration.NativeProfileImporter
import com.nexo.nativeapp.ui.components.BackHeader
import com.nexo.nativeapp.ui.components.PrimaryButton
import com.nexo.nativeapp.ui.components.SegmentedTabs
import com.nexo.nativeapp.ui.components.screenInsetsPadding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Creates a config field by field. */
@Composable
internal fun NativeNewConfigScreen(importer: NativeProfileImporter, onBack: () -> Unit) {
    var draft by remember { mutableStateOf(ConfigDraft()) }
    var kind by rememberSaveable { mutableStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).screenInsetsPadding()
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        BackHeader(onBack, "New config")
        SegmentedTabs(
            listOf("Xray", "MasterDNS"),
            kind,
            { kind = it; error = null },
        )
        if (kind == 1) {
            MasterDnsForm(importer, onSaved = onBack)
        } else {
            ConfigForm(draft, enabled = !saving) { draft = it; error = null }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            PrimaryButton(
                if (saving) "Saving…" else "Save",
                enabled = !saving && draft.address.isNotBlank(),
                onClick = {
                    saving = true
                    error = null
                    scope.launch {
                        try {
                            val link = draft.toLink()
                            withContext(Dispatchers.Default) { importer.importPayload(link, draft.name) }
                            onBack()
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: IllegalArgumentException) {
                            // Validation messages name the field and never include credentials.
                            error = failure.message ?: "Check the fields and try again."
                        } catch (_: Exception) {
                            error = "Could not save this config."
                        } finally {
                            saving = false
                        }
                    }
                },
            )
        }
    }
}
