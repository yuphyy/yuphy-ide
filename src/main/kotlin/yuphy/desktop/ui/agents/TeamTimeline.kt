// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.agents

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.common.seconds
import yuphy.desktop.domain.team.TeamActivity
import yuphy.desktop.domain.team.WorkSpan
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Scroller
import yuphy.desktop.ui.kit.press
import yuphy.desktop.ui.kit.round
import yuphy.desktop.ui.theme.c

// ----------------------------------------------------------------- by time --

@Composable
internal fun TeamTimeline(
    crew: TeamActivity,
    now: Long,
    picked: String?,
    modifier: Modifier,
    pick: (String) -> Unit,
) {
    val p = c
    val from = crew.spans.minOf { it.part.at }
    fun end(s: WorkSpan) = if (s.part.ms > 0) s.part.at + s.part.ms else maxOf(now, s.part.at)
    val whole = maxOf(1000L, crew.spans.maxOf { end(it) } - from)
    val scroll = rememberScrollState()
    Box(modifier) {
        Column(
            Modifier.fillMaxSize()
                .verticalScroll(scroll)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            for ((i, s) in crew.spans.withIndex()) key(i) {
                val part = s.part
                val color =
                    when (part.state) {
                        "run",
                        "wait" -> p.accent
                        "ok" -> if (part.outcome == "return") p.warn else p.ok
                        "err" -> p.bad
                        else -> p.mute
                    }
                Row(
                    Modifier.fillMaxWidth()
                        .height(27.dp)
                        .press(
                            round(6),
                            if (s.node.id == picked) p.soft else Color.Transparent,
                            p.raise,
                        ) {
                            pick(s.node.id)
                        }
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Label(s.node.name, Modifier.width(124.dp), size = 12.sp, lines = 1)
                    Canvas(Modifier.weight(1f).height(11.dp)) {
                        val a = (part.at - from).toFloat() / whole * size.width
                        val b = (end(s) - from).toFloat() / whole * size.width
                        drawRoundRect(
                            p.line.copy(alpha = 0.55f),
                            Offset(0f, size.height / 2 - 0.5.dp.toPx()),
                            Size(size.width, 1.dp.toPx()),
                        )
                        drawRoundRect(
                            color,
                            Offset(a.coerceAtMost(size.width - 3.dp.toPx()), 0f),
                            Size(maxOf(3.dp.toPx(), b - a), size.height),
                            CornerRadius(3.dp.toPx()),
                        )
                    }
                    Label(
                        seconds(maxOf(1000, end(s) - part.at)),
                        Modifier.padding(start = 10.dp).width(82.dp),
                        color = p.mute,
                        size = 12.sp,
                        lines = 1,
                    )
                }
            }
        }
        Scroller(scroll)
    }
}
