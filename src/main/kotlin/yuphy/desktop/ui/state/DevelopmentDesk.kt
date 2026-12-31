// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.state

import androidx.compose.runtime.*
import java.time.Instant
import yuphy.desktop.application.chat.ApprovedRequest
import yuphy.desktop.application.chat.chatProblem
import yuphy.desktop.application.chat.taskProblem
import yuphy.desktop.application.chat.teamIssue
import yuphy.desktop.application.git.*
import yuphy.desktop.application.project.*
import yuphy.desktop.application.spec.*
import yuphy.desktop.common.tr
import yuphy.desktop.domain.chat.*
import yuphy.desktop.domain.spec.*
import yuphy.engine.api.Access
import yuphy.engine.common.Cancel
import yuphy.engine.common.Secrecy

internal class DevelopmentDesk(val app: App) {
    private val active = mutableStateMapOf<WorkTask, DevelopmentRun>()
    val latest = mutableStateMapOf<WorkTask, Development>()

    fun busy(task: WorkTask) = task in active

    fun stop(task: WorkTask) = active[task]?.stop()

    fun disable(task: WorkTask) = active[task]?.disable()

    fun stopping(task: WorkTask) = active[task]?.disabled == true

    fun close() = active.values.toList().forEach { it.stop() }

    fun launch(
        version: Revision,
        options: Automation,
        assignment: Assignment,
        reviewOnly: Boolean = false,
    ) {
        val task = version.task
        val board = app.tasks
        if (busy(task) || board.busy || task.origin != board.repository) return
        val settings = app.settings
        val plan = board.dependencies.plans[task.id]
        if (options.needsWorker(reviewOnly) && assignment.team != "alone") {
            settings.teamIssue(assignment.team.removePrefix("team-"), approved = true)?.let {
                board.error = it.message
                return
            }
        }
        val choices = settings.reviewersForTrial()
        val worker =
            choices.firstOrNull {
                it.team == null && it.connection.id + "/" + it.model == assignment.worker
            }
        val reviewer = choices.firstOrNull { it.key == assignment.reviewer }
        val outline = version.outline
        if (
            !options.valid ||
                !assignment.access.mayEdit() ||
                worker == null ||
                options.needsWorker(reviewOnly) && !worker.accepts(assignment.workerEffort) ||
                options.review && reviewer?.accepts(assignment.reviewerEffort) != true ||
                reviewOnly && !options.review ||
                outline.worker !in listOf("", assignment.worker) ||
                outline.team !in listOf("", assignment.team) ||
                options.review && outline.reviewer !in listOf("", assignment.reviewer)
        ) {
            board.error =
                tr(
                    "Check the assigned models and limits.",
                    "Проверьте назначенные модели и лимиты.",
                )
            return
        }
        board.work({ trees ->
            trees.verify(task)
            assignment.requireCurrent(app, version, plan, options, reviewOnly)
            check(SpecStore(app.services, task.origin).current(task) == version) { changedSpec }
            app.services.projects.open(task.dir) to TaskCatalog(app.services).history(task)
        }) { (project, history) ->
            runCatching {
                    val w = app.workspaceOf(project, task, history)
                    val chat = checkNotNull(w.chat)
                    val choice = w.selection
                    check(chat.id == task.id && !chat.archived) {
                        tr("Reopen the active task chat.", "Откройте действующий чат задачи.")
                    }
                    check(!w.inUse) {
                        tr(
                            "Finish work in this task and save open files.",
                            "Завершите работу в этой задаче и сохраните открытые файлы.",
                        )
                    }
                    check(
                        assignment.access ==
                            (Access.of(chat.access) ?: app.settings.config().access())
                    ) {
                        tr(
                            "Access changed. Check this task’s chat.",
                            "Доступ изменился. Проверьте чат задачи.",
                        )
                    }
                    check(w.answers.queue.isEmpty() && w.answers.editing == null) {
                        tr(
                            "Finish editing or clear the chat queue first.",
                            "Завершите редактирование сообщения или разберите очередь чата.",
                        )
                    }
                    check(
                        assignment.team == "alone" ||
                            choice.teams.any { "team-" + it.id == assignment.team }
                    ) {
                        tr(
                            "Select an available team in Skills.",
                            "Выберите доступную команду в навыках.",
                        )
                    }
                    val model = choice.assignedModel(assignment.worker)
                    check(
                        model != null &&
                            worker in app.settings.reviewersForTrial() &&
                            app.settings.connections() == settings.connections() &&
                            app.settings.teams() == settings.teams()
                    ) {
                        tr(
                            "Model or team changed. Check the assignment.",
                            "Модель или команда изменилась. Проверьте назначение.",
                        )
                    }
                    w.scope.chatProblem(chat)?.let { error(it) }
                    if (options.needsWorker(reviewOnly)) {
                        choice.use(model)
                        if (worker.connection.codex) choice.choose(effort = assignment.workerEffort)
                        if (assignment.team == "alone") choice.workAlone(true)
                        else choice.useTeam(assignment.team.removePrefix("team-"))
                        w.scope.taskProblem(chat, approved = true)?.let { error(it) }
                    }
                    val run =
                        DevelopmentRun(
                            this,
                            w,
                            version,
                            options,
                            assignment,
                            reviewer,
                            plan?.assignmentStamp,
                        )
                    active[task] = run
                    w.developing = true
                    run.start(reviewOnly)
                }
                .onFailure { board.error = Secrecy.mask(it.message ?: finishFirst) }
        }
    }

    fun finish(task: WorkTask) {
        active.remove(task)
        app.tasks.live(task)?.developing = false
        val editor = app.tasks.specs.editor
        if (editor?.task == task && !app.tasks.busy) editor.reload()
    }
}

private class DevelopmentRun(
    private val desk: DevelopmentDesk,
    private val w: Workspace,
    private val version: Revision,
    private val options: Automation,
    private val assignment: Assignment,
    private val reviewer: Reviewer?,
    private val planStamp: String?,
) {
    private val app = desk.app
    private val task = version.task
    private val chat = checkNotNull(w.chat)
    private val target = w.selection.target(chat)
    private val effort = chat.effort
    private val settings = app.settings
    private var response = chat.messages.lastOrNull()
    private val cancel = Cancel()
    private var saved: Development? = null
    private var journal =
        Development(
            version.key,
            options,
            assignment =
                RunAssignment(
                    assignment.worker,
                    assignment.team,
                    assignment.reviewer,
                    assignment.access.id(),
                    assignment.workerEffort,
                    assignment.reviewerEffort,
                    planStamp,
                ),
        )
    private var head = ""
    private var round = 0
    private var workerActive = false
    var disabled by mutableStateOf(false)
        private set

    fun disable() {
        disabled = true
        journal =
            journal.copy(
                options = options.copy(review = false, returnWork = false, repeatReview = false)
            )
        if (!workerActive) cancel.cancel()
    }

    fun stop() {
        disabled = true
        cancel.cancel()
        if (workerActive) w.answers.stop(chat)
    }

    private fun fresh(): Boolean =
        !cancel.isCancelled &&
            w === app.tasks.live(task) &&
            chat === w.chat &&
            !chat.archived &&
            chat.messages.lastOrNull() === response &&
            !w.answers.anyBusy &&
            w.answers.queue.isEmpty() &&
            w.answers.editing == null &&
            !w.selection.fullOnce &&
            w.selection.target(chat) == target &&
            chat.effort == effort &&
            app.settings.connections() == settings.connections() &&
            app.settings.teams() == settings.teams() &&
            (Access.of(chat.access) ?: app.settings.config().access()) == assignment.access

    private fun changedRun() {
        finish(
            Stage.DECISION,
            tr(
                "The chat, assignment or access changed. Check this task before continuing.",
                "Чат, назначение или доступ изменились. Проверьте эту задачу перед продолжением.",
            ),
        )
    }

    private fun event(
        stage: Stage,
        note: String = "",
        model: String = "",
        tokens: Long? = null,
        result: String = "",
    ) {
        val item = Turn(stage, round, head, Instant.now().toString(), model, tokens, note, result)
        journal = journal.copy(turns = journal.turns + item)
        desk.latest[task] = journal
    }

    private fun <T> background(work: () -> T, done: (T) -> Unit) {
        app.background {
            val result = runCatching(work)
            app.ui {
                runCatching { done(result.getOrThrow()) }
                    .onFailure {
                        if (cancel.isCancelled) finish(Stage.STOPPED)
                        else finish(Stage.ERROR, Secrecy.mask(it.message ?: changedSpec))
                    }
            }
        }
    }

    private fun persist(next: () -> Unit) {
        val snapshot = journal
        val previous = saved
        app.background {
            val result = runCatching {
                SpecStore(app.services, task.origin)
                    .journal(task, previous, snapshot, assignment.recipients())
            }
            app.ui {
                if (result.isFailure) {
                    val text =
                        tr(
                            "Could not save the run. Check local storage.",
                            "Не удалось записать запуск. Проверьте хранилище.",
                        )
                    event(Stage.ERROR, text)
                    if (app.tasks.repository == task.origin) app.tasks.error = text
                    desk.finish(task)
                } else {
                    saved = snapshot
                    next()
                }
            }
        }
    }

    private fun finish(stage: Stage, note: String = "") {
        event(stage, note)
        persist {
            desk.finish(task)
            if (options.notifyUser && stage != Stage.STOPPED)
                app.flash(task.title + " · " + stage.label())
        }
    }

    private fun inspect(done: (Matrix) -> Unit) {
        if (disabled) return finish(Stage.STOPPED)
        if (!fresh()) return changedRun()
        val live =
            app.projects
                .mapNotNull { p ->
                    p.scope.taskId?.let { id ->
                        id to
                            taskProgress(
                                p.chat,
                                p.answers.anyBusy || p.developing,
                                p.answers.needsUser(p.chat),
                            )
                    }
                }
                .toMap()
        background({
            check(
                DependencyStore(app.services, task.origin).read().plans[task.id]?.assignmentStamp ==
                    planStamp
            ) {
                assignmentChanged
            }
            DevelopmentChecks(app.services, TaskTrees(app.services, cancel)).inspect(version, live)
        }) { matrix ->
            when {
                disabled -> finish(Stage.STOPPED)
                !fresh() -> changedRun()
                matrix.dirty -> {
                    head = matrix.head
                    finish(
                        Stage.CHECK,
                        tr(
                            "Check the files, commit them and continue with review.",
                            "Проверьте файлы, сделайте коммит и продолжите с ревью.",
                        ),
                    )
                }
                else -> done(matrix)
            }
        }
    }

    fun start(reviewOnly: Boolean) = inspect { m ->
        head = m.head
        if (reviewOnly) review(m, Stage.REVIEW) else worker(m, "")
    }

    private fun worker(m: Matrix, feedback: String) {
        val stage = if (round == 0) Stage.WORK else Stage.REWORK
        event(stage)
        persist {
            if (disabled) return@persist finish(Stage.STOPPED)
            if (!fresh()) return@persist changedRun()
            val access =
                if (round > 0 && assignment.access == Access.FULL) Access.ASK else assignment.access
            val request =
                ApprovedRequest(
                    version,
                    m.head,
                    version.instruction(round, feedback),
                    access,
                    planStamp,
                )
            workerActive = true
            if (!w.answers.submitApproved(request, ::completed)) {
                workerActive = false
                finish(
                    Stage.ERROR,
                    w.scope.taskProblem(chat, approved = true)
                        ?: tr(
                            "Could not start the worker. Check the chat queue and active requests.",
                            "Не удалось запустить исполнителя. Проверьте очередь чата и активные запросы.",
                        ),
                )
            }
        }
    }

    private fun completed(answer: Message, stopped: Boolean) {
        workerActive = false
        response = answer
        event(journal.last.stage, model = assignment.worker, tokens = answer.completeUsage())
        when {
            stopped || answer.stopped || disabled -> finish(Stage.STOPPED)
            answer.error != null || !answer.done ->
                finish(Stage.ERROR, tr("Check the task history.", "Проверьте историю задачи."))
            answer.parts.any {
                it.failedCommand() || it.state == "denied" || it.state == "error"
            } ->
                finish(
                    Stage.DECISION,
                    tr("Check failed or denied steps.", "Проверьте ошибки и отклонённые шаги."),
                )
            else ->
                inspect { m ->
                    if (round > 0 && head == m.head)
                        return@inspect finish(
                            Stage.DECISION,
                            tr("No new commit.", "Нет нового коммита."),
                        )
                    head = m.head
                    val stage =
                        journal.afterWorker(m.dirty, m.rows.any { !it.criterion.integration })
                    if (stage.inspecting) review(m, stage) else finish(stage)
                }
        }
    }

    private fun review(m: Matrix, stage: Stage) {
        if (m.rows.none { !it.criterion.integration }) return finish(Stage.CHECK)
        val model = checkNotNull(reviewer)
        event(stage)
        persist {
            if (disabled) return@persist finish(Stage.STOPPED)
            if (!fresh()) return@persist changedRun()
            var tokens: Long? = null
            background({
                val trees = TaskTrees(app.services, cancel)
                val checks = DevelopmentChecks(app.services, trees)
                val result = runCatching {
                    checks.review(model, m, assignment.reviewerEffort) { tokens = it }
                }
                val tree = trees.run(task.dir, "rev-parse", m.head + "^{tree}")
                result to tree
            }) { (result, tree) ->
                val previous = journal.turns.lastOrNull { it.result.isNotEmpty() }
                event(stage, model = model.model, tokens = tokens, result = tree)
                val now = result.getOrThrow()
                if (disabled) return@background finish(Stage.STOPPED)
                if (!fresh()) return@background changedRun()
                val decision = journal.afterReview(now.rows, previous?.result == tree)
                if (decision == Stage.REWORK) {
                    inspect { latest ->
                        check(latest == now) { changedSpec }
                        round++
                        worker(now, now.feedback())
                    }
                } else finish(decision, if (decision == Stage.RETURN) now.feedback() else "")
            }
        }
    }
}
