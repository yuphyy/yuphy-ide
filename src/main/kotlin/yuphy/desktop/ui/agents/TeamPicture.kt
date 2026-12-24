// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.agents

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import yuphy.desktop.common.seconds
import yuphy.desktop.common.tr
import yuphy.desktop.domain.team.AgentNode
import yuphy.desktop.domain.team.TeamActivity
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.LocalAnimations
import yuphy.desktop.ui.kit.Tip
import yuphy.desktop.ui.kit.press
import yuphy.desktop.ui.kit.round
import yuphy.desktop.ui.theme.Icons
import yuphy.desktop.ui.theme.c

// ----------------------------------------------------------------- picture --

private val WIDE = 204.dp

private val HIGH = 72.dp

private val EDGE = 18.dp

private class TeamLayout(
    val width: Dp,
    val height: Dp,
    val at: Map<String, Pair<Dp, Dp>>,
    val across: Boolean,
)

/** Layers stand from left to right when there is room, and from top to bottom in a narrow panel. */
private fun layoutTeam(crew: TeamActivity, width: Dp, height: Dp): TeamLayout {
    val layers = crew.all.groupBy { crew.depth(it) }.toSortedMap().values.toList()
    val n = layers.size
    val at = HashMap<String, Pair<Dp, Dp>>()
    val across = n == 1 || width >= EDGE * 2 + WIDE * n + 40.dp * (n - 1)
    if (across) {
        val gap =
            if (n == 1) 0.dp else ((width - EDGE * 2 - WIDE * n) / (n - 1)).coerceIn(40.dp, 130.dp)
        val full = EDGE * 2 + WIDE * n + gap * (n - 1)
        val tall = maxOf(height, EDGE * 2 + (HIGH + 14.dp) * layers.maxOf { it.size } - 14.dp)
        val left = maxOf(0.dp, (width - full) / 2) + EDGE
        layers.forEachIndexed { i, l ->
            val top = (tall - (HIGH + 14.dp) * l.size + 14.dp) / 2
            l.forEachIndexed { k, h ->
                at[h.id] = left + (WIDE + gap) * i to top + (HIGH + 14.dp) * k
            }
        }
        return TeamLayout(maxOf(width, full), tall, at, true)
    }
    val room = maxOf(1, ((width - EDGE * 2 + 12.dp) / (WIDE + 12.dp)).toInt())
    var y = EDGE
    for (l in layers) {
        for (line in l.chunked(room)) {
            val x = maxOf(EDGE, (width - (WIDE + 12.dp) * line.size + 12.dp) / 2)
            line.forEachIndexed { k, h -> at[h.id] = x + (WIDE + 12.dp) * k to y }
            y += HIGH + 14.dp
        }
        y += 24.dp
    }
    val tall = y - 38.dp + EDGE
    val shift = maxOf(0.dp, (height - tall) / 2)
    return TeamLayout(
        maxOf(width, WIDE + EDGE * 2),
        maxOf(height, tall),
        at.mapValues { (_, v) -> v.first to v.second + shift },
        false,
    )
}

@Composable
internal fun TeamPicture(
    crew: TeamActivity,
    now: Long,
    picked: String?,
    modifier: Modifier,
    pick: (String) -> Unit,
) =
    BoxWithConstraints(modifier) {
        val p = c
        val width = maxWidth
        val height = maxHeight
        val shape = crew.all.map { it.id to it.parent }
        val places = remember(shape, width, height) { layoutTeam(crew, width, height) }
        // only the drawing reads the phase, so the rest is not composed again for every frame
        var phase by remember { mutableFloatStateOf(0f) }
        val animate = crew.busy && LocalAnimations.current
        LaunchedEffect(animate) {
            while (animate) {
                withFrameMillis { phase = (it % 1800) / 1800f }
                delay(24)
            }
        }
        val colors = crew.all.associate { it.id to colorOf(it) }
        Box(
            Modifier.fillMaxSize()
                .verticalScroll(rememberScrollState())
                .horizontalScroll(rememberScrollState())
        ) {
            Box(Modifier.size(places.width, places.height)) {
                Canvas(Modifier.matchParentSize()) {
                    for (l in crew.links) {
                        val a = places.at[l.from] ?: continue
                        val b = places.at[l.to] ?: continue
                        val from =
                            if (places.across)
                                Offset((a.first + WIDE).toPx(), (a.second + HIGH / 2).toPx())
                            else Offset((a.first + WIDE / 2).toPx(), (a.second + HIGH).toPx())
                        val to =
                            if (places.across) Offset(b.first.toPx(), (b.second + HIGH / 2).toPx())
                            else Offset((b.first + WIDE / 2).toPx(), b.second.toPx())
                        val half =
                            if (places.across) Offset((to.x - from.x) / 2, 0f)
                            else Offset(0f, (to.y - from.y) / 2)
                        val c1 = from + half
                        val c2 = to - half
                        val path =
                            Path().apply {
                                moveTo(from.x, from.y)
                                cubicTo(c1.x, c1.y, c2.x, c2.y, to.x, to.y)
                            }
                        val color =
                            if (l.flow > 0) p.accent
                            else if (l.flow < 0) p.warn
                            else if (l.used) p.mute.copy(alpha = 0.55f) else p.line
                        drawPath(
                            path,
                            color.copy(alpha = if (l.flow != 0) 0.45f else color.alpha),
                            style =
                                Stroke(
                                    (if (l.flow != 0) 2.dp else 1.4.dp).toPx(),
                                    cap = StrokeCap.Round,
                                ),
                        )
                        if (l.flow != 0)
                            for (k in 0..2) {
                                val t =
                                    ((phase + k / 3f) % 1f).let { if (l.flow > 0) it else 1 - it }
                                val u = 1 - t
                                drawCircle(
                                    color,
                                    2.8.dp.toPx(),
                                    from * (u * u * u) +
                                        c1 * (3 * u * u * t) +
                                        c2 * (3 * u * t * t) +
                                        to * (t * t * t),
                                )
                            }
                        else if (l.used) drawCircle(color, 2.5.dp.toPx(), to)
                    }
                    for (h in crew.all) if (h.busy) {
                        val a = places.at[h.id] ?: continue
                        val grow = (2.dp + 7.dp * phase).toPx()
                        drawRoundRect(
                            (colors[h.id] ?: p.accent).copy(alpha = 0.34f * (1 - phase)),
                            Offset(a.first.toPx() - grow, a.second.toPx() - grow),
                            Size(WIDE.toPx() + 2 * grow, HIGH.toPx() + 2 * grow),
                            CornerRadius(11.dp.toPx() + grow),
                        )
                    }
                }
                for (h in crew.all) key(h.id) {
                    val a = places.at[h.id]
                    if (a != null)
                        Box(Modifier.offset(a.first, a.second).size(WIDE, HIGH)) {
                            AgentCard(h, now, h.id == picked) { pick(h.id) }
                        }
                }
            }
        }
    }

@Composable
private fun AgentCard(h: AgentNode, now: Long, picked: Boolean, onClick: () -> Unit) {
    val p = c
    val color = colorOf(h)
    val idle = h.state == "idle"
    Tip(h.name + (if (h.now.isEmpty()) "" else "\n" + h.now)) {
        Row(
            Modifier.fillMaxSize()
                .border(
                    if (picked) 2.dp else 1.dp,
                    if (picked) p.accent else if (h.busy) color else p.line,
                    round(11),
                )
                .press(round(11), if (idle) p.panel else p.raise, p.line, onClick = onClick)
                .padding(start = 9.dp, end = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(34.dp)
                    .background(color.copy(alpha = if (idle) 0.10f else 0.17f), round(10)),
                contentAlignment = Alignment.Center,
            ) {
                (if (h.id == TeamActivity.LEAD) Icons.logo else Icons.robot).Draw(color, 19.dp)
            }
            Spacer(Modifier.width(9.dp))
            Column(Modifier.weight(1f)) {
                Label(
                    h.name,
                    color = if (idle) p.mute else p.ink,
                    weight = FontWeight.SemiBold,
                    lines = 1,
                )
                Label(
                    stateName(h),
                    color =
                        if (h.busy || h.state == "err" || h.outcome == "return") color else p.mute,
                    size = 12.sp,
                    lines = 1,
                )
                val took = h.took(now)
                val bits =
                    listOfNotNull(
                        if (took >= 1000) seconds(took) else null,
                        if (h.runs.size > 1) tr("×${h.runs.size}", "×${h.runs.size}") else null,
                        h.model.ifEmpty { null },
                    )
                if (bits.isNotEmpty())
                    Label(bits.joinToString(" · "), color = p.mute, size = 11.sp, lines = 1)
            }
        }
    }
}
