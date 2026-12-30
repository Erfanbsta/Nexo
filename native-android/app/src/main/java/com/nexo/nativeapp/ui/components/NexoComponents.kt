package com.nexo.nativeapp.ui.components

import androidx.compose.animation.animateContentSize
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.rotate as rotateCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import com.nexo.nativeapp.R

/** Soft gradient behind every screen; screens themselves stay transparent. */
@Composable
fun nexoBackgroundBrush(): Brush {
    val colors = MaterialTheme.colorScheme
    // Dark mode stays flat black; only the light theme has a tinted gradient.
    val dark = colors.background.luminance() < 0.5f
    return Brush.verticalGradient(listOf(colors.background, if (dark) colors.background else colors.surfaceVariant))
}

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
    ) { Column(Modifier.animateContentSize(tween(NexoMotion.DURATION, easing = NexoMotion.Easing)), content = content) }
}

/** Full-width gradient pill for the one main action of a screen. */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    @DrawableRes icon: Int? = null,
) {
    val content = if (enabled) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        shadowElevation = if (enabled) 4.dp else 0.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        val fill = if (enabled) {
            Modifier.background(Brush.horizontalGradient(listOf(Color(0xFF3D93FA), Color(0xFF2462E8))))
        } else Modifier
        Row(
            fill.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) Icon(painterResource(icon), null, Modifier.padding(end = 10.dp).size(20.dp), tint = content)
            Text(text, style = MaterialTheme.typography.titleMedium, color = content)
        }
    }
}

@Composable
fun CircleIconButton(
    @DrawableRes icon: Int,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    reduceMotion: Boolean = false,
    rotationDegrees: Float = 0f,
) {
    val animatedRotation by animateFloatAsState(
        targetValue = if (reduceMotion) 0f else rotationDegrees,
        animationSpec = if (reduceMotion) tween(0) else spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "icon-button-rotation",
    )
    val rotation = if (loading && !reduceMotion) {
        val transition = rememberInfiniteTransition(label = "icon-loading")
        val angle by transition.animateFloat(
            0f, 360f,
            infiniteRepeatable(tween(1_000, easing = LinearEasing), RepeatMode.Restart),
            label = "icon-loading-angle",
        )
        angle
    } else animatedRotation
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
                painterResource(icon), description,
                Modifier.size(22.dp).rotate(rotation),
                tint = if (enabled || loading) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Compact ping action with a real animated gauge needle while measurements run. */
@Composable
fun PingTestButton(
    onClick: () -> Unit,
    enabled: Boolean,
    loading: Boolean,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    val needleAngle = if (loading && !reduceMotion) {
        val transition = rememberInfiniteTransition(label = "ping-gauge")
        val angle by transition.animateFloat(
            -115f,
            115f,
            infiniteRepeatable(tween(700, easing = LinearEasing), RepeatMode.Reverse),
            label = "ping-gauge-needle",
        )
        angle
    } else -35f
    val gaugeColor = if (loading) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary
    val stopScale by animateFloatAsState(if (loading) 1f else 0f, tween(if (reduceMotion) 0 else 180), label = "ping-cancel-icon-scale")
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = if (loading) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
        shadowElevation = 2.dp,
        modifier = modifier.size(48.dp)
            .alpha(if (enabled || loading) 1f else 0.4f)
            .semantics { contentDescription = if (loading) "Cancel ping test" else "Test ping" },
    ) {
        Canvas(Modifier.padding(11.dp).size(26.dp)) {
            val stroke = 2.dp.toPx()
            val inset = 2.dp.toPx()
            if (loading) {
                // The animated gauge smoothly gives way to a clear stop control while running.
                drawRoundRect(
                    color = gaugeColor,
                    topLeft = Offset(size.width * (0.5f - 0.16f * stopScale), size.height * (0.5f - 0.16f * stopScale)),
                    size = Size(size.width * 0.32f * stopScale, size.height * 0.32f * stopScale),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(stroke, stroke),
                )
            } else {
                drawArc(
                    color = gaugeColor,
                    startAngle = 200f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = Size(size.width - inset * 2, size.height - inset * 2),
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
                rotateCanvas(needleAngle, pivot = Offset(size.width / 2f, size.height / 2f)) {
                    drawLine(
                        color = gaugeColor,
                        start = Offset(size.width / 2f, size.height / 2f),
                        end = Offset(size.width / 2f, size.height * 0.20f),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round,
                    )
                }
                drawCircle(gaugeColor, radius = stroke * 1.25f, center = Offset(size.width / 2f, size.height / 2f))
            }
        }
    }
}

@Composable
fun BackHeader(onBack: () -> Unit, title: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
            Icon(painterResource(R.drawable.ic_back), "Back", Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
        }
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
    val ringColor = MaterialTheme.colorScheme.primary
    val pulse = if (active && !reduceMotion) {
        val transition = rememberInfiniteTransition(label = "halo")
        val value by transition.animateFloat(
            1f,
            if (busy) 1.14f else 1.035f,
            infiniteRepeatable(
                tween(if (busy) 850 else 2_600, easing = LinearEasing),
                RepeatMode.Reverse,
            ),
            label = "halo-scale",
        )
        value
    } else 1f
    val ringRotation = if (busy && !reduceMotion) {
        val transition = rememberInfiniteTransition(label = "connection-ring")
        val value by transition.animateFloat(
            0f, 360f,
            infiniteRepeatable(tween(1_600, easing = LinearEasing), RepeatMode.Restart),
            label = "connection-ring-angle",
        )
        value
    } else 0f
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed && !reduceMotion) 0.94f else 1f, label = "press")
    Box(Modifier.size(178.dp), contentAlignment = Alignment.Center) {
        val halo = if (connected || busy) 0.14f else 0.07f
        Box(Modifier.size(156.dp).scale(pulse).clip(CircleShape).background(haloColor.copy(alpha = halo)))
        Box(Modifier.size(138.dp).scale(pulse).clip(CircleShape).background(haloColor.copy(alpha = halo)))
        if (busy && !reduceMotion) {
            Canvas(Modifier.size(170.dp).rotate(ringRotation)) {
                drawArc(
                    color = ringColor,
                    startAngle = -105f,
                    sweepAngle = 88f,
                    useCenter = false,
                    style = Stroke(width = 4.dp.toPx()),
                )
            }
        }
        Surface(
            onClick = onClick,
            enabled = enabled,
            shape = CircleShape,
            color = color,
            shadowElevation = 8.dp,
            interactionSource = interaction,
            modifier = Modifier.size(116.dp).graphicsLayer { scaleX = press; scaleY = press },
        ) {
            Box(
                Modifier.fillMaxSize()
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            if (active) listOf(Color(0xFF4C9CFA), Color(0xFF2462E8))
                            else listOf(color, color),
                        ),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.ic_power), description, Modifier.size(58.dp), tint = iconColor)
            }
        }
    }
}

@Composable
fun SegmentedTabs(
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    icons: List<Int> = emptyList(),
    reduceMotion: Boolean = false,
) {
    if (labels.isEmpty()) return
    GlassCard {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(4.dp)) {
            val tabWidth = maxWidth / labels.size
            val indicatorOffset by animateDpAsState(
                targetValue = tabWidth * selected.coerceIn(labels.indices),
                animationSpec = if (reduceMotion) tween(0) else spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
                label = "tab-indicator-offset",
            )
            Box(
                Modifier.offset(x = indicatorOffset)
                    .width(tabWidth)
                    .height(46.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .background(MaterialTheme.colorScheme.primaryContainer),
            )
            Row(Modifier.fillMaxWidth()) {
                labels.forEachIndexed { index, label ->
                    val tint = if (index == selected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                    Box(
                        Modifier.weight(1f)
                            .height(46.dp)
                            .selectable(selected = index == selected, role = Role.Tab) { onSelect(index) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            icons.getOrNull(index)?.let {
                                Icon(painterResource(it), null, Modifier.size(18.dp), tint = tint)
                            }
                            Text(label, style = MaterialTheme.typography.labelLarge, color = tint, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun NexoBottomBar(
    homeSelected: Boolean,
    onHome: () -> Unit,
    onSettings: () -> Unit,
    reduceMotion: Boolean = false,
) {
    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 8.dp), contentAlignment = Alignment.Center) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            shadowElevation = 4.dp,
        ) {
            BoxWithConstraints(Modifier.width(224.dp).padding(6.dp)) {
                val itemWidth = maxWidth / 2
                val indicatorOffset by animateDpAsState(
                    targetValue = if (homeSelected) 0.dp else itemWidth,
                    animationSpec = if (reduceMotion) tween(0) else spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMedium,
                    ),
                    label = "bottom-nav-indicator",
                )
                Box(
                    Modifier.offset(x = indicatorOffset)
                        .width(itemWidth)
                        .height(56.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                )
                Row(Modifier.fillMaxWidth()) {
                    BottomItem(
                        if (homeSelected) R.drawable.ic_home_filled else R.drawable.ic_home,
                        "Home",
                        homeSelected,
                        onHome,
                        Modifier.weight(1f),
                    )
                    BottomItem(
                        if (homeSelected) R.drawable.ic_settings else R.drawable.ic_settings_filled,
                        "Settings",
                        !homeSelected,
                        onSettings,
                        Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun BottomItem(
    @DrawableRes icon: Int,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier.fillMaxWidth()
            .clip(CircleShape)
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(vertical = 6.dp),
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

/** Filled blue section heading shared by dense settings cards. */
@Composable
fun SectionHeader(@DrawableRes icon: Int, title: String, subtitle: String? = null) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            painterResource(icon),
            null,
            Modifier.size(26.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** The tinted square behind a row icon, shared by every settings row. */
@Composable
fun RowIcon(@DrawableRes icon: Int, destructive: Boolean = false) {
    val accent = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    Box(
        Modifier.size(36.dp).clip(RoundedCornerShape(11.dp))
            .background(accent.copy(alpha = 0.13f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), null, Modifier.size(20.dp), tint = accent)
    }
}

/** Icon, title with its current value underneath, and a chevron. Used by Settings and About. */
@Composable
fun NavRow(
    @DrawableRes icon: Int,
    label: String,
    value: String? = null,
    onClick: (() -> Unit)? = null,
    chevron: Boolean = true,
    destructive: Boolean = false,
) {
    Row(
        Modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = 60.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        RowIcon(icon, destructive)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                label,
                style = MaterialTheme.typography.bodyLarge,
                color = if (destructive) MaterialTheme.colorScheme.error else Color.Unspecified,
            )
            if (value != null) {
                Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (onClick != null && chevron) Icon(painterResource(R.drawable.ic_chevron), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** [start] defaults to the text edge of a row with an icon; rows without one pass 16.dp. */
@Composable
fun InsetDivider(start: Dp = 66.dp) {
    HorizontalDivider(Modifier.padding(start = start, end = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
}
