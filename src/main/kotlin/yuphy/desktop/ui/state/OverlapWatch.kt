// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.state

import androidx.compose.runtime.*
import javax.swing.Timer
import yuphy.desktop.application.git.*
import yuphy.desktop.application.project.TaskStatus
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

    fun start() {
        stop()
        if (board.jobs.size < 2) return
        timer.start()
        refresh()
    }

    fun stop() {
        timer.stop()
        timeout.stop()
        scanning?.cancel()
        scanning = null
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
                val chat = live?.chat ?: row.saved
                val status =
                    row.status(
                        chat,
                        live?.answers?.anyBusy == true,
                        live?.answers?.needsUser(chat) == true,
                    )
                row.task to Stamp(live?.files?.treeVersion, live?.commits?.tree, status)
            }
        // External Git operations and closed projects have no workspace notifications.
        val full = report == null || System.nanoTime() - lastFull >= 15_000_000_000L
        val cached =
            if (full) emptyMap()
            else report!!.paths.filterKeys { now[it]?.changed(seen[it]) == false }
        if (cached.size == now.size) return
        val token = Cancel()
        scanning = token
        timeout.restart()
        app.background {
            val result = runCatching {
                val reader =
                    TaskOverlaps(TaskReview(TaskTrees(app.services, token, localOnly = true)))
                reader.scan(owner, now.keys.toList(), cached)
            }
            app.ui {
                if (scanning !== token) return@ui
                timeout.stop()
                scanning = null
                seen = now
                if (full) lastFull = System.nanoTime()
                report =
                    result.getOrElse { OverlapReport(now.keys.associateWith { null }, emptyList()) }
            }
        }
    }
}
