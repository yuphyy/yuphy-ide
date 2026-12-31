// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.application.git.WorkTask
import yuphy.desktop.application.project.*
import yuphy.desktop.common.tr
import yuphy.desktop.ui.agents.*
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.*
import yuphy.desktop.ui.theme.c
import yuphy.engine.common.Secrecy

@Composable
internal fun PlanSummary(app: App, task: WorkTask?, plan: TaskPlan?) {
    val board = app.tasks
    val priority = plan?.priority ?: PlanPriority.NORMAL
    val roles = plan?.staffing
    val selected = roles?.recipients
    val settings = app.settings
    val people =
        remember(settings, roles) {
            val choices = settings.reviewersForTrial()
            listOfNotNull(
                    choices
                        .firstOrNull {
                            it.team == null && it.connection.id + "/" + it.model == selected?.worker
                        }
                        ?.workerLabel,
                    settings.teams().find { "team-" + it.id == selected?.team }?.title,
                    choices.firstOrNull { it.key == selected?.reviewer }?.label,
                )
                .joinToString(" · ")
        }
    var log by remember { mutableStateOf(false) }
    val schedule =
        listOfNotNull(priority.label(), plan?.deadline?.takeIf { it.isNotBlank() })
            .joinToString(" · ")
    WrapRow {
        Action(
            tr("Priority", "Приоритет") + " · " + schedule,
            Look.QUIET,
            small = true,
            enabled = !board.busy,
        ) {
            board.planning.edit(PlanPage.SCHEDULE, task, plan)
        }
        Action(
            if (roles == null) tr("Assign", "Назначить") else tr("Change roles", "Изменить роли"),
            Look.SOFT,
            small = true,
            enabled = !board.busy,
        ) {
            board.planning.edit(PlanPage.ROLES, task, plan)
        }
        if (plan != null)
            Action(tr("Plan history", "История плана"), Look.QUIET, small = true) { log = !log }
    }
    if (roles != null) {
        if (!remember(roles, settings) { roles.current(settings) })
            Note(assignmentChanged, color = c.warn)
        else if (people.isNotBlank())
            Note(tr("Next run", "Следующий запуск") + " · " + people, color = c.accent)
    }
    if (log && plan != null)
        for (event in plan.events.asReversed()) {
            Note(
                event.time.take(16).replace("T", " ") +
                    " UTC · " +
                    event.action.label() +
                    " " +
                    Secrecy.mask(event.detail)
            )
        }
}

@Composable
private fun Unbound(app: App, plan: TaskPlan, report: DependencyReport) {
    val board = app.tasks
    val archived = plan.id in board.dependencies.archived
    var editing by remember { mutableStateOf(false) }
    val status =
        when {
            archived -> tr("Archived", "В архиве")
            plan.id in report.blocked -> TaskOutcome.BLOCKED.label()
            plan.staffing == null -> tr("Planning", "Планируется")
            !remember(plan.staffing, app.settings) { plan.staffing.current(app.settings) } ->
                tr("Check roles", "Проверьте роли")
            else -> tr("Assigned", "Назначена")
        }
    Card(c.line) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AgentBadge(status, Suit.PILOT.classic, compact = true)
            Column(Modifier.weight(1f)) {
                Label(
                    Secrecy.mask(plan.title),
                    weight = FontWeight.SemiBold,
                    size = 15.sp,
                    lines = 2,
                )
                Note(tr("Plan", "План") + " · " + plan.id.take(8))
            }
            Label(status, color = if (plan.id in report.blocked) c.warn else c.accent)
        }
        if (!archived) {
            Label(Secrecy.mask(plan.goal), lines = 4)
            PlanSummary(app, null, plan)
            DependencyPanel(board, plan.ref, report, editing)
            WrapRow {
                Action(tr("Specification", "ТЗ"), Look.SOFT, small = true, enabled = !board.busy) {
                    board.specs.open(null, plan = plan)
                }
                Action(
                    if (editing) tr("Done", "Готово") else tr("Dependencies", "Зависимости"),
                    small = true,
                ) {
                    editing = !editing
                }
                Action(
                    tr("Link workspace…", "Привязать папку…"),
                    small = true,
                    enabled = board.canStart,
                ) {
                    board.planning.edit(PlanPage.BIND, plan = plan)
                }
                Action(tr("Archive", "В архив"), Look.QUIET, small = true, enabled = !board.busy) {
                    board.planning.archive(plan, true)
                }
            }
        } else
            Action(tr("Restore task", "Восстановить задачу"), small = true, enabled = !board.busy) {
                board.planning.archive(plan, false)
            }
    }
}

@Composable
internal fun PlanList(app: App) {
    val board = app.tasks
    val data = board.dependencies
    val rows = remember(data, board.jobs) { board.planning.rows() }
    if (rows.isEmpty()) {
        EmptyWorkspace()
        return
    }
    val report = board.dependencyReport()
    val last = rows.lastIndex / PAGE_SIZE
    val page = board.planning.page.coerceIn(0, last)
    if (last > 0)
        WrapRow {
            Action(tr("Previous", "Назад"), small = true, enabled = page > 0) {
                board.planning.page = page - 1
            }
            Note((page + 1).toString() + " / " + (last + 1))
            Action(tr("Next", "Дальше"), small = true, enabled = page < last) {
                board.planning.page = page + 1
            }
        }
    for ((id, row) in rows.drop(page * PAGE_SIZE).take(PAGE_SIZE)) key(id) {
        if (row != null) TaskCard(app, row, report)
        else Unbound(app, data.plans.getValue(id), report)
    }
}
