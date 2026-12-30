package com.nexo.nativeapp.ui.components

import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Space the system bars and the floating navigation cover; screens pad their scroll content by it. */
data class ScreenInsets(val top: Dp = 0.dp, val bottom: Dp = 0.dp)

val LocalScreenInsets = compositionLocalOf { ScreenInsets() }

/** Apply after verticalScroll, so content can still travel underneath the blurred bars. */
@Composable
fun Modifier.screenInsetsPadding(): Modifier {
    val insets = LocalScreenInsets.current
    return padding(PaddingValues(top = insets.top, bottom = insets.bottom))
}

/** Records what this node draws into [layer] so that [BackdropBlur] can blur it. */
fun Modifier.backdropSource(layer: GraphicsLayer): Modifier = drawWithContent {
    layer.record { this@drawWithContent.drawContent() }
    drawLayer(layer)
}

/**
 * Frosted strip over the content recorded in [source], fading out towards the content.
 * Weaker phones (see [LocalLiteEffects]) get an almost opaque tint instead of a live blur.
 * The strip and the source must share the same root origin.
 */
@Composable
fun BackdropBlur(source: GraphicsLayer, atTop: Boolean, modifier: Modifier = Modifier) {
    val blurred = rememberGraphicsLayer()
    var originY by remember { mutableFloatStateOf(0f) }
    val canBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !LocalLiteEffects.current
    val tint = MaterialTheme.colorScheme.background.copy(alpha = if (canBlur) 0.62f else 0.94f)
    Box(
        modifier
            .onGloballyPositioned { originY = it.positionInRoot().y }
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                // Soft edge: fully frosted at the screen edge, clear where it meets content.
                val solid = Color.Black
                val stops = if (atTop) {
                    arrayOf(0f to solid, 0.65f to solid, 1f to Color.Transparent)
                } else {
                    arrayOf(0f to Color.Transparent, 0.25f to solid, 1f to solid)
                }
                drawRect(Brush.verticalGradient(*stops), blendMode = BlendMode.DstIn)
            }
            .drawBehind {
                if (canBlur && size.width >= 1f && size.height >= 1f) {
                    val radius = 24.dp.toPx()
                    blurred.renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
                    blurred.record { translate(top = -originY) { drawLayer(source) } }
                    drawLayer(blurred)
                }
                drawRect(tint)
            },
    )
}
