// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.state

import androidx.compose.runtime.*
import yuphy.desktop.application.git.WorkTask
import yuphy.desktop.application.project.*
import yuphy.desktop.common.tr

internal class ReviewerPanel(
    private val app: App,
    private val board: TaskBoard,
    private val panel: TrialPanel,
) {
    var selected by mutableStateOf<Reviewer?>(null)
        private set

    var preview by mutableStateOf<ReviewPreview?>(null)
        private set

    var report by mutableStateOf<ReviewReport?>(null)
        private set

    var running by mutableStateOf(false)
        private set

    var failed by mutableStateOf(false)
        private set

    val choices by derivedStateOf { app.settings.reviewersForTrial() }

    fun reset() {
        selected = null
        preview = null
        report = null
        failed = false
        running = false
    }

    fun restored(saved: Result<ReviewReport?>) {
        report = saved.getOrNull()
        failed = saved.isFailure
    }

    fun changed(run: TrialResult) {
        preview = null
        if (report?.matches(run) == false) report = report?.stale()
    }

    fun choose(value: Reviewer?) {
        if (board.busy || (value != null && value !in choices)) return
        selected = value
        preview = null
    }

    private fun ready(run: TrialResult) =
        !board.busy &&
            run.state == TrialState.READY &&
            panel.eligible(run.plan.sources, board.dependencyReport()) &&
            !panel.gate.confirmingRun &&
            !panel.gate.confirmingMerge &&
            !panel.removing

    fun prepare() {
        val owner = board.repository ?: return
        val run = panel.result ?: return
        val choice = selected ?: return
        if (!ready(run) || choice !in choices) return
        preview = null
        failed = false
        board.work({
            AgentReview(TrialIntegration(app.services, owner, it.cancel)).preview(run, choice)
        }) {
            if (panel.result == run && choice in choices && selected == choice) preview = it
        }
    }

    fun send() {
        val owner = board.repository ?: return
        val offer = preview ?: return
        if (offer.trial != panel.result || !ready(offer.trial) || offer.reviewer != selected) return
        preview = null
        running = true
        report = null
        board.work({ trees ->
            runCatching {
                AgentReview(TrialIntegration(app.services, owner, trees.cancel)).run(offer, true)
            }
        }) {
            running = false
            restored(it)
            if (it.isFailure)
                board.error =
                    tr(
                        "Review not performed. Refresh the candidate and check the model.",
                        "Ревью не выполнено. Обновите кандидат и проверьте модель.",
                    )
        }
    }

    fun draft(note: ReviewNote, task: WorkTask) {
        val owner = board.repository ?: return
        val run = panel.result ?: return
        val saved = report ?: return
        if (
            !ready(run) ||
                preview != null ||
                board.live(task)?.inUse == true ||
                task.id !in note.line.tasks
        )
            return
        board.work({ trees ->
            AgentReview(TrialIntegration(app.services, owner, trees.cancel))
                .draft(run, saved, note, task)
        }) { text ->
            board.open(task) { workspace ->
                if (workspace.chat?.id == task.id && !workspace.inUse) {
                    workspace.selection.takeGrant()
                    workspace.draft.quote(text)
                } else
                    app.flash(
                        tr(
                            "Task unavailable. Draft unchanged.",
                            "Задача недоступна. Черновик не изменён.",
                        )
                    )
            }
        }
    }
}
