// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.application.project.*
import yuphy.desktop.common.tr
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.TaskBoard
import yuphy.desktop.ui.theme.c
import yuphy.desktop.ui.theme.mono
import yuphy.engine.common.Secrecy

internal fun TrialState.label() =
    when (this) {
        TrialState.READY -> tr("No Git conflicts", "Нет конфликтов Git")
        TrialState.CONFLICT -> tr("Files conflict", "Файлы конфликтуют")
        TrialState.ACCEPTED -> tr("Accepted locally", "Принято локально")
        TrialState.RETURNED -> tr("Returned for changes", "Возвращено на доработку")
        TrialState.INTERRUPTED,
        TrialState.BUILDING -> tr("Trial interrupted", "Проверка прервана")
        TrialState.STALE -> tr("Trial out of date", "Проверка устарела")
        TrialState.FAILED -> tr("Trial failed", "Проверка не удалась")
    }

internal fun TaskBoard.nextAction(run: TrialResult, state: TrialState): String {
    val gate = trials.gate
    return when {
        trials.checking(run) -> tr("Checking task results…", "Сверяем результаты задач…")
        state == TrialState.ACCEPTED -> tr("Changes accepted locally", "Изменения приняты локально")
        state == TrialState.CONFLICT ->
            tr("Choose a task to resolve the conflict", "Выберите задачу для разбора конфликта")
        state == TrialState.RETURNED ->
            tr("Waiting for a revised result", "Ждём исправленный результат")
        state != TrialState.READY ->
            tr(
                "Check the tasks and rebuild the candidate",
                "Проверьте задачи и соберите кандидат заново",
            )
        gate.progress != null -> tr("Running required checks", "Идут обязательные проверки")
        trials.agent.running -> tr("Waiting for the reviewer", "Ждём ревьюера")
        !gate.permitted -> tr("Command access is required", "Нужен доступ к запуску команд")
        gate.changed ->
            tr(
                "Checks changed. Rebuild the candidate.",
                "Проверки изменились. Соберите кандидат заново.",
            )
        run.checks == null -> tr("Run the required checks", "Запустите обязательные проверки")
        !run.checks.passed ->
            tr(
                "Check the failed or unfinished commands",
                "Проверьте ошибки и незавершённые команды",
            )
        !gate.ready -> tr("Repeat the checks to continue", "Для продолжения повторите проверки")
        trials.acceptance.blocker != null ->
            tr("Check the destination first", "Проверьте целевую папку")
        gate.reviewed -> tr("Ready for your confirmation", "Можно подтвердить приёмку")
        trials.agent.report?.notes?.isNotEmpty() == true ->
            tr("Review the suggested changes", "Проверьте замечания агента")
        else -> tr("Review the changes and test results", "Проверьте изменения и результаты тестов")
    }
}

@Composable
private fun Signal(title: String, text: String, color: Color) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(7.dp).background(color, round(4)))
        Note(title, Modifier.width(135.dp))
        Label(text, Modifier.weight(1f), color = color, weight = FontWeight.SemiBold)
    }
}

@Composable
private fun Sources(
    board: TaskBoard,
    run: TrialResult,
    state: TrialState,
    report: DependencyReport,
) {
    for ((i, source) in run.plan.sources.withIndex()) {
        val row = board.jobs.firstOrNull { it.task.id == source.id }
        val conflict = state == TrialState.CONFLICT && i == run.steps.size
        val dependencies = report.links[source.id].orEmpty()
        val detail =
            when {
                row == null -> TaskOutcome.BROKEN.label()
                board.live(row.task)?.inUse == true -> tr("Folder in use", "Папка занята")
                state == TrialState.CONFLICT && i > run.steps.size ->
                    tr("Not checked", "Не проверено")
                else -> report.outcome(source.id).label()
            }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.size(26.dp).background(c.raise, round(7)),
                contentAlignment = Alignment.Center,
            ) {
                Label(
                    (i + 1).toString(),
                    color = if (conflict) c.bad else c.accent,
                    weight = FontWeight.Bold,
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Label(
                    Secrecy.mask((row?.task?.title ?: source.id) + "   ·   " + source.branch),
                    weight = FontWeight.SemiBold,
                )
                val status = row?.let { board.progress(it).status }
                val agent =
                    if (status == TaskStatus.READY) tr("No agent run", "Агент не запускался")
                    else status?.label()
                val deps =
                    if (dependencies.isEmpty()) tr("Independent", "Нет зависимостей")
                    else
                        dependencies.joinToString("   ·   ") {
                            Secrecy.mask(it.title) + " → " + report.outcome(it.predecessor).label()
                        }
                Note(listOfNotNull(agent, detail, deps).joinToString("   ·   "))
            }
            if (
                row != null &&
                    source in run.participants() &&
                    state in listOf(TrialState.CONFLICT, TrialState.READY, TrialState.RETURNED)
            )
                Action(
                    tr("Draft question", "Уточнить"),
                    Look.SOFT,
                    small = true,
                    enabled =
                        board.trials.acceptance.available &&
                            board.live(row.task)?.inUse != true &&
                            report.outcome(source.id) == TaskOutcome.ACCEPTED,
                ) {
                    board.trials.acceptance.draft(row.task)
                }
        }
    }
}

@Composable
private fun Signals(board: TaskBoard, run: TrialResult, state: TrialState) {
    val trial = board.trials
    val gate = trial.gate
    val scan = board.overlaps.report
    val ids = run.plan.sources.map { it.id }.toSet()
    val pairs = scan?.pairs.orEmpty().filter { it.first.id in ids && it.second.id in ids }
    val actual = pairs.flatMap { it.actual }.distinct()
    val plans = pairs.flatMap { it.planned }.distinct()
    val unknown =
        scan == null || !scan.paths.filterValues { it != null }.keys.map { it.id }.containsAll(ids)
    val paths =
        listOfNotNull(
            if (actual.isNotEmpty())
                tr("Changed by several tasks", "Изменены в нескольких задачах") +
                    " · " +
                    Secrecy.mask(actual.take(3).joinToString(", "))
            else null,
            if (plans.isNotEmpty())
                tr("Planned", "В планах") + " · " + Secrecy.mask(plans.take(3).joinToString(", "))
            else null,
            if (unknown) tr("Incomplete data", "Данные неполные") else null,
        )
    Signal(
        tr("Common paths", "Общие пути"),
        paths.joinToString("  /  ").ifEmpty { tr("None detected", "Совпадений не найдено") },
        if (paths.isEmpty()) c.ink else c.warn,
    )
    val clean = state in listOf(TrialState.READY, TrialState.ACCEPTED, TrialState.RETURNED)
    Signal(
        tr("Combining changes", "Объединение"),
        if (clean) TrialState.READY.label() else state.label(),
        if (clean) c.accent else c.bad,
    )
    val checks = gate.progress ?: run.checks
    val active = (gate.ready && state == TrialState.READY) || state == TrialState.ACCEPTED
    val tests =
        when {
            checks == null -> tr("Not run", "Не запускались")
            gate.progress != null -> tr("Running", "Выполняются")
            !checks.passed -> tr("Incomplete or failed", "Ошибка или неполный результат")
            active -> tr("Passed", "Прошли")
            else -> tr("Previous run passed", "Прошлый запуск успешен")
        }
    Signal(
        tr("Required checks", "Проверки"),
        tests +
            (checks?.let {
                "   ·   " + it.commands.count { cmd -> cmd.passed } + " / " + it.commands.size
            } ?: ""),
        when {
            active -> c.accent
            checks != null && !checks.passed && gate.progress == null -> c.bad
            else -> c.mute
        },
    )
    val review = trial.agent.report
    val suggestions =
        when {
            trial.agent.running -> tr("Reading changes", "Проверяет изменения")
            trial.agent.failed || review?.state == ReviewState.FAILED ->
                tr("Review not performed", "Ревью не выполнено")
            review == null -> tr("Not requested", "Не запрашивали")
            state == TrialState.STALE ||
                review.state == ReviewState.STALE ||
                !review.matches(run) ||
                gate.progress != null -> tr("Out of date", "Устарело")
            review.notes.isEmpty() ->
                tr("No suggestions on shared lines", "По переданным строкам замечаний нет")
            else ->
                tr("Suggestions to verify", "Проверьте замечания") + "   ·   " + review.notes.size
        }
    Signal(
        tr("Agent review", "Ревью агента"),
        suggestions,
        if (
            review?.notes?.isNotEmpty() == true ||
                trial.agent.failed ||
                review?.state == ReviewState.FAILED
        )
            c.warn
        else c.mute,
    )
    val human =
        when {
            state in listOf(TrialState.ACCEPTED, TrialState.RETURNED) -> state.label()
            gate.reviewed && active ->
                tr("Reviewed, awaiting confirmation", "Проверено, ждёт подтверждения")
            else -> tr("Pending", "Не принято")
        }
    Signal(
        tr("Your decision", "Ваше решение"),
        human,
        if (state == TrialState.ACCEPTED) c.accent else c.ink,
    )
}

@Composable
internal fun AcceptanceWindow(
    board: TaskBoard,
    run: TrialResult,
    state: TrialState,
    report: DependencyReport,
) {
    val panel = board.trials
    val decision = panel.acceptance
    val accent =
        when (state) {
            TrialState.ACCEPTED -> c.accent
            TrialState.READY ->
                if (panel.gate.ready && panel.gate.reviewed && decision.blocker == null) c.accent
                else c.ink
            TrialState.CONFLICT,
            TrialState.FAILED -> c.bad
            else -> c.warn
        }
    Card(if (accent == c.ink) c.line else accent) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Label(
                board.nextAction(run, state),
                Modifier.weight(1f),
                color = accent,
                weight = FontWeight.Bold,
                size = 16.sp,
            )
            Label(
                "→  " + Secrecy.mask(run.plan.target.branch),
                color = c.accent,
                weight = FontWeight.SemiBold,
            )
        }
        Sources(board, run, state, report)
        Divider()
        Signals(board, run, state)
        if (state == TrialState.CONFLICT) {
            val branches = run.participants().map { it.branch }
            val before = listOf(run.plan.target.branch) + branches.dropLast(1)
            Label(
                Secrecy.mask(before.joinToString(" + ") + "  ↔  " + branches.last()),
                color = c.bad,
            )
            Label(
                tr("Conflicting files", "Конфликтующие файлы") + "  ·  " + run.paths.size,
                weight = FontWeight.Bold,
            )
            run.paths.forEach { Note(Secrecy.mask(it), color = c.bad) }
            Note(
                tr(
                    "Draft a question in one task. Review and send it yourself. No files were changed.",
                    "Подготовьте уточнение в одной задаче. Проверьте и отправьте его сами. Файлы не изменены.",
                )
            )
        }
        if (state in listOf(TrialState.CONFLICT, TrialState.RETURNED, TrialState.STALE))
            Note(
                tr(
                    "After corrections, review each changed task, build a new candidate and run all checks again.",
                    "После исправлений проверьте изменённые задачи, соберите новый кандидат и повторите все проверки.",
                ),
                color = c.warn,
            )
        if (state == TrialState.READY) decision.blocker?.let { Note(it, color = c.warn) }
        if (decision.returning) {
            Note(
                tr(
                    "Keep the files and invalidate this candidate for acceptance? No message will be sent.",
                    "Оставить файлы и запретить приёмку этого кандидата? Сообщение не отправится.",
                ),
                color = c.warn,
            )
            WrapRow {
                Action(
                    tr("Confirm return", "Подтвердить возврат"),
                    enabled =
                        !board.busy && !panel.checking(run, report) && state == TrialState.READY,
                ) {
                    decision.confirmReturn()
                }
                Action(tr("Cancel", "Отмена")) { decision.cancel() }
            }
        } else {
            var details by remember(run.id) { mutableStateOf(false) }
            WrapRow {
                Action(
                    if (details) tr("Hide details", "Скрыть детали")
                    else tr("Files and commits", "Файлы и коммиты"),
                    small = true,
                ) {
                    details = !details
                }
                if (state == TrialState.READY) {
                    Action(
                        if (decision.diff == null) tr("View diff", "Показать diff")
                        else tr("Hide diff", "Скрыть diff"),
                        small = true,
                        enabled = decision.available,
                    ) {
                        decision.toggleDiff()
                    }
                    Action(
                        tr("Return for changes…", "Вернуть на доработку…"),
                        Look.QUIET,
                        small = true,
                        enabled = decision.available,
                    ) {
                        decision.askToReturn()
                    }
                }
            }
            if (details)
                SelectionContainer {
                    Column {
                        Note(run.created)
                        Note(
                            Secrecy.mask(run.plan.target.branch) + "   ·   " + run.plan.target.head
                        )
                        for (source in run.plan.sources) Note(
                            Secrecy.mask(source.branch) + "   ·   " + source.head
                        )
                        if (run.folder != null) {
                            run.steps.lastOrNull()?.let {
                                Note(tr("Commit", "Коммит") + "   ·   " + it.commit)
                                Note(tr("Tree", "Дерево") + "   ·   " + it.tree)
                            }
                            Note(Secrecy.mask(run.folder))
                            run.paths.forEach { Note(Secrecy.mask(it)) }
                        }
                    }
                }
            if (state == TrialState.READY)
                decision.diff?.let { evidence ->
                    if (evidence.withheld > 0)
                        Note(
                            tr(
                                "Files omitted for privacy, format or size",
                                "Исключено файлов из-за приватности, формата или размера",
                            ) + " · " + evidence.withheld,
                            color = c.warn,
                        )
                    SelectionContainer {
                        Label(
                            evidence.diff,
                            Modifier.heightIn(max = 264.dp).verticalScroll(rememberScrollState()),
                            style = mono(c.ink, 12.sp),
                        )
                    }
                }
        }
    }
}
