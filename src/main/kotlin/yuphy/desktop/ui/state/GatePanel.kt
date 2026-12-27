// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.state

import androidx.compose.runtime.*
import yuphy.desktop.application.project.*
import yuphy.desktop.common.tr
import yuphy.engine.common.Secrecy

/** The editor starts empty even when an older report contains executable text. */
internal class GatePanel(
    private val app: App,
    private val board: TaskBoard,
    private val panel: TrialPanel,
) {
    var commands by mutableStateOf("")
        private set

    var seconds by mutableStateOf("120")
        private set

    var confirmingRun by mutableStateOf(false)
        private set

    var confirmingMerge by mutableStateOf(false)
        private set

    var reviewed by mutableStateOf(false)
        private set

    var progress by mutableStateOf<GateReport?>(null)
        private set

    private var ticket by mutableStateOf<CheckedTrial?>(null)
    val input
        get() = CheckInput(commands.lines().filter { it.isNotBlank() }, seconds.toIntOrNull() ?: 0)

    val changed
        get() = commands.isNotBlank() && panel.result?.checks?.matches(input) == false

    val ready
        get() =
            ticket?.let {
                it.result == panel.result &&
                    it.result.checks?.passed == true &&
                    it.result.state == TrialState.READY
            } == true

    val permitted
        get() =
            app.services.checkAccess() &&
                app.services.checkAccess(app.workspace?.selection?.access.orEmpty()) &&
                panel.result?.plan?.sources.orEmpty().all { source ->
                    val task =
                        board.jobs.firstOrNull { it.task.id == source.id } ?: return@all false
                    app.services.checkAccess(
                        board.live(task.task)?.selection?.access ?: task.saved?.access.orEmpty()
                    )
                }

    private fun forget() {
        ticket?.invalidate()
        ticket = null
        reviewed = false
        confirmingRun = false
        confirmingMerge = false
    }

    fun reset() {
        forget()
        progress = null
        commands = ""
        seconds = "120"
    }

    fun edit(text: String, timeout: String) {
        if (board.busy) return
        forget()
        commands = text
        seconds = timeout
    }

    fun cancelConfirmation() {
        confirmingRun = false
        confirmingMerge = false
    }

    private fun eligible(run: TrialResult) =
        !board.busy &&
            !panel.removing &&
            !panel.acceptance.returning &&
            panel.agent.preview == null &&
            run.state == TrialState.READY &&
            permitted &&
            panel.eligible(run.plan.sources, board.dependencyReport()) &&
            input.valid &&
            run.checks?.matches(input) != false

    fun prepare() {
        val trial = panel.result ?: return
        if (!eligible(trial)) return
        forget()
        confirmingRun = true
    }

    fun run() {
        val owner = board.repository ?: return
        val trial = panel.result ?: return
        if (!confirmingRun || !eligible(trial)) return
        val config = input
        forget()
        panel.acceptance.reset()
        board.work({ trees ->
            runCatching {
                val checked =
                    CheckedTrial.run(app.services, owner, trial, config, true, trees.cancel) {
                        update ->
                        app.ui { progress = update }
                    }
                val target = TrialIntegration(app.services, owner).availability(checked.result)
                Triple(checked, target, trees.cancel)
            }
        }) { result ->
            progress = null
            result.fold(
                { (checked, check, token) ->
                    panel.received(checked.result)
                    if (
                        !token.isCancelled &&
                            checked.result.checks?.passed == true &&
                            checked.result.state == TrialState.READY
                    )
                        ticket = checked
                    panel.acceptance.observe(checked.result, check)
                },
                { error ->
                    board.error =
                        Secrecy.mask(
                            error.message ?: tr("Refresh the trial.", "Обновите проверку.")
                        )
                },
            )
        }
    }

    fun review() {
        val current = ticket ?: return
        if (!ready || !eligible(current.result)) return
        current.review()
        reviewed = true
    }

    fun prepareMerge() {
        val run = panel.result ?: return
        if (ready && reviewed && eligible(run) && panel.acceptance.blocker == null)
            confirmingMerge = true
    }

    fun accept() {
        val owner = board.repository ?: return
        val current = ticket ?: return
        val config = input
        if (
            !confirmingMerge ||
                !reviewed ||
                !ready ||
                panel.acceptance.blocker != null ||
                !eligible(current.result)
        )
            return
        val target = app.projects.firstOrNull { it.base == owner }
        confirmingMerge = false
        ticket = null
        reviewed = false
        board.work({
            TrialIntegration(app.services, owner, it.cancel).accept(current, config, true)
        }) {
            panel.received(it)
            target?.filesChanged()
            target?.refreshGit()
            board.overlaps.start()
        }
    }
}
