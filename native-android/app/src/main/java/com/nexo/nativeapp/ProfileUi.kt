package com.nexo.nativeapp

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.material3.Surface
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
import kotlinx.coroutines.withContext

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
            val endpoint = summary?.let { details ->
                details.host?.let { host -> if (details.port != null) "$host:${details.port}" else host }
            }
            Text(
                listOfNotNull(summary?.protocol, endpoint, if (selected) "Selected" else null).joinToString(" • "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (latencyMillis != null) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (latencyMillis >= 0) SignalBars(latencyMillis)
                val latencyColor = when {
                    latencyMillis < 0 -> MaterialTheme.colorScheme.error
                    latencyMillis < 150 -> NexoConnected
                    latencyMillis < 400 -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Surface(
                    shape = CircleShape,
                    color = latencyColor.copy(alpha = 0.10f),
                ) {
                    AnimatedContent(
                        targetState = latencyMillis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                        label = "profile-latency",
                    ) { measured ->
                        Text(
                            if (measured < 0) "Timeout" else "$measured ms",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (measured < 0) MaterialTheme.colorScheme.error else latencyColor,
                        )
                    }
                }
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
            val targetHeight = (if (bar <= level) 4 + bar * 3 else 4).dp
            val animatedHeight by animateDpAsState(
                targetValue = targetHeight,
                animationSpec = tween(durationMillis = 240, delayMillis = bar * 65),
                label = "signal-bar-$bar",
            )
            Box(
                Modifier.width(4.dp).height(animatedHeight).clip(CircleShape)
                    .background(if (bar <= level) NexoConnected else MaterialTheme.colorScheme.outlineVariant),
            )
        }
    }
}
