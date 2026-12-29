package com.nexo.nativeapp.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** Two chasing arrows in the logo's cyan-to-blue ribbon gradient; they circle while updating. */
@Composable
fun SyncButton(
    description: String,
    spinning: Boolean,
    enabled: Boolean,
    reduceMotion: Boolean,
    onClick: () -> Unit,
) {
    val angle = remember { Animatable(0f) }
    LaunchedEffect(spinning, reduceMotion) {
        when {
            reduceMotion -> angle.snapTo(0f)
            spinning -> angle.animateTo(
                angle.value + 360f,
                infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
            )
            // Finish the turn softly. The symbol repeats every half turn.
            angle.value != 0f -> {
                angle.animateTo((kotlin.math.floor(angle.value / 180f) + 1f) * 180f, tween(420, easing = NexoMotion.Easing))
                angle.snapTo(0f)
            }
        }
    }
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.semantics { contentDescription = if (spinning) "Updating" else description },
    ) {
        Canvas(Modifier.size(24.dp).alpha(if (enabled || spinning) 1f else 0.4f)) {
            val width = 2.6.dp.toPx()
            val radius = size.minDimension / 2f - width
            val brush = Brush.linearGradient(
                listOf(Color(0xFF25D7FF), Color(0xFF0A6CFF)),
                start = Offset.Zero,
                end = Offset(size.width, size.height),
            )
            val head = 3.6.dp.toPx()
            rotate(angle.value) {
                repeat(2) { half ->
                    rotate(half * 180f) {
                        drawArc(
                            brush = brush,
                            startAngle = 200f,
                            sweepAngle = 130f,
                            useCenter = false,
                            topLeft = Offset(center.x - radius, center.y - radius),
                            size = Size(radius * 2, radius * 2),
                            style = Stroke(width, cap = StrokeCap.Round),
                        )
                        // Arrow head at the end of the arc (330°), pointing along the turn.
                        val tip = Offset(center.x + radius * 0.866f, center.y - radius * 0.5f)
                        val arrow = Path().apply {
                            moveTo(tip.x - head, tip.y - head * 0.25f)
                            lineTo(tip.x, tip.y)
                            lineTo(tip.x + head * 0.25f, tip.y - head)
                        }
                        drawPath(arrow, brush, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                }
            }
        }
    }
}
