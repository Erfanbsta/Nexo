package com.nexo.nativeapp.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The Nexo list motion: rows rise into place at the screen edges, and while the list moves
 * the gaps between them stretch and spring back, like beads on an elastic ribbon.
 * Gaps only ever grow, so rows never cover each other.
 */
class ListLife internal constructor(
    internal val listState: LazyListState,
    internal val enabled: Boolean,
    private val scope: CoroutineScope,
    private val maxStretch: Float,
    internal val edge: Float,
) {
    internal val stretch = Animatable(0f)
    internal val visibleItemsByKey = derivedStateOf { listState.layoutInfo.visibleItemsInfo.associateBy { it.key } }
    private var settle: Job? = null

    val scrollConnection = object : NestedScrollConnection {
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (enabled && consumed.y != 0f) {
                val pushed = (stretch.value * 0.82f - consumed.y * 0.45f).coerceIn(-maxStretch, maxStretch)
                settle?.cancel()
                settle = scope.launch {
                    stretch.snapTo(pushed)
                    stretch.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessLow))
                }
            }
            return Offset.Zero
        }
    }
}

@Composable
fun rememberListLife(listState: LazyListState, reduceMotion: Boolean): ListLife {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    return remember(listState, reduceMotion, density) {
        with(density) { ListLife(listState, !reduceMotion, scope, 28.dp.toPx(), 76.dp.toPx()) }
    }
}

/** [key] must be the lazy item key of this row. Only the draw layer changes while scrolling. */
fun Modifier.alive(life: ListLife, key: Any): Modifier =
    if (!life.enabled) this else graphicsLayer {
        val layout = life.listState.layoutInfo
        val item = life.visibleItemsByKey.value[key] ?: return@graphicsLayer
        val start = layout.viewportStartOffset.toFloat()
        val end = (layout.viewportEndOffset - layout.afterContentPadding).toFloat()
        val span = (end - start).coerceAtLeast(1f)
        val zone = minOf(life.edge, item.size.toFloat()).coerceAtLeast(1f)

        // 1 when the row is fully inside, falling to 0 as it leaves through either edge.
        val fromBottom = ((end - item.offset) / zone).coerceIn(0f, 1f)
        val fromTop = ((item.offset + item.size - start) / zone).coerceIn(0f, 1f)
        val presence = minOf(fromTop, fromBottom)
        scaleX = 0.88f + 0.12f * presence
        scaleY = 0.88f + 0.12f * presence
        alpha = 0.25f + 0.75f * presence
        transformOrigin = TransformOrigin(0.5f, if (fromTop < fromBottom) 1f else 0f)

        // Position-dependent lag: the offset grows with the row's place in the viewport.
        val place = ((item.offset - start) / span).coerceIn(0f, 1f)
        val pull = life.stretch.value
        translationY = if (pull >= 0f) pull * place * 2f else pull * (1f - place) * 2f
    }
