// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.state

import androidx.compose.runtime.*
import javax.swing.Timer
import yuphy.desktop.application.git.*
import yuphy.desktop.application.project.TaskStatus
import yuphy.desktop.application.project.TrialIntegration
import yuphy.desktop.application.project.availability
import yuphy.desktop.application.project.verifyDecisions
import yuphy.desktop.domain.git.WorkingTree
import yuphy.engine.common.Cancel

/** Only active while the task list is open. No scan shares a cancellation token with an agent. */
internal class OverlapWatch(private val app: App, private val board: TaskBoard) {
    private class Stamp(val files: Int?, val tree: WorkingTree?, val status: TaskStatus) {
        fun changed(old: Stamp?) =
            old == null || files != old.files || tree !== old.tree || status != old.status
    }

    private val timer = Timer(800) { refresh() }
    private val timeout = Timer(30_000) { scanning?.cancel() }.apply { isRepeats = false }
    private var scanning: Cancel? = null
    private var seen = emptyMap<WorkTask, Stamp>()
    private var lastFull = 0L

    var report by mutableStateOf<OverlapReport?>(null)
        private set

    var verified by mutableStateOf<Map<String, Boolean>>(emptyMap())
        private set

    fun start() {
        stop()
        if (board.jobs.size < 2 && board.jobs.none { it.task.id in board.dependencies.decisions })
            return
        timer.start()
        refresh()
    }

    fun stop() {
        timer.stop()
        timeout.stop()
        scanning?.cancel()
        scanning = null
        verified = emptyMap()
        seen = emptyMap()
        report = null
        lastFull = 0L
    }

    private fun refresh() {
        val owner = board.repository ?: return
        if (
            !timer.isRunning ||
                board.busy ||
                board.creating ||
                board.review != null ||
                scanning != null
        )
            return
        val now =
            board.jobs.associate { row ->
                val live = board.live(row.task)
                row.task to
                    Stamp(live?.files?.treeVersion, live?.commits?.tree, board.progress(row).status)
            }
        // External Git operations and closed projects have no workspace notifications.
        val full = report == null || System.nanoTime() - lastFull >= 15_000_000_000L
        val cached =
            if (full) emptyMap()
            else report!!.paths.filterKeys { now[it]?.changed(seen[it]) == false }
        if (cached.size == now.size) return
        val trial = board.trials.result
        val dependencies = board.dependencies
        val cachedIds = cached.keys.mapTo(hashSetOf()) { it.id }
        val previous = verified.filterKeys { it in cachedIds }
        if (!full) verified = previous
        val token = Cancel()
        scanning = token
        timeout.restart()
        app.background {
            val result = runCatching {
                val trees = TaskTrees(app.services, token, localOnly = true)
                val scan = TaskOverlaps(TaskReview(trees)).scan(owner, now.keys.toList(), cached)
                scan to dependencies.verifyDecisions(trees, scan, previous)
            }
            val target =
                trial
                    ?.takeIf { full }
                    ?.let { run ->
                        runCatching {
                                TrialIntegration(app.services, owner, token).availability(run)
                            }
                            .getOrNull()
                    }
            app.ui {
                if (scanning !== token) return@ui
                timeout.stop()
                scanning = null
                seen = now
                if (full) lastFull = System.nanoTime()
                report =
                    result.getOrNull()?.first
                        ?: OverlapReport(now.keys.associateWith { null }, emptyList())
                verified = result.getOrNull()?.second.orEmpty()
                if (trial != null && !board.busy && trial === board.trials.result) {
                    if (board.trials.state(trial) != trial.state)
                        board.trials.acceptance.observe(
                            trial,
                            yuphy.desktop.application.project.TargetCheck(stale = true),
                        )
                    else if (target != null) board.trials.acceptance.observe(trial, target)
                }
            }
        }
    }
}
