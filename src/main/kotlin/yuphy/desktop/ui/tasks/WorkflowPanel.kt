// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.application.project.*
import yuphy.desktop.common.tr
import yuphy.desktop.domain.spec.*
import yuphy.desktop.ui.agents.*
import yuphy.desktop.ui.chat.accessName
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.*
import yuphy.desktop.ui.theme.c
import yuphy.engine.common.Secrecy

private val title
    get() = tr("Workflow", "Процесс")

@Composable
internal fun FlowButton(board: TaskBoard) {
    val current = board.workflows.desk?.run
    val progress = if (current == null || current.closed) "" else " · " + current.progress()
    Action(title + progress, Look.SOFT, enabled = !board.busy) { board.workflows.open() }
}

private fun FlowRun.progress() =
    graph.steps.count { last(it.id)?.phase == FlowPhase.COMPLETED }.toString() +
        " / " +
        graph.steps.size

@Composable
internal fun WorkflowPanel(app: App) {
    app.live()
    val desk = app.tasks.workflows.desk ?: return
    val preview = desk.preview
    val run = desk.run?.takeUnless { desk.composing }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AgentBadge(title, Suit.PILOT.classic, compact = true)
        Column(Modifier.weight(1f)) {
            Label(
                when {
                    preview != null -> tr("Check before starting", "Проверка перед запуском")
                    run != null -> title + " · " + run.progress()
                    else -> tr("New workflow", "Новый процесс")
                },
                size = 16.sp,
                weight = FontWeight.SemiBold,
            )
            PathLabel(Secrecy.mask(desk.owner.toString()))
        }
        if (desk.busy) Note(tr("Checking…", "Проверяю…"))
    }
    desk.problem?.let { Label(it, color = c.bad) }
    if (!desk.loaded) return
    when {
        preview != null -> {
            val graph = preview.graph
            Note(
                tr(
                    "Local worktrees · parallel slots / launches / token limit",
                    "Локальные рабочие папки · одновременно / запусков / лимит токенов",
                ) +
                    " · ${graph.parallel} / ${graph.launches} / " +
                    (graph.tokens.takeIf { it > 0 }?.toString() ?: "—")
            )
            Note(
                tr(
                    "Start saves the plan. Confirm each worker or command separately. Nothing is published.",
                    "Запуск сохранит план. Исполнителя и команду подтверждайте отдельно. Публикации нет.",
                )
            )
            for (step in graph.steps) StepCard(app, desk, step, null, preview)
            WrapRow {
                Action(tr("Start workflow", "Запустить процесс"), Look.MAIN, enabled = !desk.busy) {
                    desk.start(preview)
                }
                Action(tr("Edit plan", "Изменить план"), enabled = !desk.busy) { desk.edit() }
            }
        }
        run == null -> key(desk.owner) { FlowBuilder(desk) }
        else -> {
            key(run.id) { FlowControls(desk, run) }
            for (step in run.graph.steps) key(run.id, step.id) {
                StepCard(app, desk, step, run, desk.view)
            }
            History(run)
        }
    }
}

@Composable
private fun FlowControls(desk: FlowDesk, run: FlowRun) {
    val ready = !desk.busy
    var closing by remember { mutableStateOf(false) }
    Note(
        tr("Active ", "В работе ") +
            "${run.active.size}/${run.graph.parallel}  · " +
            tr("Launches ", "Запусков ") +
            "${run.launches}/${run.graph.launches}  · " +
            tr("Tokens ", "Токены ") +
            (run.tokens?.toString() ?: "?") +
            if (run.graph.tokens > 0) "/${run.graph.tokens}" else ""
    )
    if (run.closed) {
        Label(FlowReason.FINISH.label() + " · " + run.events.last().phase.label(), color = c.accent)
        Action(tr("New run from plan", "Новый запуск по плану"), enabled = ready) { desk.reset() }
        return
    }
    val done = run.graph.steps.all { run.last(it.id)?.phase == FlowPhase.COMPLETED }
    WrapRow {
        if (done)
            Action(tr("Verify and finish", "Сверить и завершить"), Look.MAIN, enabled = ready) {
                desk.control(FlowReason.FINISH)
            }
        if (!done)
            Action(
                if (run.paused) tr("Resume", "Продолжить") else tr("Pause", "Приостановить"),
                Look.SOFT,
                enabled = ready,
            ) {
                desk.control(if (run.paused) FlowReason.RESUME else FlowReason.PAUSE)
            }
        Action(
            if (closing) tr("Keep open", "Оставить") else tr("Cancel workflow", "Отменить процесс"),
            small = true,
            enabled = ready,
        ) {
            closing = !closing
        }
    }
    if (run.paused)
        Note(
            tr(
                "New steps are paused. An active command may finish.",
                "Новые шаги на паузе. Начатая команда может завершиться.",
            ),
            color = c.warn,
        )
    if (closing) {
        Note(
            tr(
                "Stop active steps? Completed actions will not be undone.",
                "Остановить активные шаги? Выполненные действия сохранятся.",
            ),
            color = c.warn,
        )
        Action(tr("Stop and close", "Остановить и закрыть"), enabled = ready) {
            desk.control(FlowReason.STOPPED)
        }
    }
}

@Composable
private fun StepCard(app: App, desk: FlowDesk, step: FlowStep, run: FlowRun?, view: FlowPreview?) {
    val board = desk.board
    val state = run?.state(step.id)
    val phase = state?.first
    val color =
        when (phase) {
            FlowPhase.UNKNOWN,
            FlowPhase.FAILED -> c.bad
            FlowPhase.BLOCKED,
            FlowPhase.WAITING -> c.warn
            FlowPhase.CANCELLED,
            FlowPhase.PENDING -> c.mute
            else -> c.accent
        }
    val suit =
        when (step.kind) {
            StepKind.AGENT -> Suit.BUILDER
            StepKind.DECISION -> Suit.PILOT
            StepKind.REVIEW,
            StepKind.CRITERION -> Suit.INSPECTOR
            else -> Suit.SCOUT
        }
    Card(if (phase == FlowPhase.RUNNING) c.accent else c.line) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AgentBadge(step.kind.label(), suit.classic, compact = true)
            Column(Modifier.weight(1f)) {
                Label(
                    "${step.id} · " +
                        step.kind.label() +
                        if (step.pull > 0) " #${step.pull}" else "",
                    weight = FontWeight.SemiBold,
                )
                if (step.after.isNotEmpty())
                    Note(tr("After ", "После ") + step.after.joinToString())
            }
            if (phase != null) Label(phase.label(), color = color, weight = FontWeight.SemiBold)
        }
        for (id in step.tasks) {
            val job = board.jobs.find { it.task.id == id }?.task
            val pin = (run?.graph ?: view?.graph)?.pins?.find { it.task == id }
            Label(
                (job?.let(board::name) ?: id.take(8)) +
                    " · " +
                    (job?.branch ?: "—") +
                    " · " +
                    (run?.head(id) ?: pin?.head).orEmpty().take(9)
            )
            val item = view?.snapshot?.tasks?.get(id) ?: continue
            if (run == null || step.kind.effect) {
                PathLabel(Secrecy.mask(item.task.path))
                Note(
                    tr("Local · Spec v", "Локально · ТЗ v") +
                        item.version.number +
                        " · " +
                        accessName(item.access)
                )
            }
            if (step.kind == StepKind.AGENT) {
                val options = item.options
                Label(view.labels[id].orEmpty(), color = c.accent)
                Note(
                    if (options.review)
                        tr("Automatic review enabled", "Автоматическое ревью включено")
                    else tr("No automatic review", "Без автоматического ревью")
                )
                Note(
                    tr("Corrections / tokens / cost limit", "Доработки / токены / лимит расходов") +
                        " · " +
                        (if (options.returnWork) options.rounds else 0) +
                        " / " +
                        (options.tokens.takeIf { it > 0 } ?: "—") +
                        " / " +
                        (options.budget.takeIf { it > 0 } ?: "—")
                )
                Note(
                    tr(
                        "Sends the approved task to the selected worker. Changes and commands follow its access.",
                        "Утверждённое ТЗ получит выбранный исполнитель. Изменения и команды зависят от его прав.",
                    )
                )
            }
            if (step.kind.criterion) {
                val criterion = item.findCriterion(step)
                if (criterion == null) {
                    Label(
                        step.criterion +
                            " · " +
                            tr("Criterion removed from the spec.", "Критерий удалён из ТЗ."),
                        color = c.warn,
                    )
                    continue
                }
                Label(step.criterion + " · " + Secrecy.mask(criterion.expected), lines = 4)
                if (step.kind == StepKind.COMMAND) {
                    Label(Secrecy.mask(criterion.command))
                    Note(
                        tr(
                            "120 s · Runs with your system permissions. No extra sandbox.",
                            "120 с · Системные права пользователя. Отдельной песочницы нет.",
                        ),
                        color = c.warn,
                    )
                }
            }
        }
        if (step.kind.remote)
            Note(
                tr(
                    "Uses the PR Center snapshot. Refresh it before deciding.",
                    "Данные из Pull Requests. Перед решением обновите их там.",
                )
            )
        if (step.kind == StepKind.INTEGRATION) {
            val trial = view?.snapshot?.trial
            Note(
                if (trial?.candidate != null && trial.plan.sources.map { it.id } == step.tasks)
                    "${trial.plan.target.branch} · ${trial.candidate?.commit?.take(12)}"
                else
                    tr(
                        "Build and test these tasks in this order in Compatibility.",
                        "В проверке совместимости соберите и проверьте задачи в этом порядке.",
                    )
            )
        }
        if (run != null && state != null) {
            val reason = state.second.label()
            if (reason.isNotBlank()) Note(reason, color = color)
            run.last(step.id)?.exit?.let { Note("exit $it") }
            if (!run.closed) StepActions(app, desk, run, step, state.first)
        }
    }
}

@Composable
private fun StepActions(app: App, desk: FlowDesk, run: FlowRun, step: FlowStep, phase: FlowPhase) {
    val enabled = !desk.busy && !desk.board.busy
    val task = desk.board.jobs.find { it.task.id == step.task }?.task
    val available = enabled && desk.problem == null && desk.view != null && !run.paused
    val ready = phase in listOf(FlowPhase.READY, FlowPhase.WAITING)
    val previous = run.last(step.id)
    WrapRow {
        if (ready) {
            val title =
                when (step.kind) {
                    StepKind.AGENT -> tr("Send to worker", "Передать исполнителю")
                    StepKind.COMMAND -> tr("Confirm and run", "Подтвердить команду")
                    StepKind.DECISION -> tr("Approve step", "Подтвердить шаг")
                    else -> tr("Read result", "Сверить результат")
                }
            Action(title, Look.SOFT, small = true, enabled = available) { desk.change(step) }
            if (step.kind == StepKind.DECISION)
                Action(tr("Decline", "Отклонить"), small = true, enabled = available) {
                    desk.change(step, agree = false)
                }
        }
        if (
            phase == FlowPhase.FAILED &&
                (!step.kind.effect || step.kind == StepKind.COMMAND && previous?.exit != null)
        )
            Action(tr("Prepare retry", "Подготовить повтор"), small = true, enabled = available) {
                desk.change(step, retry = true)
            }
        if (step.kind == StepKind.INTEGRATION)
            Action(tr("Compatibility", "Совместимость"), small = true, enabled = enabled) {
                desk.board.trials.open()
            }
        else if (task != null && step.kind.remote)
            Action("Pull Requests", small = true, enabled = enabled) {
                desk.board.workflows.shown = false
                desk.board.dashboard.close()
                desk.board.close()
                app.workspace?.showPulls(task)
            }
        else if (task != null)
            Action(tr("Open spec", "Открыть ТЗ"), small = true, enabled = enabled) {
                desk.board.specs.open(
                    task,
                    if (step.kind == StepKind.AGENT) SpecTab.RUN else SpecTab.CHECKS,
                )
            }
        if (phase !in listOf(FlowPhase.CANCELLED, FlowPhase.COMPLETED, FlowPhase.UNKNOWN))
            Action(tr("Cancel step", "Отменить шаг"), Look.QUIET, small = true, enabled = enabled) {
                desk.control(FlowReason.STOPPED, step)
            }
    }
}

@Composable
private fun History(run: FlowRun) {
    var show by remember(run.id) { mutableStateOf(false) }
    Action(tr("History", "История") + " · " + run.events.size, Look.QUIET, small = true) {
        show = !show
    }
    if (show) {
        Note(run.started + " · " + run.id)
        for (event in run.events.takeLast(40).reversed()) Note(
            event.time.take(19) +
                " UTC · " +
                event.step +
                " · " +
                event.phase.label() +
                " · " +
                event.reason.label()
        )
    }
}
