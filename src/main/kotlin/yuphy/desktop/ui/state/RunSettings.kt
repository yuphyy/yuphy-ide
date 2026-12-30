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

    fun refresh(store: SpecStore) = store.runs(editor.task).sessions

    fun load(store: SpecStore) {
        val book = store.runs(editor.task)
        val selected = if (book.options == null) store.runs(null) else book
        options = selected.options ?: Automation()
        worker = selected.recipients.worker
        team = selected.recipients.team
        reviewer = selected.recipients.reviewer
        workerLevel = selected.recipients.workerLevel
        reviewerLevel = selected.recipients.reviewerLevel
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
        val problem = teamIssue(data)
        if (problem != null && (options.needsWorker(reviewOnly) || problem.memberId.isEmpty()))
            return null
        val model = data.worker.ifBlank { worker }
        val group = data.team.ifBlank { team }
        val inspector = data.reviewer.ifBlank { reviewer }
        val choices = editor.choices
        val work =
            choices.firstOrNull { it.team == null && it.connection.id + "/" + it.model == model }
                ?: return null
        val review = choices.firstOrNull { it.key == inspector }
        val workLevel = workerLevel?.takeIf { it.recipient == model }?.level.orEmpty()
        val reviewLevel = reviewerLevel?.takeIf { it.recipient == inspector }?.level.orEmpty()
        if (
            invalid ||
                !options.valid ||
                !access.mayEdit() ||
                options.needsWorker(reviewOnly) && !work.accepts(workLevel) ||
                options.review && review?.accepts(reviewLevel) != true
        )
            return null
        return Assignment(model, group, inspector, access, workLevel, reviewLevel)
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
