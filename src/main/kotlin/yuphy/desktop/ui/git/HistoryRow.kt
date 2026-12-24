// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.git

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import yuphy.desktop.common.tr
import yuphy.desktop.domain.git.GraphRow
import yuphy.desktop.domain.git.GraphSegment
import yuphy.desktop.domain.git.RefLabel
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.theme.*
import yuphy.engine.common.Lang

/** The same widths for the entire list. On narrow panels refs go below the subject. */
internal class HistoryColumns(width: Dp, lanes: Int, val filtered: Boolean) {
    private val tracks = if (filtered) 1 else maxOf(1, lanes)
    val graph = minOf(14.dp * tracks + 12.dp, width * 0.23f)
    val spacing = (graph - 24.dp) / maxOf(1, tracks - 1)
    val date = 62.dp
    val end = 14.dp
    private val room = width - graph - date - end
    val author = if (room >= 515.dp) 102.dp else 0.dp
    val hash = if (room >= 580.dp) 76.dp else 0.dp
    val refs = if (room >= 380.dp) (room * 0.35f).coerceIn(164.dp, 188.dp) else 0.dp
    val subject = room - refs - author - hash
}

@Composable
internal fun HistoryHeader(columns: HistoryColumns) {
    Row(
        Modifier.fillMaxWidth().background(c.raise).padding(end = columns.end).height(27.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(columns.graph), contentAlignment = Alignment.CenterStart) {
            if (columns.graph >= 50.dp) Caption(tr("Graph", "Граф"), Modifier.padding(start = 8.dp))
            else
                Tip(tr("Commit graph", "Граф коммитов"), Modifier.padding(start = 5.dp)) {
                    Icons.flow.Draw(c.mute, 15.dp)
                }
        }
        Caption(
            if (columns.refs > 0.dp) tr("Message", "Сообщение")
            else tr("Message and refs", "Сообщение и ветки"),
            Modifier.weight(1f),
        )
        if (columns.refs > 0.dp)
            Caption(tr("Branches and tags", "Ветки и метки"), Modifier.width(columns.refs))
        if (columns.author > 0.dp) Caption(tr("Author", "Автор"), Modifier.width(columns.author))
        if (columns.hash > 0.dp) Caption(tr("Hash", "Хеш"), Modifier.width(columns.hash))
        Box(Modifier.width(columns.date), contentAlignment = Alignment.CenterEnd) {
            Caption(tr("Date", "Дата"))
        }
    }
    Divider()
}

@Composable
private fun Caption(text: String, modifier: Modifier = Modifier) =
    Label(text, modifier, color = c.mute, size = 11.5.sp, weight = FontWeight.SemiBold, lines = 1)

internal fun visibleRefs(row: GraphRow): List<RefLabel> {
    val here =
        row.marks
            .filter { it.type == RefLabel.Type.HERE || it.type == RefLabel.Type.LOCAL }
            .mapTo(hashSetOf()) { it.name }
    return row.marks
        .filter { it.type != RefLabel.Type.SERVER || it.name.substringAfter('/') !in here }
        .sortedBy {
            when {
                it.type == RefLabel.Type.HERE -> 0
                it.type == RefLabel.Type.TAG -> 3
                it.kind == row.role -> 1
                else -> 2
            }
        }
}

internal fun RefLabel.compactName() =
    if (type == RefLabel.Type.SERVER) name.removePrefix("origin/") else name

@Composable
internal fun CommitRow(
    r: GraphRow,
    columns: HistoryColumns,
    selected: Boolean,
    shared: Set<String>,
    follow: (RefLabel) -> Unit,
    open: () -> Unit,
) {
    val p = c
    val refs = remember(r) { visibleRefs(r) }
    val extra = columns.refs == 0.dp && refs.isNotEmpty()
    val here = refs.any { it.type == RefLabel.Type.HERE }
    val commit = r.commit
    Row(
        Modifier.fillMaxWidth()
            .press(
                round(0),
                if (selected) p.soft else Color.Transparent,
                if (selected) p.soft else p.raise,
                onClick = open,
            )
            .padding(end = columns.end)
            .height(if (extra) 51.dp else 34.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GraphNode(r, columns, here)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Tip(commit.subject, Modifier.weight(1f).padding(end = 8.dp)) {
                    Label(
                        commit.subject,
                        Modifier.fillMaxWidth(),
                        color = if (r.merge && !here) p.mute else p.ink,
                        weight = if (here) FontWeight.SemiBold else FontWeight.Normal,
                        lines = 1,
                    )
                }
                if (shared.isNotEmpty())
                    Tip(shared.joinToString("\n", limit = 10)) {
                        Row(
                            Modifier.padding(end = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icons.overlap.Draw(p.accent, 15.dp)
                            Label(" ${shared.size}", color = p.accent, size = 11.sp)
                        }
                    }
                if (columns.refs > 0.dp)
                    PrimaryRef(r, refs, Modifier.width(columns.refs).padding(end = 8.dp), follow)
                if (columns.author > 0.dp)
                    Tip(commit.author, Modifier.width(columns.author).padding(end = 8.dp)) {
                        Label(commit.author, color = p.mute, size = 12.sp, lines = 1)
                    }
                if (columns.hash > 0.dp)
                    Label(
                        commit.hash.take(8),
                        Modifier.width(columns.hash),
                        style = mono(p.mute, 11.sp),
                        lines = 1,
                    )
                Tip(day(commit.time * 1000, true), Modifier.width(columns.date)) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                        Label(shortTime(commit.time), color = p.mute, size = 11.5.sp, lines = 1)
                    }
                }
            }
            if (extra) PrimaryRef(r, refs, Modifier.fillMaxWidth(), follow)
        }
    }
}

private fun shortTime(seconds: Long): String {
    val zone = ZoneId.systemDefault()
    val time = Instant.ofEpochSecond(seconds).atZone(zone)
    val today = LocalDate.now(zone)
    val pattern =
        when {
            today == time.toLocalDate() -> "HH:mm"
            today.year == time.year -> "d MMM"
            else -> "dd.MM.yy"
        }
    val locale = if (Lang.russian()) Locale.of("ru") else Locale.ENGLISH
    return time.format(DateTimeFormatter.ofPattern(pattern, locale))
}

@Composable
private fun PrimaryRef(
    row: GraphRow,
    refs: List<RefLabel>,
    modifier: Modifier,
    follow: (RefLabel) -> Unit,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        val first = refs.firstOrNull() ?: return@Row
        RefBadge(row, first, Modifier.weight(1f, false), compact = true) { follow(first) }
        if (refs.size > 1)
            Tip(refs.drop(1).joinToString("\n") { it.name }) {
                Label(
                    "+${refs.size-1}",
                    Modifier.padding(start = 5.dp),
                    color = c.mute,
                    size = 11.sp,
                )
            }
    }
}

@Composable
internal fun RefBadge(
    row: GraphRow,
    mark: RefLabel,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    follow: () -> Unit,
) {
    val current = mark.type == RefLabel.Type.HERE
    val remote = mark.type == RefLabel.Type.SERVER
    val tag = mark.type == RefLabel.Type.TAG
    val same =
        !tag &&
            !remote &&
            row.marks.any {
                it.type == RefLabel.Type.SERVER && it.name.substringAfter('/') == mark.name
            }
    val ink = if (tag) c.mute else c.branches[mark.kind]
    val fill = c.badge(ink, current, remote)
    val name = mark.name
    val tip =
        when {
            tag -> tr("Tag ", "Метка ") + name
            remote -> tr("Remote branch ", "Ветка на сервере ") + name
            same -> name + tr(" · same on the server", " · совпадает с сервером")
            else -> tr("Local branch ", "Локальная ветка ") + name
        }
    val icon =
        when {
            current -> Icons.check
            remote -> Icons.server
            tag -> Icons.tag
            else -> null
        }
    Tip(tip + tr(" · Show history from here", " · Показать историю отсюда"), modifier) {
        Row(
            Modifier.press(round(5), fill, c.soft, onClick = follow)
                .then(
                    if (remote || current) Modifier.border(1.dp, c.branchOutline(ink), round(5))
                    else Modifier
                )
                .padding(horizontal = 6.dp, vertical = 1.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (icon != null) icon.Draw(ink, 12.dp)
            Label(
                if (compact) mark.compactName() else name,
                Modifier.weight(1f, false),
                color = ink,
                size = 11.5.sp,
                weight = if (current) FontWeight.SemiBold else FontWeight.Medium,
                lines = 1,
            )
            if (same) Dot(ink, 5)
        }
    }
}

@Composable
private fun GraphNode(r: GraphRow, columns: HistoryColumns, here: Boolean) {
    val p = c
    Canvas(Modifier.width(columns.graph).fillMaxHeight().clipToBounds()) {
        val spacing = columns.spacing.toPx()
        if (!columns.filtered) drawLanes(r, p, size.height, spacing)
        val at =
            Offset(12.dp.toPx() + if (columns.filtered) 0f else r.lane * spacing, size.height / 2)
        val color = p.branches[r.role]
        if (here) drawCircle(color.copy(alpha = 0.2f), 9.dp.toPx(), at)
        drawCircle(color, (if (here) 5.5.dp else 4.5.dp).toPx(), at)
        if (r.merge) drawCircle(p.panel, 2.4.dp.toPx(), at)
    }
}

internal fun DrawScope.drawLanes(r: GraphRow, p: Palette, height: Float, spacing: Float) {
    fun x(lane: Int) = 12.dp.toPx() + spacing * lane
    val mid = height / 2
    val wide = 2.25.dp.toPx()
    for (l in r.segments) {
        val color = p.branches[l.role]
        when (l.way) {
            GraphSegment.Way.PASS ->
                drawLine(color, Offset(x(l.from), 0f), Offset(x(l.from), height), wide)
            GraphSegment.Way.TOP ->
                if (l.from == l.to)
                    drawLine(color, Offset(x(l.from), 0f), Offset(x(l.to), mid), wide)
                else
                    drawPath(
                        Path().apply {
                            moveTo(x(l.from), 0f)
                            cubicTo(x(l.from), mid * 0.85f, x(l.to), mid * 0.35f, x(l.to), mid)
                        },
                        color,
                        style =
                            androidx.compose.ui.graphics.drawscope.Stroke(
                                wide,
                                cap = StrokeCap.Round,
                            ),
                    )
            GraphSegment.Way.BOTTOM -> {
                val end = height
                if (l.from == l.to)
                    drawLine(color, Offset(x(l.from), mid), Offset(x(l.to), height), wide)
                else {
                    drawPath(
                        Path().apply {
                            moveTo(x(l.from), mid)
                            cubicTo(
                                x(l.from),
                                mid + (end - mid) * 0.65f,
                                x(l.to),
                                mid + (end - mid) * 0.15f,
                                x(l.to),
                                end,
                            )
                        },
                        color,
                        style =
                            androidx.compose.ui.graphics.drawscope.Stroke(
                                wide,
                                cap = StrokeCap.Round,
                            ),
                    )
                }
            }
        }
    }
}
