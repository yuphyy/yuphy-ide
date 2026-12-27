// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.state

import androidx.compose.runtime.*
import yuphy.desktop.application.git.WorkTask
import yuphy.desktop.application.project.*
import yuphy.desktop.common.tr

/** A summary and its disclosure controls never own a merge ticket. */
internal class AcceptancePanel(
    private val app: App,
    private val board: TaskBoard,
    private val panel: TrialPanel,
) {
    var returning by mutableStateOf(false)
        private set

    var diff by mutableStateOf<CandidateEvidence?>(null)
        private set

    var history by mutableStateOf<List<TrialReceipt>?>(null)
        private set

    var target by mutableStateOf(TargetCheck())
        private set

    fun reset() {
        returning = false
        history = null
        diff = null
        target = TargetCheck()
    }

    fun observe(run: TrialResult, check: TargetCheck) {
        if (panel.result !== run) return
        target = check
        if (check.stale) {
            panel.gate.reset()
            panel.agent.choose(null)
            panel.received(run.copy(state = TrialState.STALE))
        } else if (check.blocker != null && panel.gate.confirmingMerge)
            panel.gate.cancelConfirmation()
    }

    val blocker
        get() =
            if (app.projects.firstOrNull { it.base == board.repository }?.inUse == true)
                tr(
                    "Finish work in the target folder first.",
                    "Сначала завершите работу в целевой папке.",
                )
            else target.blocker ?: board.specs.trialBlock

    val available
        get() =
            !board.busy &&
                panel.result?.let { panel.checking(it) } != true &&
                !panel.removing &&
                !panel.gate.confirmingRun &&
                !panel.gate.confirmingMerge &&
                panel.agent.preview == null &&
                !panel.agent.running &&
                !returning

    fun toggleHistory() {
        val owner = board.repository ?: return
        if (board.busy) return
        if (history != null) history = null
        else
            board.work({
                TrialIntegration(app.services, owner, it.cancel).storage.history.read()
            }) {
                history = it
            }
    }

    fun toggleDiff() {
        val run = panel.result ?: return
        val owner = board.repository ?: return
        if (!available || panel.state(run) != TrialState.READY) return
        if (diff != null) diff = null
        else
            board.work({ TrialIntegration(app.services, owner, it.cancel).localDiff(run) }) {
                if (panel.result == run) diff = it
            }
    }

    fun askToReturn() {
        val run = panel.result ?: return
        if (available && panel.state(run) == TrialState.READY) returning = true
    }

    fun cancel() {
        returning = false
    }

    fun confirmReturn() {
        val owner = board.repository ?: return
        val run = panel.result ?: return
        if (!returning || board.busy || panel.checking(run) || panel.state(run) != TrialState.READY)
            return
        returning = false
        panel.gate.reset()
        board.work({
            TrialIntegration(app.services, owner, it.cancel).returnForChanges(run, true)
        }) {
            panel.received(it)
        }
    }

    fun draft(task: WorkTask) {
        val owner = board.repository ?: return
        val run = panel.result ?: return
        if (
            !available ||
                panel.state(run) !in
                    listOf(TrialState.READY, TrialState.CONFLICT, TrialState.RETURNED) ||
                task.id !in run.participants().map { it.id } ||
                board.live(task)?.inUse == true ||
                board.jobs.none { it.task == task }
        )
            return
        board.work({ TrialIntegration(app.services, owner, it.cancel).clarification(run, task) }) {
            text ->
            board.quote(task, text)
        }
    }
}
