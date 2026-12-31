// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.application.git.TaskDiff
import yuphy.desktop.application.project.*
import yuphy.desktop.common.tr
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.TaskBoard
import yuphy.desktop.ui.theme.c
import yuphy.engine.common.Secrecy

@Composable
internal fun DependencyPanel(
    board: TaskBoard,
    task: TaskRef,
    report: DependencyReport,
    editing: Boolean,
) {
    val links = report.links[task.id].orEmpty()
    for (link in links) {
        val row = board.jobs.find { it.task.id == link.predecessor }
        val plan = board.dependencies.plans[link.predecessor]?.takeUnless { it.bound }
        val outcome = report.outcome(link.predecessor)
        val accepted = outcome == TaskOutcome.ACCEPTED
        val broken = outcome == TaskOutcome.ARCHIVED || outcome == TaskOutcome.BROKEN
        val tint = if (broken) c.bad else if (accepted) c.accent else c.warn
        Row(
            Modifier.fillMaxWidth()
                .background(tint.copy(alpha = .08f), round(7))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f)) {
                val prefix =
                    if (accepted) tr("Depends on", "Зависит от") else tr("Waiting for", "Ждёт")
                val name =
                    row?.task?.let(board::name)
                        ?: plan?.title
                        ?: board.dependencies.names[link.predecessor]
                        ?: link.title
                Label(
                    "$prefix  ·  " + Secrecy.mask(name),
                    weight = FontWeight.SemiBold,
                    size = 13.sp,
                    lines = 2,
                )
                Note(outcome.label() + "  ·  " + link.predecessor.take(8), color = tint)
            }
            if (row != null && !broken)
                Action(
                    tr("Open task", "К задаче"),
                    Look.SOFT,
                    small = true,
                    enabled = !board.busy,
                ) {
                    board.open(row.task)
                }
            if (plan != null && !broken && row == null)
                Action(tr("Open plan", "К плану"), Look.SOFT, small = true, enabled = !board.busy) {
                    board.planning.edit(yuphy.desktop.ui.state.PlanPage.SCHEDULE, plan = plan)
                }
            if (editing || broken)
                Action(tr("Unlink", "Убрать связь"), small = true, enabled = !board.busy) {
                    board.planning.unlink(task, link)
                }
        }
    }
    if (!editing) return
    Label(
        tr("Which result does this task need?", "Чей результат нужен этой задаче?"),
        weight = FontWeight.SemiBold,
    )
    Note(
        tr(
            "Dependencies only indicate readiness. You start each task yourself.",
            "Связи показывают готовность. Каждую задачу вы запускаете сами.",
        )
    )
    val available =
        board.jobs
            .filter { row ->
                row.task.id != task.id &&
                    row.task.id !in board.dependencies.archived &&
                    row.problem == null &&
                    !board.progress(row).archived &&
                    links.none { it.predecessor == row.task.id }
            }
            .map { board.planning.ref(it.task) } +
            board.dependencies.plans.values
                .filter { plan ->
                    !plan.bound &&
                        plan.id != task.id &&
                        plan.id !in board.dependencies.archived &&
                        links.none { it.predecessor == plan.id }
                }
                .map { it.ref }
    if (available.isEmpty()) Note(tr("No other tasks to link.", "Других задач для связи нет."))
    for (other in available) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Label(Secrecy.mask(other.title), lines = 2)
                Note(
                    Secrecy.mask(other.task?.branch ?: tr("Plan", "План")) +
                        "  ·  " +
                        other.id.take(8)
                )
            }
            Action(tr("Add dependency", "Добавить связь"), small = true, enabled = !board.busy) {
                board.planning.link(task, other)
            }
        }
    }
}

@Composable
internal fun ReviewDecision(board: TaskBoard, view: TaskDiff) {
    val task = view.task
    val row = board.jobs.firstOrNull { it.task == task } ?: return
    val progress = board.progress(row)
    if (
        board.confirming ||
            !progress.reviewable ||
            (progress.status != TaskStatus.DONE && view.source == task.base)
    )
        return
    val previous = board.dependencies.decisions[task.id]
    val current =
        previous?.takeIf {
            it.commit == view.source &&
                it.reply == progress.reply &&
                !view.dirty &&
                (!it.accepted || board.dependencyReport().outcome(task.id) == TaskOutcome.ACCEPTED)
        }
    Card(c.line) {
        Label(
            tr("Result for dependent tasks", "Результат для зависимых задач"),
            weight = FontWeight.SemiBold,
        )
        if (!board.specs.info[task.id]?.blocker.isNullOrBlank()) {
            Note(
                if (board.specs.info[task.id]?.preliminary == true)
                    tr(
                        "Preliminary decision only. Check the remaining criteria on the candidate.",
                        "Только предварительное решение. Оставшиеся критерии проверьте на кандидате.",
                    )
                else
                    tr(
                        "Complete the required task checks first.",
                        "Сначала подтвердите обязательные критерии задачи.",
                    ),
                color = c.warn,
            )
        }
        if (current != null)
            Label(
                if (current.accepted) TaskOutcome.ACCEPTED.label() else TaskOutcome.REJECTED.label()
            )
        Note(
            tr(
                "This decision is local. It does not merge branches or start agents.",
                "Решение сохранится на этом компьютере. Ветки останутся на месте, агенты не запустятся.",
            )
        )
        WrapRow {
            if (current?.accepted != true)
                Action(
                    tr("Accept result", "Принять результат"),
                    Look.SOFT,
                    enabled =
                        !board.busy &&
                            !view.dirty &&
                            board.specs.info[task.id]?.preliminary != false,
                    small = true,
                ) {
                    board.decide(view, true)
                }
            if (current?.accepted != false)
                Action(
                    tr("Reject result", "Отклонить результат"),
                    enabled = !board.busy,
                    small = true,
                ) {
                    board.decide(view, false)
                }
        }
    }
}
