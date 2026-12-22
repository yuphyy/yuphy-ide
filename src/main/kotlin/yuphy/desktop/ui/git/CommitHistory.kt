package yuphy.desktop.ui.git

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.application.git.GitFlow
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.tr
import yuphy.desktop.domain.git.BranchRole
import yuphy.desktop.domain.git.GitFlowState
import yuphy.desktop.domain.git.GraphRow
import yuphy.desktop.domain.git.GraphSegment
import yuphy.desktop.domain.git.RefLabel
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Dot
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.Note
import yuphy.desktop.ui.kit.PathLabel
import yuphy.desktop.ui.kit.Scroller
import yuphy.desktop.ui.kit.Tip
import yuphy.desktop.ui.kit.WrapRow
import yuphy.desktop.ui.kit.day
import yuphy.desktop.ui.kit.press
import yuphy.desktop.ui.kit.round
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.system.SystemClipboard
import yuphy.desktop.ui.theme.Palette
import yuphy.desktop.ui.theme.c

// ------------------------------------------------------------------- picture --

@Composable
internal fun Legend(s: GitFlowState) {
    val shown = remember(s) { s.rows.mapTo(HashSet()) { it.role } }
    Row(
        Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        for ((x, name) in
            listOf(
                BranchRole.MAIN to s.scheme.main,
                BranchRole.DEVELOP to s.scheme.develop,
                BranchRole.FEATURE to tr("features", "функции"),
                BranchRole.RELEASE to tr("releases", "релизы"),
                BranchRole.HOTFIX to tr("hotfixes", "хотфиксы"),
                BranchRole.OTHER to tr("others", "другие"),
            )) if (x in shown)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Dot(c.colorOfBranch(x), 8)
                Spacer(Modifier.width(6.dp))
                Label(name, color = c.mute, size = 12.sp, lines = 1)
            }
    }
}

private val LANE = 15.dp

private val ROW = 30.dp

private const val LANES = 10

private const val SHOWN_FILES = 14

@Composable
internal fun ColumnScope.CommitHistory(app: App, w: Workspace, s: GitFlowState) {
    val list = rememberLazyListState()
    var open by remember { mutableStateOf("") }
    var look by remember { mutableStateOf<GitFlow.CommitDetails?>(null) }
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val wide = maxWidth > 560.dp
        LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(bottom = 8.dp)) {
            items(s.rows.size, { s.rows[it].commit.hash }) { i ->
                val r = s.rows[i]
                val shown = r.commit.hash == open
                Column {
                    CommitRow(r, s.lanes, shown, wide) {
                        look = null
                        open = if (shown) "" else r.commit.hash
                        if (!shown) w.gitFlow.details(r.commit) { if (open == it.hash) look = it }
                    }
                    if (shown)
                        CommitDetails(app, w, r, s.lanes, look?.takeIf { it.hash == r.commit.hash })
                }
            }
            if (s.more)
                item("more") {
                    Box(Modifier.padding(10.dp)) {
                        Action(tr("Show older ones", "Показать более старые"), small = true) {
                            w.gitFlow.more()
                        }
                    }
                }
        }
        Scroller(list)
    }
}

internal fun DrawScope.drawLanes(r: GraphRow, p: Palette, height: Float) {
    fun x(lane: Int) = (12.dp + LANE * lane).toPx()
    val mid = ROW.toPx() / 2
    val wide = 2.dp.toPx()
    for (l in r.segments) {
        val color = p.colorOfBranch(l.role)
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
                val end = ROW.toPx()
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
                    if (height > end)
                        drawLine(color, Offset(x(l.to), end), Offset(x(l.to), height), wide)
                }
            }
        }
    }
}

@Composable
private fun CommitRow(r: GraphRow, lanes: Int, shown: Boolean, wide: Boolean, onClick: () -> Unit) {
    val p = c
    val here = r.marks.any { it.type == RefLabel.Type.HERE }
    Row(
        Modifier.fillMaxWidth()
            .height(ROW)
            .press(
                round(0),
                if (shown) p.soft else Color.Transparent,
                if (shown) p.soft else p.raise,
                onClick = onClick,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.width(LANE * minOf(lanes, LANES) + 12.dp).fillMaxHeight().clipToBounds()) {
            drawLanes(r, p, size.height)
            val at = Offset((12.dp + LANE * r.lane).toPx(), size.height / 2)
            val color = p.colorOfBranch(r.role)
            if (here) drawCircle(color.copy(alpha = 0.28f), 9.dp.toPx(), at)
            drawCircle(color, (if (r.merge) 4.6.dp else 5.dp).toPx(), at)
            if (r.merge) drawCircle(p.panel, 2.4.dp.toPx(), at)
        }
        RefBadges(r)
        Label(
            r.commit.subject,
            Modifier.weight(1f),
            color = if (r.merge) p.mute else p.ink,
            lines = 1,
        )
        if (wide)
            Label(
                r.commit.author,
                Modifier.padding(start = 10.dp).widthIn(max = 130.dp),
                color = p.mute,
                size = 12.sp,
                lines = 1,
            )
        Label(
            day(r.commit.time * 1000),
            Modifier.padding(start = 10.dp, end = 14.dp),
            color = p.mute,
            size = 12.sp,
            lines = 1,
        )
    }
}

@Composable
private fun RefBadges(r: GraphRow) {
    val p = c
    val here =
        r.marks
            .filter { it.type == RefLabel.Type.HERE || it.type == RefLabel.Type.LOCAL }
            .mapTo(HashSet()) { it.name }
    // a branch and its copy on the server on one commit are one thing to know
    val shown =
        r.marks.filter { it.type != RefLabel.Type.SERVER || it.name.substringAfter('/') !in here }
    for (m in shown.take(3)) {
        val same =
            m.type != RefLabel.Type.TAG &&
                r.marks.any {
                    it.type == RefLabel.Type.SERVER && it.name.substringAfter('/') == m.name
                }
        val color = if (m.type == RefLabel.Type.TAG) p.ink else p.colorOfBranch(m.kind)
        Tip(
            when (m.type) {
                RefLabel.Type.TAG -> tr("Tag ", "Метка ") + m.name
                RefLabel.Type.SERVER -> tr("On the server: ", "На сервере: ") + m.name
                else ->
                    m.name +
                        if (same) tr(", the same on the server", ", на сервере то же самое")
                        else
                            tr(
                                ", only on this computer or different on the server",
                                ", только здесь или на сервере другая",
                            )
            }
        ) {
            Row(
                Modifier.padding(end = 6.dp)
                    .then(
                        if (m.type == RefLabel.Type.SERVER)
                            Modifier.border(1.dp, color.copy(alpha = 0.5f), round(5))
                        else
                            Modifier.background(
                                color.copy(
                                    alpha = if (m.type == RefLabel.Type.HERE) 0.26f else 0.13f
                                ),
                                round(5),
                            )
                    )
                    .padding(horizontal = 6.dp, vertical = 1.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Label(
                    m.name,
                    Modifier.widthIn(max = 150.dp),
                    color = color,
                    size = 11.5.sp,
                    weight =
                        if (m.type == RefLabel.Type.HERE) FontWeight.SemiBold
                        else FontWeight.Normal,
                    lines = 1,
                )
                if (same) {
                    Spacer(Modifier.width(5.dp))
                    Dot(color, 5)
                }
            }
        }
    }
    if (shown.size > 3) Note("+${shown.size - 3}", Modifier.padding(end = 6.dp))
}

/** A commit from inside: its words, its files and what can be done with it. */
@Composable
private fun CommitDetails(
    app: App,
    w: Workspace,
    r: GraphRow,
    lanes: Int,
    look: GitFlow.CommitDetails?,
) {
    app.live()
    val p = c
    val free = w.branches.doing == null
    val room = LANE * minOf(lanes, LANES) + 12.dp
    // the lines go on beside the opened commit
    Row(
        Modifier.fillMaxWidth().background(p.soft.copy(alpha = 0.35f)).drawBehind {
            clipRect(right = room.toPx()) {
                for (l in r.segments) if (l.way != GraphSegment.Way.TOP)
                    (12.dp + LANE * l.to).toPx().let { x ->
                        drawLine(
                            p.colorOfBranch(l.role),
                            Offset(x, 0f),
                            Offset(x, size.height),
                            2.dp.toPx(),
                        )
                    }
            }
        }
    ) {
        Spacer(Modifier.width(room))
        Column(
            Modifier.weight(1f).padding(end = 14.dp, top = 6.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Note(
                "${r.commit.author} · ${day(r.commit.time * 1000, true)} · ${r.commit.hash.take(8)}"
            )
            if (look == null) Note(tr("Looking…", "Смотрю…"))
            else {
                val rest = look.text.substringAfter('\n', "").trim()
                if (rest.isNotEmpty()) SelectionContainer { Label(rest.take(4000)) }
                var all by remember(look) { mutableStateOf(false) }
                Column {
                    for (x in if (all) look.files else look.files.take(SHOWN_FILES)) Row(
                        Modifier.fillMaxWidth()
                            .press(round(6), Color.Transparent, p.raise) { w.compare(look, x) }
                            .padding(horizontal = 5.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PathLabel(
                            x.path,
                            Modifier.weight(1f),
                            if (x.isDeleted) p.mute else if (x.isNew) p.ok else p.ink,
                        )
                        Label(x.mark, Modifier.padding(start = 8.dp), color = p.mute)
                    }
                    if (!all && look.files.size > SHOWN_FILES)
                        Action(
                            tr(
                                "Show ${look.files.size - SHOWN_FILES} more",
                                "Показать ещё ${look.files.size - SHOWN_FILES}",
                            ),
                            Look.QUIET,
                            small = true,
                        ) {
                            all = true
                        }
                    if (look.files.isEmpty())
                        Note(tr("It has changed no files.", "Файлов он не менял."))
                }
            }
            WrapRow {
                val list = w.branches.list ?: emptyList()
                for (m in
                    r.marks
                        .filter {
                            it.type == RefLabel.Type.LOCAL || it.type == RefLabel.Type.SERVER
                        }
                        .distinctBy {
                            if (it.type == RefLabel.Type.SERVER) it.name.substringAfter('/')
                            else it.name
                        }
                        .take(3)) {
                    val branch = list.firstOrNull { it.name == m.name }
                    if (branch != null && !branch.current)
                        Action(
                            tr("Go to ", "Перейти в ") + branch.short,
                            small = true,
                            enabled = free,
                        ) {
                            w.branches.go(branch)
                        }
                }
                Action(tr("Copy the hash", "Скопировать хеш"), Look.QUIET, small = true) {
                    SystemClipboard.copy(r.commit.hash)
                }
            }
        }
    }
}
