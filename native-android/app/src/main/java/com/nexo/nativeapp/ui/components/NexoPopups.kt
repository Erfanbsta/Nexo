package com.nexo.nativeapp.ui.components

import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.layout
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.blur
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateDpAsState
import androidx.annotation.DrawableRes
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow

val LocalReduceMotion = staticCompositionLocalOf { false }

/** The one entrance every popup uses: a short spring from slightly small and transparent. */
@Composable
fun Modifier.popIn(origin: TransformOrigin = TransformOrigin.Center): Modifier {
    val reduced = LocalReduceMotion.current
    val progress = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow))
    }
    return graphicsLayer {
        val scale = 0.88f + 0.12f * progress.value
        scaleX = scale
        scaleY = scale
        alpha = progress.value.coerceIn(0f, 1f)
        transformOrigin = origin
    }
}

/** How many popups are open, so the screen behind them can be blurred. */
private object PopupBackdrop {
    var open by mutableIntStateOf(0)
}

/** Put this on the root of the app. Real blur needs Android 12; older versions only dim. */
@Composable
fun Modifier.popupBlur(): Modifier {
    val radius by animateDpAsState(
        if (PopupBackdrop.open > 0) 16.dp else 0.dp,
        tween(if (LocalReduceMotion.current) 0 else 260),
        label = "popup-blur",
    )
    // The dialog dim still separates the popup where blur is skipped.
    return if (radius > 0.5.dp && !LocalLiteEffects.current) blur(radius) else this
}

@Composable
private fun BlursBackdrop() {
    DisposableEffect(Unit) {
        PopupBackdrop.open++
        onDispose { PopupBackdrop.open-- }
    }
}

/** Call inside a Dialog: a light dim, because the blur already separates the popup. */
@Composable
private fun SoftDim() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window
    SideEffect { window?.setDimAmount(if (Build.VERSION.SDK_INT >= 31) 0.22f else 0.45f) }
}

class NexoMenuItem(
    @DrawableRes val icon: Int,
    val label: String,
    val destructive: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * The one popup menu: a rounded card that grows out of its button, over a blurred screen.
 * [anchor] is the button's bounds on screen; the card opens below it, or above when there is no room.
 */
@Composable
fun NexoMenu(anchor: Rect, onDismiss: () -> Unit, items: List<NexoMenuItem>) {
    val reduced = LocalReduceMotion.current
    val scope = rememberCoroutineScope()
    val progress = remember { Animatable(if (reduced) 1f else 0f) }
    var closing by remember { mutableStateOf(false) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val opensUp = remember { booleanArrayOf(false) }

    fun close(then: () -> Unit = {}) {
        if (closing) return
        closing = true
        scope.launch {
            if (!reduced) progress.animateTo(0f, tween(150, easing = NexoMotion.Easing))
            onDismiss()
            then()
        }
    }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, spring(dampingRatio = 0.74f, stiffness = Spring.StiffnessMediumLow))
    }
    if (!closing) BlursBackdrop()

    Dialog(
        onDismissRequest = { close() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        SoftDim()
        Box(
            Modifier.fillMaxSize()
                .onGloballyPositioned { origin = it.positionOnScreen() }
                .clickable(interactionSource = null, indication = null, onClickLabel = "Close menu") { close() },
        ) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shadowElevation = 12.dp,
                modifier = Modifier
                    .layout { measurable, constraints ->
                        val margin = 18.dp.roundToPx()
                        val gap = 6.dp.roundToPx()
                        val bottomLimit = constraints.maxHeight - 56.dp.roundToPx()
                        val width = minOf(264.dp.roundToPx(), constraints.maxWidth - margin * 2)
                        val card = measurable.measure(
                            Constraints(minWidth = width, maxWidth = width, maxHeight = bottomLimit - margin),
                        )
                        val below = (anchor.bottom - origin.y).roundToInt() + gap
                        val above = (anchor.top - origin.y).roundToInt() - gap - card.height
                        opensUp[0] = below + card.height > bottomLimit && above >= margin
                        val top = if (opensUp[0]) above
                        else below.coerceAtMost(bottomLimit - card.height).coerceAtLeast(margin)
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            card.place(constraints.maxWidth - margin - card.width, top)
                        }
                    }
                    .graphicsLayer {
                        val scale = 0.6f + 0.4f * progress.value
                        scaleX = scale
                        scaleY = scale
                        alpha = progress.value.coerceIn(0f, 1f)
                        transformOrigin = TransformOrigin(1f, if (opensUp[0]) 1f else 0f)
                    },
            ) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    items.forEachIndexed { index, item ->
                        NavRow(
                            item.icon,
                            item.label,
                            onClick = { close(item.onClick) },
                            chevron = false,
                            destructive = item.destructive,
                        )
                        if (index < items.lastIndex) InsetDivider()
                    }
                }
            }
        }
    }
}

/** Nexo dialog card with two equal pill buttons. Takes the same slots as a Material AlertDialog. */
@Composable
fun NexoDialog(
    onDismissRequest: () -> Unit,
    title: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
) {
    BlursBackdrop()
    Dialog(onDismissRequest = onDismissRequest) {
        SoftDim()
        Surface(
            modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth().popIn(),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shadowElevation = 12.dp,
        ) {
            Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                CompositionLocalProvider(LocalTextStyle provides MaterialTheme.typography.titleLarge) { title() }
                if (text != null) {
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                        CompositionLocalProvider(
                            LocalTextStyle provides MaterialTheme.typography.bodyMedium,
                            LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant,
                        ) { text() }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (dismissButton != null) Box(Modifier.weight(1f)) { dismissButton() }
                    Box(Modifier.weight(1f)) { confirmButton() }
                }
            }
        }
    }
}

@Composable
fun DialogConfirm(
    onClick: () -> Unit,
    enabled: Boolean = true,
    destructive: Boolean = false,
    content: @Composable () -> Unit,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        colors = if (destructive) ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError,
        ) else ButtonDefaults.buttonColors(),
        modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
    ) { content() }
}

@Composable
fun DialogDismiss(onClick: () -> Unit, content: @Composable () -> Unit) {
    Button(
        onClick = onClick,
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
    ) { content() }
}

/** Short messages shown inside the app, so they match the rest of Nexo instead of system toasts. */
object NexoMessages {
    internal data class Message(val text: String, val id: Long)

    internal val current = MutableStateFlow<Message?>(null)
    private var nextId = 0L

    fun show(text: String) {
        current.value = Message(text, ++nextId)
    }
}

@Composable
fun NexoMessageHost(modifier: Modifier = Modifier) {
    val message by NexoMessages.current.collectAsState()
    var shown by remember { mutableStateOf("") }
    LaunchedEffect(message) {
        val pending = message ?: return@LaunchedEffect
        shown = pending.text
        delay(2_400)
        NexoMessages.current.compareAndSet(pending, null)
    }
    AnimatedVisibility(
        visible = message != null,
        modifier = modifier,
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 },
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shadowElevation = 8.dp,
            modifier = Modifier.padding(horizontal = 24.dp).semantics { liveRegion = LiveRegionMode.Polite },
        ) {
            Text(shown, Modifier.padding(horizontal = 18.dp, vertical = 12.dp), style = MaterialTheme.typography.bodyMedium)
        }
    }
}
