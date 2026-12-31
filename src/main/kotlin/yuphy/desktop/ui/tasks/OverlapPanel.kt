// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.application.git.*
import yuphy.desktop.application.git.GitReadiness
import yuphy.desktop.common.tr
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.state.Side
import yuphy.desktop.ui.state.TaskBoard
import yuphy.desktop.ui.theme.*
import yuphy.engine.common.Secrecy

@Composable
internal fun TaskTabs(board: TaskBoard) {
    val matches =
        board.overlaps.report?.takeIf { it.unknown.isEmpty() || it.pairs.isNotEmpty() }?.pairs?.size
    Action(
        tr("Tasks", "Задачи") +
            "  " +
            (board.jobs.size + board.dependencies.plans.values.count { !it.bound }),
        if (board.showOverlaps) Look.QUIET else Look.SOFT,
    ) {
        board.showOverlaps = false
    }
    Action(
        tr("Overlaps", "Пересечения") + (matches?.let { "  $it" } ?: ""),
        if (board.showOverlaps) Look.SOFT else Look.QUIET,
    ) {
        board.showOverlaps = true
    }
}

private fun display(path: String) =
    Secrecy.mask(path)
        .replace("\\", "\\\\")
        .replace("\n", "\\n")
        .replace("\r", "\\r")
        .replace("\t", "\\t")

@Composable
internal fun OverlapHint(board: TaskBoard, task: WorkTask) {
    if (board.jobs.size < 2) return
    val report = board.overlaps.report
    if (report == null) {
        Note(tr("Checking paths…", "Проверяю пути…"))
        return
    }
    val status = report.status(task)
    val links = report.matches(task)
    val first = links.firstOrNull()
    if (status == OverlapStatus.NONE) {
        Note(status.label())
        return
    }
    val tint = if (status == OverlapStatus.POTENTIAL) c.accent else c.warn
    Row(
        Modifier.fillMaxWidth()
            .press(round(7), tint.copy(alpha = .08f), c.raise) { board.showOverlaps = true }
            .padding(horizontal = 9.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icons.branch.Draw(tint)
        Label(status.label(), color = tint, weight = FontWeight.SemiBold, size = 12.sp)
        val summary =
            if (first == null) tr("Check Git", "Проверьте Git")
            else
                Secrecy.mask(board.name(first.other(task))) +
                    "  ·  " +
                    display(first.actual.firstOrNull() ?: first.planned.first())
        Label(summary, Modifier.weight(1f), lines = 1, size = 12.sp)
        if (links.size > 1) Note("+" + (links.size - 1))
        Label("→", color = tint)
    }
}

internal fun taskStep(size: Int) =
    when (size) {
        0 ->
            tr(
                "Create the first task, then add another to compare paths.",
                "Создайте первую задачу, затем добавьте ещё одну для сравнения путей.",
            )
        1 ->
            tr(
                "Create a second task to compare paths.",
                "Создайте вторую задачу для сравнения путей.",
            )
        else ->
            tr(
                "Choose tasks and a target branch to check compatibility.",
                "Выберите задачи и целевую ветку для проверки совместимости.",
            )
    }

@Composable
internal fun BaseStatus(app: App, board: TaskBoard) {
    if (board.git != GitReadiness.READY)
        WrapRow {
            Note(
                tr(
                    "Planning is available. To run, link a Git workspace with a commit.",
                    "Планировать можно уже сейчас. Для запуска нужна рабочая папка Git с коммитом.",
                )
            )
            if (app.workspace?.scope?.gitEnabled == true) Note(board.git.description())
            else
                Note(
                    tr(
                        "Enable Git from the Commit panel when ready.",
                        "Когда будете готовы, включите Git в разделе «Коммит».",
                    )
                )
            Action(tr("Commit", "Коммит"), Look.SOFT, small = true, enabled = !board.busy) {
                board.close()
                app.side = Side.COMMIT
            }
        }
    else if (board.jobs.isNotEmpty() && (!board.showOverlaps || board.jobs.size >= 2))
        Note(taskStep(board.jobs.size))
}

@Composable
internal fun OverlapPanel(board: TaskBoard) {
    val report = board.overlaps.report
    if (board.jobs.size < 2) {
        if (board.git == GitReadiness.READY) Label(taskStep(board.jobs.size))
        return
    }
    if (report == null) {
        Label(tr("Checking paths…", "Проверяю пути…"))
        return
    }
    if (report.unknown.isNotEmpty()) {
        Label(
            tr(
                "Could not verify these worktrees. Check Git and refresh.",
                "Не удалось проверить рабочие деревья. Проверьте Git и обновите список.",
            ),
            color = c.warn,
        )
        for (task in report.unknown) Note(Secrecy.mask(board.name(task)) + "  ·  " + task.branch)
    }
    if (report.pairs.isEmpty() && report.unknown.isEmpty())
        Label(OverlapStatus.NONE.label(), weight = FontWeight.SemiBold)
    Label(
        tr(
            "Matching paths are a signal to review. Git checks for conflicts at merge time. Agents keep working.",
            "Общий путь — повод сверить правки. Git проверит конфликты при слиянии. Агенты продолжают работу.",
        ),
        color = c.mute,
    )
    for (pair in report.pairs) key(pair.first.id, pair.second.id) {
        Card(c.line) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Participant(board, pair.first, c.branches.main)
                Intersection()
                Participant(board, pair.second, c.branches.feature)
            }
            Divider()
            if (pair.actual.isNotEmpty())
                PathGroup(
                    tr("Changed by both tasks", "Правки в обеих задачах"),
                    pair.actual,
                    c.warn,
                )
            if (pair.planned.isNotEmpty())
                PathGroup(
                    tr("Potential overlap · planned scope", "Возможное пересечение по плану"),
                    pair.planned,
                    c.accent,
                ) { path ->
                    when {
                        path in report.paths[pair.first].orEmpty() ->
                            Secrecy.mask(board.name(pair.first)) +
                                "  ·  " +
                                tr("changed", "есть правки")
                        path in report.paths[pair.second].orEmpty() ->
                            Secrecy.mask(board.name(pair.second)) +
                                "  ·  " +
                                tr("changed", "есть правки")
                        else -> tr("Both plans", "В обоих планах")
                    }
                }
        }
    }
}

@Composable
private fun RowScope.Participant(board: TaskBoard, task: WorkTask, tint: Color) {
    Column(
        Modifier.weight(1f).background(c.raise, round(8)).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Label(Secrecy.mask(board.name(task)), weight = FontWeight.SemiBold, lines = 2)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icons.branch.Draw(tint)
            Label(task.branch, Modifier.weight(1f), style = mono(tint), lines = 1)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Note(tr("Base", "Основа") + "  " + task.base.take(8), Modifier.weight(1f))
            Action(
                tr("Review", "Сравнить"),
                Look.SOFT,
                small = true,
                enabled = !board.busy && board.jobs.none { it.task == task && it.problem != null },
            ) {
                board.inspect(task)
            }
        }
    }
}

@Composable
private fun Intersection() {
    val left = c.branches.main
    val right = c.branches.feature
    Canvas(Modifier.width(80.dp).height(36.dp)) {
        val r = 11.dp.toPx()
        val line = 1.6.dp.toPx()
        for ((sign, tint) in listOf(-1f to left, 1f to right)) {
            val at = center + Offset(sign * r * .55f, 0f)
            drawLine(tint, center + Offset(sign * center.x, 0f), at + Offset(sign * r, 0f), line)
            drawCircle(tint.copy(alpha = .12f), r, at)
            drawCircle(tint, r, at, style = Stroke(line))
        }
    }
}

@Composable
private fun PathGroup(
    label: String,
    files: List<String>,
    tint: Color,
    source: ((String) -> String)? = null,
) {
    var count by remember { mutableIntStateOf(4) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Label(label, color = tint, weight = FontWeight.SemiBold)
        Label(
            files.size.toString(),
            Modifier.background(tint.copy(alpha = .12f), round(6))
                .padding(horizontal = 7.dp, vertical = 2.dp),
            color = tint,
            size = 12.sp,
        )
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (path in files.take(count)) Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Label(display(path), Modifier.weight(1f), style = mono(c.ink))
            if (source != null)
                Label(
                    source(path),
                    Modifier.widthIn(max = 230.dp),
                    color = c.mute,
                    size = 12.sp,
                    lines = 2,
                )
        }
    }
    if (files.size > count)
        Action(tr("Show more", "Показать ещё"), Look.QUIET, small = true) { count += 20 }
}
