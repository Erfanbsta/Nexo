package com.nexo.nativeapp

import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.border
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateValue
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.animateColorAsState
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
    reduceMotion: Boolean = false,
    detail: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    selectionMode: Boolean = false,
    checked: Boolean = false,
) {
    val accent = MaterialTheme.colorScheme.primary
    val highlighted = if (selectionMode) checked else selected
    val fill by animateColorAsState(
        if (highlighted) accent.copy(alpha = if (selectionMode) 0.10f else 0.16f) else Color.Transparent,
        tween(if (reduceMotion) 0 else 200),
        label = "profile-fill",
    )
    val showMarker = selected && !selectionMode
    Row(
        Modifier.fillMaxWidth()
            .background(fill)
            // A bar at the leading edge marks the server that Connect will use.
            .drawBehind {
                if (showMarker) {
                    val width = 5.dp.toPx()
                    val inset = 10.dp.toPx()
                    drawRoundRect(
                        color = accent,
                        topLeft = Offset(if (layoutDirection == LayoutDirection.Ltr) 4.dp.toPx() else size.width - 4.dp.toPx() - width, inset),
                        size = Size(width, size.height - inset * 2),
                        cornerRadius = CornerRadius(width / 2),
                    )
                }
            }
            .combinedClickable(
                role = if (selectionMode) Role.Checkbox else Role.RadioButton,
                onLongClickLabel = if (onLongClick != null) "Select servers" else null,
                onLongClick = onLongClick,
                onClick = onClick,
            )
            .semantics { this.selected = highlighted }
            .padding(start = 16.dp, top = 10.dp, bottom = 10.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (selectionMode) {
            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                if (checked) {
                    Icon(painterResource(R.drawable.ic_check_circle), null, Modifier.size(28.dp), tint = accent)
                } else {
                    Box(Modifier.size(24.dp).border(2.dp, MaterialTheme.colorScheme.outline, CircleShape))
                }
            }
        } else {
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)
                    .then(if (selected) Modifier.border(2.dp, accent, CircleShape) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                val flag = countryFlagFromName(profile.displayName)
                if (flag != null) Text(flag, style = MaterialTheme.typography.titleLarge)
                else Icon(painterResource(R.drawable.ic_globe), null, Modifier.size(22.dp), tint = accent)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                profile.displayName,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (showMarker) FontWeight.Bold else FontWeight.SemiBold,
                color = if (showMarker) accent else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOfNotNull(summary?.protocol, detail).joinToString(" • "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (pending || latencyMillis != null) SignalBars(if (pending) null else latencyMillis, reduceMotion)
        if (!selectionMode) {
            if (trailing != null) trailing() else IconButton(onClick = onEdit) {
                Icon(painterResource(R.drawable.ic_edit), "Edit ${profile.displayName}", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            Spacer(Modifier.width(6.dp))
        }
    }
}

private val SignalGood = Color(0xFF12B76A)
private val SignalSlow = Color(0xFFF5B301)
private val SignalFailed = Color(0xFFE5484D)

/**
 * Four ascending bars without a number. While [latencyMillis] is null the bars light up
 * one after another; a result fills them green or yellow by delay, and red means timeout.
 */
@Composable
private fun SignalBars(latencyMillis: Long?, reduceMotion: Boolean) {
    val quality = latencyMillis?.let(::signalQuality)
    val color = when (quality?.tone) {
        SignalTone.GOOD -> SignalGood
        SignalTone.SLOW -> SignalSlow
        SignalTone.FAILED -> SignalFailed
        null -> MaterialTheme.colorScheme.primary
    }
    val lit = when {
        quality != null -> quality.bars
        reduceMotion -> 2
        else -> {
            val step by rememberInfiniteTransition(label = "signal-search").animateValue(
                initialValue = 0,
                targetValue = 5,
                typeConverter = Int.VectorConverter,
                animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing)),
                label = "signal-search-step",
            )
            step
        }
    }
    val description = when {
        latencyMillis == null -> "Testing ping"
        latencyMillis < 0 -> "Ping timed out"
        else -> "Ping $latencyMillis milliseconds"
    }
    Row(
        Modifier.height(16.dp).semantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        for (bar in 1..4) {
            val idle = if (quality?.tone == SignalTone.FAILED) SignalFailed.copy(alpha = 0.35f)
            else MaterialTheme.colorScheme.outlineVariant
            val barColor by animateColorAsState(
                if (bar <= lit) color else idle,
                tween(if (reduceMotion) 0 else 180, delayMillis = if (reduceMotion || quality == null) 0 else (bar - 1) * 90),
                label = "signal-bar-$bar",
            )
            Box(Modifier.width(4.dp).height((4 + bar * 3).dp).clip(CircleShape).background(barColor))
        }
    }
}
