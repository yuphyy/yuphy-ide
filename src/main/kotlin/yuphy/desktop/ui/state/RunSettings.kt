// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.state

import androidx.compose.runtime.*
import yuphy.desktop.application.chat.TeamIssue
import yuphy.desktop.application.chat.teamIssue
import yuphy.desktop.application.project.*
import yuphy.desktop.application.spec.*
import yuphy.desktop.common.tr
import yuphy.desktop.domain.spec.*
import yuphy.engine.api.Access

internal data class Assignment(
    val worker: String,
    val team: String,
    val reviewer: String,
    val access: Access,
    val workerEffort: String = "",
    val reviewerEffort: String = "",
) {
    fun requireCurrent(
        app: App,
        version: Revision,
        plan: TaskPlan?,
        options: Automation,
        reviewOnly: Boolean,
    ) {
        val task = version.task
        val current = DependencyStore(app.services, task.origin).read().plans[task.id]
        check(
            current?.assignmentStamp == plan?.assignmentStamp &&
                current?.staffing == plan?.staffing &&
                current
                    ?.staffing
                    ?.permits(
                        app.services.settings.value,
                        version.outline,
                        worker,
                        team,
                        reviewer,
                        options,
                        reviewOnly,
                    ) != false
        ) {
            assignmentChanged
        }
    }

    fun recipients() =
        Recipients(
            worker,
            reviewer,
            team,
            workerEffort.takeIf { it.isNotBlank() }?.let { RunLevel(worker, it) },
            reviewerEffort.takeIf { it.isNotBlank() }?.let { RunLevel(reviewer, it) },
        )
}

internal class RunSettings(private val editor: SpecEditor) {
    var history by mutableStateOf(listOf<Development>())
    var options by mutableStateOf(Automation())
    var worker by mutableStateOf("")
    var reviewer by mutableStateOf("")
    var team by mutableStateOf("alone")
    var invalid by mutableStateOf(false)
    val access
        get() =
            Access.of(
                editor.task
                    ?.let { task ->
                        editor.board.live(task)?.chat?.access
                            ?: editor.board.jobs.find { it.task == task }?.saved?.access
                    }
                    .orEmpty()
            ) ?: editor.app.settings.config().access()

    var workerLevel by mutableStateOf<RunLevel?>(null)
    var reviewerLevel by mutableStateOf<RunLevel?>(null)

    fun recipients() = Recipients(worker, reviewer, team, workerLevel, reviewerLevel)

    private val plan
        get() = editor.board.dependencies.plans[editor.task?.id ?: editor.plan?.id]

    fun issue(data: Outline, reviewOnly: Boolean = false): String? {
        val task = editor.task
        if (task != null && task.id in editor.board.dependencyReport().blocked)
            return tr(
                "Resolve task dependencies before starting.",
                "Сначала закройте зависимости задачи.",
            )
        val selected = plan?.staffing ?: return null
        return if (
            !selected.permits(
                editor.app.services.settings.value,
                data,
                data.worker.ifBlank { worker },
                data.team.ifBlank { team },
                data.reviewer.ifBlank { reviewer },
                options,
                reviewOnly,
            )
        )
            assignmentChanged
        else null
    }

    fun refresh(store: SpecStore) = store.runs(editor.task).sessions

    fun load(store: SpecStore) {
        val book = store.runs(editor.task)
        val selected = if (book.options == null) store.runs(null) else book
        options = selected.options ?: Automation()
        val next = selected.recipients.forPlan(plan)
        worker = next.worker
        team = next.team
        reviewer = next.reviewer
        workerLevel = next.workerLevel
        reviewerLevel = next.reviewerLevel
        history = book.sessions
    }

    fun save(project: Boolean) {
        val selected = options
        val choices = recipients()
        if (!selected.valid || invalid) return
        editor.board.work({
            SpecStore(editor.services, editor.owner)
                .options(if (project) null else editor.task, selected, choices)
        }) {
            editor.app.flash(tr("Automation settings saved", "Автоматизация сохранена"))
        }
    }

    fun teamIssue(data: Outline): TeamIssue? {
        val group = data.team.ifBlank { team }
        if (group == "alone") return null
        if (!group.startsWith("team-"))
            return TeamIssue(
                "",
                "",
                tr("Select a team or Solo.", "Выберите команду или вариант «Без команды»."),
            )
        return editor.app.settings.teamIssue(group.removePrefix("team-"), approved = true)
    }

    fun assignment(data: Outline, reviewOnly: Boolean = false): Assignment? {
        if (issue(data, reviewOnly) != null) return null
        val problem = teamIssue(data)
        if (problem != null && (options.needsWorker(reviewOnly) || problem.memberId.isEmpty()))
            return null
        if (invalid) return null
        return recipients().resolve(data, editor.choices, options, access, reviewOnly)
    }

    fun start(choice: Assignment, reviewOnly: Boolean = false) {
        val version = editor.book.active ?: return
        if (
            editor.trial == null &&
                !editor.busy &&
                assignment(version.outline, reviewOnly) == choice
        )
            editor.board.development.launch(version, options, choice, reviewOnly)
    }
}

internal fun Recipients.forPlan(plan: TaskPlan?): Recipients {
    if (plan?.assignmentStamp == null) return this
    val roles = plan.staffing?.recipients ?: return Recipients()
    return roles.copy(
        workerLevel = workerLevel?.takeIf { it.recipient == roles.worker },
        reviewerLevel = reviewerLevel?.takeIf { it.recipient == roles.reviewer },
    )
}

internal fun Recipients.resolve(
    data: Outline,
    choices: List<Reviewer>,
    options: Automation,
    access: Access,
    reviewOnly: Boolean = false,
): Assignment? {
    val model = data.worker.ifBlank { worker }
    val group = data.team.ifBlank { team }
    val inspector = data.reviewer.ifBlank { reviewer }
    val work =
        choices.firstOrNull { it.team == null && it.connection.id + "/" + it.model == model }
            ?: return null
    val review = choices.firstOrNull { it.key == inspector }
    val workLevel = workerLevel?.takeIf { it.recipient == model }?.level.orEmpty()
    val reviewLevel = reviewerLevel?.takeIf { it.recipient == inspector }?.level.orEmpty()
    if (
        !options.valid ||
            !access.mayEdit() ||
            options.needsWorker(reviewOnly) && !work.accepts(workLevel) ||
            options.review && review?.accepts(reviewLevel) != true
    )
        return null
    return Assignment(model, group, inspector, access, workLevel, reviewLevel)
}
