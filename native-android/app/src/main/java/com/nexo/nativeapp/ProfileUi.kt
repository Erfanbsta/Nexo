package com.nexo.nativeapp

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexo.nativeapp.domain.ProfileReference
import com.nexo.nativeapp.domain.ProfileSummary
import com.nexo.nativeapp.domain.countryFlagFromName
import com.nexo.nativeapp.migration.NativeLegacyProfilePayloadCodec
import com.nexo.nativeapp.migration.ProfileSummaryReader
import com.nexo.nativeapp.security.ProfilePayloadCipher
import com.nexo.nativeapp.ui.theme.NexoConnected
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

/** Decrypts off the main thread and keeps only protocol and endpoint. */
@Composable
internal fun rememberProfileSummaries(
    profiles: List<ProfileReference>,
    cipher: ProfilePayloadCipher,
): Map<String, ProfileSummary> {
    val summaries by produceState(emptyMap<String, ProfileSummary>(), profiles) {
        value = withContext(Dispatchers.Default) {
            profiles.associate { profile ->
                profile.id to runCatching {
                    val bytes = cipher.decrypt(profile.secretKey)
                    val stored = try {
                        String(bytes, Charsets.UTF_8)
                    } finally {
                        bytes.fill(0)
                    }
                    ProfileSummaryReader.read(NativeLegacyProfilePayloadCodec.decodeOrNull(stored)?.uri ?: stored)
                }.getOrDefault(ProfileSummary("Unknown"))
            }
        }
    }
    return summaries
}

/** TCP connect time in milliseconds per profile; -1 means unreachable. Not a tunnel test. */
internal suspend fun measureTcpLatency(summaries: Map<String, ProfileSummary>): Map<String, Long> =
    coroutineScope {
        val limit = Semaphore(8)
        summaries.mapNotNull { (id, summary) ->
            val host = summary.host ?: return@mapNotNull null
            val port = summary.port ?: return@mapNotNull null
            async(Dispatchers.IO) {
                limit.withPermit {
                    currentCoroutineContext().ensureActive()
                    val latency = try {
                        Socket().use { socket ->
                            val address = InetSocketAddress(host, port)
                            val start = System.nanoTime()
                            socket.connect(address, 3_000)
                            currentCoroutineContext().ensureActive()
                            (System.nanoTime() - start) / 1_000_000
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        -1L
                    }
                    currentCoroutineContext().ensureActive()
                    id to latency
                }
            }
        }.awaitAll().toMap()
    }

@Composable
internal fun ProfileRow(
    profile: ProfileReference,
    summary: ProfileSummary?,
    selected: Boolean,
    latencyMillis: Long?,
    onClick: () -> Unit,
    onEdit: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(start = 16.dp, top = 10.dp, bottom = 10.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            val flag = countryFlagFromName(profile.displayName)
            if (flag != null) Text(flag, style = MaterialTheme.typography.titleLarge)
            else Icon(painterResource(R.drawable.ic_globe), null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
        }
        Column(Modifier.weight(1f)) {
            Text(profile.displayName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(summary?.protocol, if (selected) "Selected" else null).joinToString(" • "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (latencyMillis != null) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (latencyMillis >= 0) SignalBars(latencyMillis)
                Text(
                    if (latencyMillis < 0) "Timeout" else "$latencyMillis ms",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (latencyMillis < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        IconButton(onClick = onEdit) {
            Icon(painterResource(R.drawable.ic_edit), "Edit ${profile.displayName}", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SignalBars(latencyMillis: Long) {
    val level = when {
        latencyMillis < 150 -> 3
        latencyMillis < 400 -> 2
        else -> 1
    }
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
        for (bar in 1..3) {
            Box(
                Modifier.width(4.dp).height((4 + bar * 3).dp).clip(CircleShape)
                    .background(if (bar <= level) NexoConnected else MaterialTheme.colorScheme.outlineVariant),
            )
        }
    }
}
