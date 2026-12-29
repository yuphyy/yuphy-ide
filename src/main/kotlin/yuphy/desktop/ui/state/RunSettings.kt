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

    fun recipients() = Recipients(worker, reviewer, team)

    fun refresh(store: SpecStore) = store.runs(editor.task).sessions

    fun load(store: SpecStore) {
        val book = store.runs(editor.task)
        val selected = if (book.options == null) store.runs(null) else book
        options = selected.options ?: Automation()
        worker = selected.recipients.worker
        team = selected.recipients.team
        reviewer = selected.recipients.reviewer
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
        if (
            invalid ||
                !options.valid ||
                !access.mayEdit() ||
                editor.choices.none {
                    it.team == null && it.connection.id + "/" + it.model == model
                } ||
                options.review && editor.choices.none { it.key == inspector }
        )
            return null
        return Assignment(model, group, inspector, access)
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
