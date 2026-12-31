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

    fun watchSingle() {
        if (board.jobs.size == 1 && !timer.isRunning) start()
    }

    fun start() {
        stop()
        if (
            !board.dashboard.shown &&
                board.jobs.size < 2 &&
                board.jobs.none { it.task.id in board.dependencies.decisions }
        )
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
        val dashboard = board.dashboard.visible()
        val info = board.specs.info
        val old = report
        val heads = if (dashboard) board.jobs.associate { it.task to it.head } else emptyMap()
        val changes =
            now.filter { (task, stamp) -> task in seen && stamp.changed(seen[task]) }
                .keys
                .map { it.id }
                .toMutableSet()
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
                if (dashboard && full) {
                    val store = yuphy.desktop.application.spec.SpecStore(app.services, owner)
                    for ((task, head) in heads) {
                        token.check()
                        val summary = info[task.id]
                        if (
                            scan.paths[task] == null ||
                                runCatching {
                                        trees.head(task.dir) != head ||
                                            summary?.updated != store.changeTime(task) ||
                                            summary.evidence != null &&
                                                summary.dirty !=
                                                    trees
                                                        .run(
                                                            task.dir,
                                                            "status",
                                                            "--porcelain=v1",
                                                            "-z",
                                                            "--ignore-submodules=none",
                                                        )
                                                        .isNotEmpty()
                                    }
                                    .getOrDefault(true) ||
                                old != null && scan.paths[task] != old.paths[task]
                        )
                            changes.add(task.id)
                    }
                }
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
                if (
                    dashboard &&
                        board.dashboard.visible() &&
                        (changes.isNotEmpty() || full && board.dashboard.candidate != null)
                )
                    board.dashboard.refresh(changes)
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
