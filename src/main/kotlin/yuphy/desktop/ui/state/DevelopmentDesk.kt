// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.state

import androidx.compose.runtime.*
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
import yuphy.engine.common.Secrecy

internal class DevelopmentDesk(val app: App) {
    private val active = mutableStateMapOf<WorkTask, DevelopmentRun>()
    val latest = mutableStateMapOf<WorkTask, Development>()

    fun busy(task: WorkTask) = task in active

    fun control(task: WorkTask) = active[task]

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
        if (app.tasks.repository == task.origin) app.tasks.dashboard.refresh(setOf(task.id))
        app.tasks.live(task)?.developing = false
        val editor = app.tasks.specs.editor
        if (editor?.task == task && !app.tasks.busy) editor.reload()
    }
}
