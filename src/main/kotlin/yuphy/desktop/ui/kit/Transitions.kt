// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.kit

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

internal val LocalAnimations = staticCompositionLocalOf { true }
private val smooth = CubicBezierEasing(0.22f, 0.08f, 0.18f, 1f)
private const val TRANSITION_MS = 280

/** Keep a single interactive panel so keyboard focus and background work never get duplicated. */
@Composable
internal fun Modifier.enterPanel(target: Any?, horizontal: Boolean = false): Modifier {
    val enabled = LocalAnimations.current
    // Turning motion back on must not replay every visible panel's entrance.
    var finished by remember(target) { mutableStateOf(!enabled) }
    if (finished) return this
    val progress = remember(target) { Animatable(0f) }
    LaunchedEffect(progress, enabled) {
        if (enabled) progress.animateTo(1f, tween(TRANSITION_MS, easing = smooth))
        finished = true
    }
    if (!enabled) return this
    return graphicsLayer {
        val left = 1f - progress.value
        alpha = 1f - left * 0.48f
        if (horizontal) translationX = 8.dp.toPx() * left else translationY = 6.dp.toPx() * left
    }
}

internal enum class Edge {
    LEFT,
    RIGHT,
    BOTTOM,
}

/**
 * Measure the content at full size while revealing it, so text never wraps inside a moving panel.
 * Leaving it composed preserves unfinished forms and the terminal prompt when collapsed.
 */
@Composable
internal fun Modifier.revealPanel(visible: Boolean, edge: Edge): Modifier {
    val animate = LocalAnimations.current
    val target = if (visible) 1f else 0f
    val progress =
        animateFloatAsState(target, if (animate) tween(TRANSITION_MS, easing = smooth) else snap())
    return clipToBounds().layout { measurable, constraints ->
        val amount = if (animate) progress.value else target
        if (amount <= 0f) layout(constraints.minWidth, constraints.minHeight) {}
        else {
            val panel = measurable.measure(constraints)
            val width =
                if (edge == Edge.BOTTOM) panel.width else (panel.width * amount).roundToInt()
            val height =
                if (edge == Edge.BOTTOM) (panel.height * amount).roundToInt() else panel.height
            layout(width, height) {
                panel.place(if (edge == Edge.LEFT) width - panel.width else 0, 0)
            }
        }
    }
}
