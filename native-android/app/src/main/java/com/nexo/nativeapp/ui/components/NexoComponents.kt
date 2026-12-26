package com.nexo.nativeapp.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nexo.nativeapp.R

/** Soft gradient behind every screen; screens themselves stay transparent. */
@Composable
fun nexoBackgroundBrush(): Brush = Brush.verticalGradient(
    listOf(MaterialTheme.colorScheme.background, MaterialTheme.colorScheme.surfaceVariant),
)

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 2.dp,
    ) { Column(content = content) }
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    @DrawableRes icon: Int? = null,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
        modifier = modifier.fillMaxWidth().heightIn(min = 54.dp),
    ) {
        if (icon != null) Icon(painterResource(icon), null, Modifier.padding(end = 10.dp).size(20.dp))
        Text(text, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
fun CircleIconButton(
    @DrawableRes icon: Int,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        shadowElevation = 2.dp,
        modifier = modifier.size(48.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painterResource(icon), description, Modifier.size(22.dp),
                tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun BackHeader(onBack: () -> Unit, title: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        CircleIconButton(R.drawable.ic_back, "Back", onBack)
        if (title != null) {
            Text(title, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
        }
    }
}

/** Large round connect/disconnect control with halo rings that pulse while busy. */
@Composable
fun PowerButton(
    connected: Boolean,
    busy: Boolean,
    enabled: Boolean,
    reduceMotion: Boolean,
    description: String,
    onClick: () -> Unit,
) {
    val duration = if (reduceMotion) 0 else 400
    val active = connected || busy
    val color by animateColorAsState(
        when {
            active -> MaterialTheme.colorScheme.primary
            enabled -> MaterialTheme.colorScheme.primaryContainer
            else -> MaterialTheme.colorScheme.surfaceVariant
        },
        tween(duration),
        label = "power-color",
    )
    val iconColor by animateColorAsState(
        when {
            active -> MaterialTheme.colorScheme.onPrimary
            enabled -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        tween(duration),
        label = "power-icon",
    )
    val haloColor = MaterialTheme.colorScheme.primary
    val pulse = if (busy && !reduceMotion) {
        val transition = rememberInfiniteTransition(label = "halo")
        val value by transition.animateFloat(
            1f, 1.14f, infiniteRepeatable(tween(850, easing = LinearEasing), RepeatMode.Reverse), label = "halo-scale",
        )
        value
    } else 1f
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed && !reduceMotion) 0.94f else 1f, label = "press")
    Box(Modifier.size(210.dp), contentAlignment = Alignment.Center) {
        val halo = if (connected || busy) 0.14f else 0.07f
        Box(Modifier.size(180.dp).scale(pulse).clip(CircleShape).background(haloColor.copy(alpha = halo)))
        Box(Modifier.size(154.dp).scale(pulse).clip(CircleShape).background(haloColor.copy(alpha = halo)))
        Surface(
            onClick = onClick,
            enabled = enabled,
            shape = CircleShape,
            color = color,
            shadowElevation = 8.dp,
            interactionSource = interaction,
            modifier = Modifier.size(126.dp).graphicsLayer { scaleX = press; scaleY = press },
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_power), description, Modifier.size(58.dp), tint = iconColor)
            }
        }
    }
}

@Composable
fun SegmentedTabs(labels: List<String>, selected: Int, onSelect: (Int) -> Unit, icons: List<Int> = emptyList()) {
    GlassCard {
        Row(Modifier.fillMaxWidth().padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            labels.forEachIndexed { index, label ->
                val background by animateColorAsState(
                    if (index == selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                    label = "segment",
                )
                Box(
                    Modifier.weight(1f).clip(MaterialTheme.shapes.medium).background(background)
                        .selectable(selected = index == selected, role = Role.Tab) { onSelect(index) }
                        .padding(vertical = 13.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    val tint = if (index == selected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        icons.getOrNull(index)?.let { Icon(painterResource(it), null, Modifier.size(18.dp), tint = tint) }
                        Text(label, style = MaterialTheme.typography.labelLarge, color = tint, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
fun NexoBottomBar(homeSelected: Boolean, onHome: () -> Unit, onSettings: () -> Unit) {
    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 8.dp), contentAlignment = Alignment.Center) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            shadowElevation = 4.dp,
        ) {
            Row(Modifier.padding(6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BottomItem(if (homeSelected) R.drawable.ic_home_filled else R.drawable.ic_home, "Home", homeSelected, onHome)
                BottomItem(if (homeSelected) R.drawable.ic_settings else R.drawable.ic_settings_filled, "Settings", !homeSelected, onSettings)
            }
        }
    }
}

@Composable
private fun BottomItem(@DrawableRes icon: Int, label: String, selected: Boolean, onClick: () -> Unit) {
    val tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier.clip(CircleShape)
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 30.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(icon), null, Modifier.size(24.dp), tint = tint)
        Text(label, style = MaterialTheme.typography.labelSmall, color = tint)
    }
}

/** Rounded input with a light border, used instead of the underlined Material default. */
@Composable
fun NexoTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    minLines: Int = 1,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text(placeholder) },
        enabled = enabled,
        singleLine = minLines == 1,
        minLines = minLines,
        maxLines = if (minLines == 1) 1 else 10,
        shape = MaterialTheme.shapes.medium,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
            disabledContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = modifier.fillMaxWidth(),
    )
}

/** Icon, label and either a value or a chevron. Used by Settings and About. */
@Composable
fun NavRow(
    @DrawableRes icon: Int,
    label: String,
    value: String? = null,
    onClick: (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(painterResource(icon), null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        if (value != null) Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (onClick != null) Icon(painterResource(R.drawable.ic_chevron), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun InsetDivider() {
    HorizontalDivider(Modifier.padding(start = 54.dp, end = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
}
