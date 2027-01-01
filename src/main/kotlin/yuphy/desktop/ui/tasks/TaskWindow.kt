// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.application.project.*
import yuphy.desktop.common.tr
import yuphy.desktop.domain.chat.Chat
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.state.PlanPage
import yuphy.desktop.ui.state.SpecTab
import yuphy.desktop.ui.state.TaskBoard
import yuphy.desktop.ui.state.launchLabel
import yuphy.desktop.ui.state.treeDetails
import yuphy.desktop.ui.theme.c
import yuphy.engine.common.Secrecy

@Composable
internal fun TaskWindow(app: App, w: Workspace) {
    app.live()
    val board = app.tasks
    Overlay(board::close) {
        Sheet(Modifier.padding(vertical = 40.dp, horizontal = 18.dp).width(820.dp).silentClick()) {
            PanelHead(tr("Agent Workspace", "Задачи агентов")) {
                if (board.busy)
                    Action(tr("Stop operation", "Прервать"), small = true) { board.cancel() }
                else {
                    if (board.specs.editor == null && board.planning.form == null)
                        Action(tr("Refresh", "Обновить"), Look.QUIET, small = true) {
                            if (board.trials.shown) board.trials.open()
                            else board.show(w, dashboardOpen = board.dashboard.shown)
                        }
                    Action(
                        if (
                            board.specs.editor != null ||
                                board.dashboard.shown ||
                                board.action != null ||
                                board.planning.form != null
                        )
                            tr("Back", "Назад")
                        else tr("Close", "Закрыть"),
                        small = true,
                    ) {
                        board.close()
                    }
                }
            }
            Divider()
            if (board.busy)
                Label(
                    if (board.specs.editor != null)
                        tr("Working on the task…", "Обрабатываю задачу…")
                    else if (board.trials.agent.running)
                        tr("Reviewer is reading the candidate…", "Ревьюер проверяет кандидат…")
                    else tr("Updating tasks…", "Обновляю задачи…"),
                    Modifier.padding(12.dp),
                    color = c.accent,
                )
            board.error?.let { Label(it, Modifier.padding(12.dp), color = c.bad, lines = 5) }
            Column(
                Modifier.fillMaxWidth()
                    .verticalScroll(
                        key(
                            board.planning.form,
                            board.planning.page,
                            board.dashboard.shown,
                            board.dashboard.page,
                            board.action,
                            board.creating,
                            board.review?.task?.id,
                            board.showOverlaps,
                            board.trials.shown,
                            board.trials.result?.id,
                            board.specs.editor?.tab,
                            board.specs.editor?.entry,
                        ) {
                            rememberScrollState()
                        }
                    )
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val owner = board.repository
                if (owner != null) {
                    val review = board.review
                    val editor = board.specs.editor
                    val action = board.action
                    val plan = board.planning.form
                    if (plan != null) PlanEditor(app, plan)
                    else if (action != null) TaskManagement(board, action)
                    else if (editor != null) SpecificationWindow(editor)
                    else if (board.trials.shown) TrialWindow(board)
                    else if (review != null) ReviewTask(app, review)
                    else if (board.creating) CreateTask(board)
                    else if (board.dashboard.shown) Dashboard(app)
                    else {
                        WrapRow {
                            TaskTabs(board)
                            DashboardButton(board)
                            Action(
                                tr("Plan a task", "Запланировать"),
                                Look.MAIN,
                                enabled = !board.busy,
                            ) {
                                board.planning.edit(PlanPage.SCHEDULE)
                            }
                            Action(
                                tr("Task builder", "Конструктор ТЗ"),
                                Look.SOFT,
                                enabled = !board.busy,
                            ) {
                                board.specs.open(null)
                            }
                            if (board.git == yuphy.desktop.application.git.GitReadiness.READY) {
                                Action(
                                    tr("Check compatibility", "Проверить совместимость"),
                                    Look.SOFT,
                                    enabled = board.canStart,
                                ) {
                                    board.trials.open()
                                }
                                Action(
                                    tr("New task", "Новая задача"),
                                    Look.SOFT,
                                    enabled = board.canStart,
                                ) {
                                    board.creating = true
                                    board.error = null
                                }
                            }
                            if (w.scope.taskId != null)
                                Action(
                                    tr("Original project", "Исходный проект"),
                                    enabled = !board.busy,
                                ) {
                                    board.close()
                                    app.openProject(owner)
                                }
                        }
                        Label(
                            tr("On this computer", "На этом компьютере") + "  ·  " + owner,
                            color = c.mute,
                        )
                        BaseStatus(app, board)
                        if (board.showOverlaps) OverlapPanel(board) else PlanList(app)
                    }
                }
            }
        }
    }
}

@Composable
private fun CreateTask(board: TaskBoard) {
    Label(tr("New task", "Новая задача"), weight = FontWeight.SemiBold, size = 16.sp)
    Field(
        board.title,
        { board.title = it.take(120) },
        Modifier.fillMaxWidth(),
        tr("Title", "Название"),
    )
    Field(
        board.goal,
        { board.goal = it },
        Modifier.fillMaxWidth(),
        tr("Goal for the agent", "Цель для агента"),
        lines = 3,
    )
    Label(
        tr(
            "Start from a local branch or commit. Uncommitted changes stay in the original folder.",
            "Начните с локальной ветки или коммита. Незакоммиченные правки останутся в исходной папке.",
        )
    )
    Field(
        board.base,
        { board.base = it },
        Modifier.fillMaxWidth(),
        tr("Base branch or SHA", "Базовая ветка или SHA"),
        code = true,
    )
    Field(
        board.branch,
        { board.branch = it },
        Modifier.fillMaxWidth(),
        tr("New branch · automatic if empty", "Новая ветка · пусто для автоматического имени"),
        code = true,
    )
    Label(
        tr("Planned scope · optional", "Область работы · необязательно"),
        weight = FontWeight.SemiBold,
    )
    Field(
        board.scope,
        { board.scope = it },
        Modifier.fillMaxWidth(),
        "src/booking/\nui/Order.kt",
        lines = 2,
        code = true,
    )
    Note(
        tr(
            "One relative path per line. End folders with /. This only helps detect overlaps.",
            "По одному пути от корня на строку. Для папки добавьте / в конце. Это подсказка для поиска пересечений.",
        )
    )
    Label(
        tr(
            "Choose chat permissions before sending. For bb, approve the specification and open Details. Local MCP reads a page from a commit. Shell commands are not sandboxed.",
            "Перед отправкой выберите права в чате. Для bb утвердите ТЗ и откройте подробности. Локальный MCP читает страницу из коммита. Команды оболочки работают без песочницы.",
        ),
        color = c.mute,
    )
    WrapRow {
        Action(
            tr("Create and open chat", "Создать и открыть чат"),
            Look.MAIN,
            enabled =
                !board.busy &&
                    board.title.isNotBlank() &&
                    board.base.isNotBlank() &&
                    board.goal.isNotBlank(),
        ) {
            board.create()
        }
        Action(tr("Cancel", "Отмена"), enabled = !board.busy) { board.creating = false }
    }
}

@Composable
internal fun TaskCard(app: App, row: TaskRow, report: DependencyReport) {
    app.live()
    val board = app.tasks
    val job = row.task
    val live = board.live(job)
    val chat = live?.chat ?: row.saved
    if (job.id in board.dependencies.archived) {
        Card(c.line) {
            WrapRow {
                Label(
                    tr("Archived", "В архиве") +
                        "  ·  " +
                        Secrecy.mask(board.name(job)) +
                        "  ·  " +
                        job.id.take(8),
                    color = c.mute,
                )
                Action(
                    tr("Restore task", "Восстановить задачу"),
                    small = true,
                    enabled = !board.busy,
                ) {
                    board.archive(job, false)
                }
                TaskMenu(board, job)
            }
        }
        return
    }
    val status = board.progress(row).status
    val outcome = report.outcome(job.id)
    var editing by remember { mutableStateOf(false) }
    var details by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf(false) }
    val tone =
        when (status) {
            TaskStatus.FAILED -> c.bad
            TaskStatus.WAITING -> c.warn
            TaskStatus.STOPPED -> c.mute
            else -> c.accent
        }
    Card(c.line) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Label(
                Secrecy.mask(board.name(job)),
                Modifier.weight(1f),
                weight = FontWeight.SemiBold,
                size = 15.sp,
                lines = 2,
            )
            val blocked =
                job.id in report.blocked &&
                    (status == TaskStatus.READY || status == TaskStatus.DONE)
            val label =
                when {
                    blocked -> TaskOutcome.BLOCKED.label()
                    outcome == TaskOutcome.ARCHIVED || outcome == TaskOutcome.BROKEN ->
                        tr("Unavailable", "Недоступна")
                    job.id in board.dependencies.decisions -> outcome.label()
                    status == TaskStatus.DONE -> TaskOutcome.REVIEW.label()
                    status == TaskStatus.READY -> board.launchLabel(row, app.settings)
                    else -> status.label()
                }
            Label(
                label,
                color =
                    if (blocked) c.warn else if (outcome == TaskOutcome.REJECTED) c.bad else tone,
                weight = FontWeight.SemiBold,
            )
            Spacer(Modifier.width(8.dp))
            TaskMenu(board, job)
        }
        Label(Secrecy.mask(job.goal), lines = if (details) 30 else 2)
        val answer = chat?.messages?.lastOrNull { it.workReply }
        val bound = answer?.bbTask?.takeIf { it.worktree == job.id }
        val model =
            answer?.model?.ifBlank { answer.by }?.takeIf { it.isNotBlank() }
                ?: chat?.model?.takeIf { it.isNotBlank() }
                ?: ""
        val crew = answer?.roster.orEmpty().map { it.name }
        Label(
            (listOf(
                    if (bound == null) tr("Local", "Локально")
                    else tr("bb · local folder", "bb · местная папка"),
                    job.branch,
                    model.ifBlank { tr("Choose model", "Выберите модель") },
                ) + crew)
                .joinToString("  ·  "),
            color = c.mute,
        )
        PlanSummary(app, job, board.dependencies.plans[job.id])
        DevelopmentSummary(board, row)
        DependencyPanel(board, board.planning.ref(job), report, editing)
        OverlapHint(board, job)
        val problem = row.problem ?: answer?.error
        if (problem != null) Label(Secrecy.mask(problem), color = c.bad, lines = 5)
        else if (status == TaskStatus.FAILED)
            Label(
                tr(
                    "A command failed. Check results before accepting.",
                    "Команда не выполнена. Проверьте результаты перед приёмкой.",
                ),
                color = c.bad,
            )
        if (status == TaskStatus.STOPPED)
            Label(
                tr(
                    "Open the chat to review progress. No automatic restart.",
                    "Проверьте результат в чате. Автоматического перезапуска нет.",
                ),
                color = c.mute,
            )
        val enabled = !board.busy && row.problem == null
        WrapRow {
            if (board.development.busy(job))
                Action(tr("Stop run", "Остановить запуск"), small = true) {
                    board.development.stop(job)
                }
            else if (live?.answers?.anyBusy == true)
                Action(tr("Stop", "Остановить"), small = true) { live.answers.stop() }
            Action(
                listOf(tr("Specification", "ТЗ"), board.specs.info[job.id]?.title.orEmpty())
                    .filter { it.isNotBlank() }
                    .joinToString(" · "),
                Look.SOFT,
                enabled = enabled,
                small = true,
            ) {
                board.specs.open(job)
            }
            if (
                board.specs.info[job.id]?.title?.startsWith("v") == true &&
                    row.session == null &&
                    board.development.latest[job] == null
            )
                Action(SpecTab.RUN.label(), Look.SOFT, enabled = enabled, small = true) {
                    board.specs.open(job, SpecTab.RUN)
                }
            if (board.specs.info[job.id]?.title?.startsWith("v") == true)
                Action(SpecTab.CHECKS.label(), small = true, enabled = enabled) {
                    board.specs.open(job, SpecTab.CHECKS)
                }
            Action(tr("Chat", "Чат"), Look.SOFT, enabled = enabled, small = true) {
                board.open(job)
            }
            Action(tr("Agent Studio", "Студия агентов"), enabled = enabled, small = true) {
                board.open(job, true)
            }
            Action(tr("Review", "Сравнить"), enabled = enabled, small = true) { board.inspect(job) }
            val pulls =
                (row.pulls.map { "#" + it.revision.number + " · " + it.state.label() } +
                        row.manual.map {
                            "#" +
                                it.number +
                                " · " +
                                tr("manual", "вручную") +
                                it.state?.let { state -> " · " + state.label() }.orEmpty()
                        })
                    .joinToString()
            Action(
                if (pulls.isBlank()) "Pull Requests" else pulls,
                enabled = enabled,
                small = true,
            ) {
                board.close()
                app.workspace?.showPulls(job)
            }
            Action(tr("Results", "Результаты"), small = true) { results = !results }
            Action(
                if (editing) tr("Done", "Готово") else tr("Dependencies", "Зависимости"),
                if (editing) Look.SOFT else Look.OUTLINE,
                small = true,
                enabled = !board.busy,
            ) {
                editing = !editing
            }
            Action(tr("Details", "Подробности"), Look.QUIET, small = true) { details = !details }
        }
        if (results) CommandResults(chat)
        if (details) {
            job.planned?.let {
                Label(tr("Planned", "В плане") + "  ·  " + it.joinToString("  ·  "), color = c.mute)
            }
            Label(board.treeDetails(row), color = c.mute)
            if (bound != null) BbRunStatus(app, job, bound)
            if (bound?.open != true && row.problem == null && live?.answers?.busy != true)
                BbFolderPanel(app, job)
        }
    }
}

@Composable
internal fun CommandResults(chat: Chat?) {
    val steps = chat?.messages.orEmpty().flatMap { it.parts }.filter { it.command }
    if (steps.isEmpty())
        Label(tr("No command results yet", "Результатов команд пока нет"), color = c.mute)
    for (step in steps.asReversed()) {
        val result =
            when {
                step.timedOut -> tr("Timed out", "Таймаут")
                step.exitCode != null -> tr("Exit code", "Код выхода") + " " + step.exitCode
                else -> tr("No exit code", "Нет кода выхода")
            }
        Label(
            result + "  ·  " + Secrecy.mask(step.target.ifBlank { step.label }),
            color = if (step.failedCommand()) c.bad else c.ink,
        )
        if (step.detail.isNotBlank()) Label(Secrecy.mask(step.detail), color = c.mute, lines = 8)
    }
}
