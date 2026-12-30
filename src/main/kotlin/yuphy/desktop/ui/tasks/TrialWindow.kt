// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import androidx.compose.foundation.layout.*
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
        Action(
            if (panel.acceptance.history == null) tr("History", "История")
            else tr("Hide history", "Скрыть историю"),
            Look.QUIET,
            small = true,
            enabled = !board.busy,
        ) {
            panel.acceptance.toggleHistory()
        }
    }
    panel.acceptance.history?.let { TrialHistoryWindow(it) }
    Note(
        tr(
            "Building a trial leaves branches unchanged. Running checks and accepting a candidate each require confirmation.",
            "Пробное объединение не меняет ветки. Запуск проверок и приёмку кандидата нужно подтвердить по отдельности.",
        )
    )
    if (previous != null) TrialDetails(board, previous, report)
    if (previous?.folder != null) return
    if (!board.busy && panel.targets.isEmpty()) {
        Note(
            tr(
                "No available local branches. Open Commit to check the repository and its first commit.",
                "Нет доступных локальных веток. Проверьте репозиторий и первый коммит в разделе «Коммит».",
            )
        )
        return
    }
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
                Label(Secrecy.mask(board.name(row.task)), weight = FontWeight.SemiBold)
                Note(Secrecy.mask(item.branch) + "  ·  " + item.head.take(12))
                if (panel.choice(row, report) != item)
                    Note(
                        if (board.live(row.task)?.inUse == true) tr("Folder in use", "Папка занята")
                        else report.outcome(item.id).label(),
                        color = c.warn,
                    )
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
    if (branch == null)
        Note(
            tr("Choose a local target branch.", "Выберите локальную целевую ветку."),
            color = c.warn,
        )
    else if (panel.selected.size < 2)
        Note(
            tr("Select at least two accepted tasks.", "Выберите хотя бы две принятые задачи."),
            color = c.warn,
        )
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
                Label(Secrecy.mask(board.name(task)), weight = FontWeight.SemiBold)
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
    val state = panel.state(run, report)
    AcceptanceWindow(board, run, state, report)
    if (state == TrialState.READY) TrialCriteria(board, run)
    if (panel.checking(run, report) || panel.acceptance.returning) return
    if (run.folder != null) {
        if (
            !panel.gate.confirmingRun &&
                !panel.gate.confirmingMerge &&
                !panel.removing &&
                state in listOf(TrialState.READY, TrialState.STALE)
        )
            ReviewerWindow(board, run, state)
        if ((panel.agent.preview != null && state == TrialState.READY) || panel.agent.running)
            return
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
            "Remove only the clean trial folder. All branches and a summary of this attempt will stay.",
            "Удалится только чистая временная папка. Ветки и сводка этой попытки сохранятся.",
        ),
        color = c.warn,
    )
    WrapRow {
        Action(tr("Confirm removal", "Подтвердить удаление"), enabled = !busy) { panel.discard() }
        Action(tr("Cancel", "Отмена"), enabled = !busy) { panel.removing = false }
    }
}
