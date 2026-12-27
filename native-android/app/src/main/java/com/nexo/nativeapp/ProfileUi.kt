package com.nexo.nativeapp

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ProfileRow(
    profile: ProfileReference,
    summary: ProfileSummary?,
    selected: Boolean,
    latencyMillis: Long?,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    pending: Boolean = false,
    detail: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    isMultiSelected: Boolean = false,
) {
    Row(
        Modifier.fillMaxWidth()
            .background(if (isMultiSelected) MaterialTheme.colorScheme.tertiaryContainer else if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f) else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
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
                listOfNotNull(summary?.protocol, detail).joinToString(" • "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (pending) {
            CircularProgressIndicator(
                Modifier.size(18.dp).semantics { contentDescription = "Testing ping" },
                strokeWidth = 2.dp,
            )
        } else if (latencyMillis != null) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (latencyMillis >= 0) SignalBars(latencyMillis)
                AnimatedContent(
                    targetState = latencyMillis,
                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                    label = "profile-latency",
                ) { measured ->
                    Text(
                        when { measured < 0 -> "Timeout"; measured < 150 -> "Good"; measured < 400 -> "Fair"; else -> "Poor" },
                        style = MaterialTheme.typography.labelMedium,
                        color = when { measured < 0 -> Color(0xFFD94343); measured < 150 -> Color(0xFF20A464); measured < 400 -> Color(0xFFE2A000); else -> Color(0xFFD94343) },
                    )
                }
            }
        }
        if (trailing != null) trailing() else IconButton(onClick = onEdit) {
            Icon(painterResource(R.drawable.ic_edit), "Edit ${profile.displayName}", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SignalBars(latencyMillis: Long) {
    val level = when {
        latencyMillis < 0 || latencyMillis < 150 -> 3
        latencyMillis < 400 -> 2
        else -> 1
    }
    val signalColor = when { latencyMillis < 0 -> Color(0xFFD94343); latencyMillis < 150 -> Color(0xFF20A464); latencyMillis < 400 -> Color(0xFFE2A000); else -> Color(0xFFD94343) }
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
                    .background(if (bar <= level) signalColor else MaterialTheme.colorScheme.outlineVariant),
            )
        }
    }
}
