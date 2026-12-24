// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.agents

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlin.math.round
import yuphy.desktop.ui.kit.LocalAnimations
import yuphy.desktop.ui.theme.StudioColors

/** Identical display names are ambiguous. In that case the text alone describes the handoff. */
internal fun StudioScene.route(): Pair<String, String>? {
    val event = exchanges.firstOrNull() ?: return null
    val from = agents.singleOrNull { it.name == event.from } ?: return null
    val to = agents.singleOrNull { it.name == event.to } ?: return null
    return if (from.id == to.id) null else from.id to to.id
}

@Composable
internal fun Delivery(
    scene: StudioScene,
    list: LazyListState,
    colors: StudioColors,
    demo: Playback?,
) {
    if (!LocalAnimations.current) return
    val route = scene.route() ?: return
    val progress = remember(scene.exchanges.first(), scene.exchanges.size) { Animatable(0f) }
    LaunchedEffect(progress, demo?.playing) {
        if (demo?.playing != false)
            progress.animateTo(1f, tween((1450 * (1f - progress.value)).toInt().coerceAtLeast(1)))
    }
    Canvas(Modifier.fillMaxWidth().height(26.dp)) {
        val t = progress.value
        if (t >= 1f) return@Canvas
        val visible = list.layoutInfo.visibleItemsInfo
        fun center(id: String) =
            visible.firstOrNull { it.key == id }?.let { it.offset + it.size / 2f }
        val start = center(route.first) ?: return@Canvas
        val end = center(route.second) ?: return@Canvas
        val unit = round(2.dp.toPx()).coerceAtLeast(1f)
        val x = round(start + (end - start) * t - unit * 5.5f)
        val y = round(unit * (2 + 12 * (t - 0.5f) * (t - 0.5f)))
        fun pixel(dx: Int, dy: Int, w: Int, h: Int, color: Color) {
            drawRect(color, Offset(x + dx * unit, y + dy * unit), Size(w * unit, h * unit))
        }
        val right = end > start
        pixel(if (right) -4 else 12, 2, 3, 1, colors.star)
        pixel(if (right) -3 else 12, 4, 2, 1, colors.star)
        pixel(0, 0, 11, 7, colors.outline)
        pixel(1, 1, 9, 5, colors.light)
        pixel(1, 5, 9, 1, colors.gold.shine)
        for (i in 0..4) {
            pixel(1 + i, 1 + i / 2, 1, 1, colors.gold.shade)
            pixel(9 - i, 1 + i / 2, 1, 1, colors.gold.shade)
        }
        pixel(4, 3, 3, 2, colors.coral.shade)
    }
}
