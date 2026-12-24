// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.chat

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.common.tr
import yuphy.desktop.domain.team.TaskTokens
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Note
import yuphy.desktop.ui.theme.Palette
import yuphy.desktop.ui.theme.c

private val chartSize = 138.dp
private val beside = 440.dp
private const val TURN = 360f

internal class TokenChart private constructor(val amounts: List<Long>, val splitLead: Boolean) {
    val total = amounts.sum()

    fun color(index: Int, p: Palette): Color? {
        if ((amounts.getOrNull(index) ?: 0L) <= 0) return null
        val colors = listOf(p.accent, p.keyword, p.ok, p.warn, p.name, p.bad, p.mute).distinct()
        return colors[index % colors.size]
    }

    companion object {
        fun of(report: TaskTokens): TokenChart? {
            val total = report.total ?: return null
            if (total <= 0) return null
            if (report.members.isEmpty() && report.team == null) {
                val input = report.input?.toLong() ?: return null
                val output = report.output?.toLong() ?: return null
                return if (input + output == total) TokenChart(listOf(input, output), true)
                else null
            }
            // Stable positions keep colors attached to participants even when a count is missing.
            val values = listOf(report.lead.amount ?: 0L) + report.members.map { it.amount ?: 0L }
            return TokenChart(values + (total - values.sum()), false)
        }
    }
}

@Composable
internal fun TokenBreakdown(chart: TokenChart?, partial: Boolean, details: @Composable () -> Unit) {
    if (chart == null) {
        details()
        return
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= beside)
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Ring(chart, partial)
                Box(Modifier.weight(1f)) { details() }
            }
        else
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Ring(chart, partial)
                details()
            }
    }
}

@Composable
private fun Ring(chart: TokenChart, partial: Boolean) {
    val p = c
    Box(Modifier.size(chartSize), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val width = 11.dp.toPx()
            val diameter = size.minDimension - width
            val sectors = chart.amounts.count { it > 0 }
            var angle = -90f
            chart.amounts.forEachIndexed { index, amount ->
                val paint = chart.color(index, p) ?: return@forEachIndexed
                val arc = (TURN * amount.toDouble() / chart.total).toFloat()
                val gap = if (sectors == 1) 0f else minOf(2f, arc / 5)
                drawArc(
                    color = paint,
                    startAngle = angle + gap / 2,
                    sweepAngle = arc - gap,
                    useCenter = false,
                    topLeft = Offset(width / 2, width / 2),
                    size = Size(diameter, diameter),
                    style = Stroke(width),
                )
                angle += arc
            }
        }
        val value = chart.total.grouped()
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Label(
                value,
                size =
                    when {
                        value.length > 11 -> 12.sp
                        value.length > 8 -> 15.sp
                        else -> 20.sp
                    },
                weight = FontWeight.SemiBold,
            )
            Note(if (partial) tr("Known", "Учтено") else tr("Total", "Всего"))
        }
    }
}
