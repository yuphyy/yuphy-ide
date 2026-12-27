// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import yuphy.desktop.application.project.*
import yuphy.desktop.common.tr
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.TaskBoard
import yuphy.desktop.ui.state.TrialPanel
import yuphy.desktop.ui.theme.c
import yuphy.engine.common.Secrecy

@Composable
internal fun TrialWindow(board: TaskBoard) {
    val panel = board.trials
    val previous = panel.result
    val report = board.dependencyReport()
    WrapRow {
        Action(tr("All tasks", "Все задачи"), Look.QUIET, enabled = !board.busy) {
            panel.close()
            board.error = null
        }
        Label(tr("Check compatibility", "Проверить совместимость"), weight = FontWeight.Bold)
    }
    Note(
        tr(
            "Building a trial leaves branches unchanged. Running checks and accepting a candidate each require confirmation.",
            "Пробное объединение не меняет ветки. Запуск проверок и приёмку кандидата нужно подтвердить по отдельности.",
        )
    )
    if (previous != null) TrialDetails(board, previous, report)
    if (previous?.folder != null) return
    val branch = panel.target
    Card(c.line) {
        Label(tr("Local target branch", "Локальная целевая ветка"), weight = FontWeight.SemiBold)
        var open by remember { mutableStateOf(false) }
        WrapRow {
            Box {
                Action(
                    branch?.branch?.let { Secrecy.mask(it) }
                        ?: tr("Choose branch…", "Выбрать ветку…"),
                    Look.SOFT,
                    enabled = !board.busy,
                ) {
                    open = true
                }
                Menu(
                    open,
                    { open = false },
                    panel.targets.map { item ->
                        Choice(
                            Secrecy.mask(item.branch),
                            item.head.take(12),
                            chosen = item == branch,
                        ) {
                            panel.choose(item)
                            open = false
                        }
                    },
                )
            }
            if (branch != null) Note(branch.head)
        }
    }
    Label(
        tr("Merge order", "Порядок объединения") + "  ·  " + panel.selected.size,
        weight = FontWeight.SemiBold,
    )
    for ((i, item) in panel.selected.withIndex()) {
        val row = board.jobs.firstOrNull { it.task.id == item.id } ?: continue
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Label((i + 1).toString(), color = c.accent, weight = FontWeight.Bold)
            Column(Modifier.weight(1f)) {
                Label(Secrecy.mask(row.task.title), weight = FontWeight.SemiBold)
                Note(Secrecy.mask(item.branch) + "  ·  " + item.head.take(12))
            }
            Action(tr("Up", "Выше"), small = true, enabled = !board.busy && i > 0) {
                panel.move(i, i - 1)
            }
            Action(
                tr("Down", "Ниже"),
                small = true,
                enabled = !board.busy && i < panel.selected.lastIndex,
            ) {
                panel.move(i, i + 1)
            }
            Action(tr("Remove", "Убрать"), Look.QUIET, small = true, enabled = !board.busy) {
                panel.toggle(row)
            }
        }
    }
    Action(
        tr("Build trial candidate", "Собрать пробный кандидат"),
        Look.MAIN,
        enabled =
            !board.busy &&
                branch != null &&
                panel.selected.size >= 2 &&
                panel.eligible(panel.selected, report),
    ) {
        panel.build()
    }
    Divider()
    Note(
        tr(
            "Choose at least two tasks. Accept each committed result in Review first.",
            "Выберите хотя бы две задачи. Сначала примите результаты с коммитами на экране сравнения.",
        )
    )
    for (row in board.jobs) {
        val task = row.task
        if (panel.selected.any { it.id == task.id }) continue
        val choice = panel.choice(row, report)
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Label(Secrecy.mask(task.title), weight = FontWeight.SemiBold)
                val detail =
                    when {
                        task.branch == branch?.branch -> tr("Target branch", "Целевая ветка")
                        board.live(task)?.inUse == true -> tr("Folder in use", "Папка занята")
                        else -> report.outcome(task.id).label()
                    }
                Note(Secrecy.mask(task.branch) + "  ·  " + detail)
            }
            Action(
                tr("Add", "Добавить"),
                Look.SOFT,
                small = true,
                enabled = !board.busy && choice != null,
            ) {
                panel.toggle(row)
            }
        }
    }
}

@Composable
private fun TrialDetails(board: TaskBoard, run: TrialResult, report: DependencyReport) {
    val panel = board.trials
    val plan = run.plan
    val state =
        if (run.state == TrialState.READY && !panel.eligible(plan.sources, report)) TrialState.STALE
        else run.state
    val color =
        when (state) {
            TrialState.READY,
            TrialState.ACCEPTED -> c.accent
            TrialState.CONFLICT,
            TrialState.FAILED -> c.bad
            else -> c.warn
        }
    Card(color) {
        Label(
            when (state) {
                TrialState.READY -> tr("Merges without conflicts", "Объединяется без конфликтов")
                TrialState.ACCEPTED -> tr("Accepted locally", "Принято локально")
                TrialState.CONFLICT -> tr("Git found conflicts", "Git обнаружил конфликты")
                TrialState.INTERRUPTED,
                TrialState.BUILDING -> tr("Trial interrupted", "Проверка прервана")
                TrialState.STALE ->
                    tr("Candidate needs rechecking", "Кандидат требует повторной проверки")
                TrialState.FAILED ->
                    tr("Could not finish the trial", "Не удалось завершить проверку")
            },
            color = color,
            weight = FontWeight.Bold,
        )
        Note(
            tr("Target", "Цель") +
                "  ·  " +
                Secrecy.mask(plan.target.branch) +
                "  ·  " +
                plan.target.head.take(12) +
                "  ·  " +
                run.created
        )
        for ((i, source) in plan.sources.withIndex()) {
            val conflict = state == TrialState.CONFLICT && i == run.steps.size
            val title = board.jobs.find { it.task.id == source.id }?.task?.title ?: source.id
            val status =
                when {
                    conflict -> tr("Conflict", "Конфликт")
                    i >= run.steps.size -> tr("Not checked", "Не проверено")
                    else -> source.head.take(12)
                }
            Label(
                (i + 1).toString() +
                    "   " +
                    Secrecy.mask(title + "  ·  " + source.branch) +
                    "  ·  " +
                    status,
                color = if (conflict) c.bad else c.ink,
            )
        }
        if (state == TrialState.CONFLICT) {
            val before =
                listOf(plan.target.branch) + plan.sources.take(run.steps.size).map { it.branch }
            val incoming = plan.sources[run.steps.size].branch
            Label(Secrecy.mask(before.joinToString(" + ") + "  ↔  " + incoming), color = c.bad)
            Note(
                tr(
                    "Stopped at this step. No conflicts were resolved.",
                    "Остановились на этом шаге. Все конфликты оставлены для разбора.",
                )
            )
        }
        if (run.folder != null) {
            SelectionContainer {
                Column {
                    run.steps.lastOrNull()?.let {
                        Note(tr("Commit", "Коммит") + "  ·  " + it.commit)
                        Note(tr("Tree", "Дерево") + "  ·  " + it.tree)
                    }
                    Note(Secrecy.mask(run.folder))
                }
            }
        }
        if (run.paths.isNotEmpty()) {
            Label(
                (if (run.state == TrialState.CONFLICT)
                    tr("Conflicting files", "Конфликтующие файлы")
                else tr("Changes from target", "Изменения относительно цели")) +
                    "  ·  " +
                    run.paths.size
            )
            run.paths.forEach { Note(Secrecy.mask(it)) }
        }
    }
    if (run.folder != null) {
        if (
            !panel.gate.confirmingRun &&
                !panel.gate.confirmingMerge &&
                !panel.removing &&
                state in listOf(TrialState.READY, TrialState.STALE)
        )
            ReviewerWindow(board, run, state)
        if (panel.agent.preview != null || panel.agent.running) return
        if (run.candidate != null || run.checks != null) GateWindow(board, run, state)
        if (!panel.gate.confirmingRun && !panel.gate.confirmingMerge) RemoveTrial(panel, board.busy)
    }
}

@Composable
private fun RemoveTrial(panel: TrialPanel, busy: Boolean) {
    if (!panel.removing) {
        Action(
            tr("Remove temporary folder…", "Удалить временную папку…"),
            small = true,
            enabled = !busy,
        ) {
            panel.removing = true
        }
        return
    }
    Note(
        tr(
            "Only the clean trial folder and its record will be removed. All branches stay.",
            "Удалятся только чистая временная папка и запись проверки. Все ветки сохранятся.",
        ),
        color = c.warn,
    )
    WrapRow {
        Action(tr("Confirm removal", "Подтвердить удаление"), enabled = !busy) { panel.discard() }
        Action(tr("Cancel", "Отмена"), enabled = !busy) { panel.removing = false }
    }
}
