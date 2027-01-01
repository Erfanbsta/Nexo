package com.nexo.nativeapp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nexo.nativeapp.nativeengine.NativeGeoDataMetadataStore
import com.nexo.nativeapp.nativeengine.NativeGeoDataUpdater
import com.nexo.nativeapp.nativeengine.NativeVpnGeoDataRuntimeGate
import com.nexo.nativeapp.ui.components.GlassCard
import com.nexo.nativeapp.ui.components.InsetDivider
import com.nexo.nativeapp.ui.components.SectionCaption
import com.nexo.nativeapp.ui.components.PrimaryButton
import com.nexo.nativeapp.ui.components.RowIcon
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

@Composable
internal fun NativeGeoDataManagementCard(updater: NativeGeoDataUpdater) {
    val context = LocalContext.current.applicationContext
    val metadataStore = remember(context) { NativeGeoDataMetadataStore(context.filesDir) }
    val scope = rememberCoroutineScope()
    var installedTag by remember { mutableStateOf<String?>(null) }
    var installedAt by remember { mutableStateOf<Long?>(null) }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var messageIsError by remember { mutableStateOf(false) }

    LaunchedEffect(metadataStore) {
        val metadata = withContext(Dispatchers.IO) { metadataStore.read() }
        installedTag = metadata?.releaseTag
        installedAt = metadata?.installedAt
    }

    SectionCaption("Asset files")
    GlassCard {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                RowIcon(R.drawable.ic_globe)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("GeoIP & GeoSite", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("Loyalsoldier routing assets", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            InsetDivider()
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    installedTag?.let { "Installed release: $it" } ?: "Installed release: bundled data (version not recorded)",
                    style = MaterialTheme.typography.bodyMedium,
                )
                installedAt?.let {
                    Text(
                        "Last updated: ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(it))}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                "Disconnect the VPN before updating. New data is used when the next VPN session starts.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            message?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = if (messageIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryButton(
                    text = if (loading) "Updating…" else "Check & install",
                    onClick = {
                        if (NativeVpnGeoDataRuntimeGate.isActive()) {
                            message = "Disconnect the VPN before checking for updates."
                            messageIsError = true
                            return@PrimaryButton
                        }
                        loading = true
                        message = null
                        scope.launch {
                            try {
                                val result = updater.update()
                                val timestamp = System.currentTimeMillis()
                                installedTag = result.releaseTag
                                installedAt = timestamp
                                message = "GeoData updated successfully. The new files will be used on the next connection."
                                messageIsError = false
                                runCatching {
                                    withContext(Dispatchers.IO) { metadataStore.record(result.releaseTag, timestamp) }
                                }.onFailure {
                                    message = "GeoData was updated, but its version details could not be saved."
                                    messageIsError = true
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (failure: Exception) {
                                message = failure.message ?: "GeoData update failed. Existing files were kept."
                                messageIsError = true
                            } finally {
                                loading = false
                            }
                        }
                    },
                    enabled = !loading,
                    icon = R.drawable.ic_download,
                    modifier = Modifier.weight(1f),
                )
                if (loading) CircularProgressIndicator(strokeWidth = 2.dp)
            }
        }
    }
}
