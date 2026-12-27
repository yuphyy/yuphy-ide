// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.state

import androidx.compose.runtime.*
import yuphy.desktop.application.project.*
import yuphy.desktop.common.tr

/** Select immutable source heads. A refresh never repeats a trial. */
internal class TrialPanel(private val app: App, private val board: TaskBoard) {
    val acceptance = AcceptancePanel(app, board, this)
    val gate = GatePanel(app, board, this)
    val agent = ReviewerPanel(app, board, this)

    fun received(value: TrialResult) {
        acceptance.reset()
        agent.changed(value)
        result = value
        board.specs.observe(value)
    }

    var shown by mutableStateOf(false)
        private set

    var targets by mutableStateOf<List<TrialTarget>>(emptyList())
        private set

    var target by mutableStateOf<TrialTarget?>(null)
        private set

    var selected by mutableStateOf<List<TrialSource>>(emptyList())
        private set

    var result by mutableStateOf<TrialResult?>(null)
        private set

    var removing by mutableStateOf(false)

    fun close() {
        acceptance.reset()
        gate.reset()
        agent.reset()
        shown = false
        result = null
        board.specs.observe(null)
        target = null
        selected = emptyList()
        targets = emptyList()
        removing = false
    }

    fun open() {
        val owner = board.repository ?: return
        if (board.busy) return
        close()
        shown = true
        board.work({
            val service = TrialIntegration(app.services, owner, it.cancel)
            val last = service.latest()
            Triple(
                service.targets(),
                last,
                runCatching { last?.let { run -> AgentReview(service).latest(run) } },
            )
        }) { (branches, previous, saved) ->
            agent.restored(saved)
            targets = branches
            result = previous
            board.specs.observe(previous)
        }
    }

    fun checking(run: TrialResult, report: DependencyReport = board.dependencyReport()): Boolean {
        if (run.state !in listOf(TrialState.READY, TrialState.CONFLICT)) return false
        val pending = ArrayDeque(run.plan.sources.map { it.id })
        val visited = mutableSetOf<String>()
        while (pending.isNotEmpty()) {
            val id = pending.removeFirst()
            if (!visited.add(id)) continue
            if (report.outcome(id) == TaskOutcome.CHECKING) return true
            report.links[id].orEmpty().forEach { pending.add(it.predecessor) }
        }
        return false
    }

    fun state(run: TrialResult, report: DependencyReport = board.dependencyReport()): TrialState =
        if (
            run.state in listOf(TrialState.READY, TrialState.CONFLICT) &&
                !checking(run, report) &&
                !eligible(run.plan.sources, report)
        )
            TrialState.STALE
        else run.state

    fun choose(branch: TrialTarget) {
        if (!board.busy && branch in targets && result?.folder == null) {
            target = branch
            selected = selected.filter { it.branch != branch.branch }
            acceptance.reset()
            result = null
            board.specs.observe(null)
        }
    }

    fun choice(row: TaskRow, report: DependencyReport): TrialSource? {
        val task = row.task
        val decision = board.dependencies.decisions[task.id] ?: return null
        if (
            report.outcome(task.id) != TaskOutcome.ACCEPTED ||
                board.live(task)?.inUse == true ||
                task.branch == target?.branch ||
                row !in board.jobs
        )
            return null
        return task.trialSource(decision)
    }

    fun toggle(row: TaskRow) {
        if (board.busy || result?.folder != null) return
        val item = selected.find { it.id == row.task.id }
        if (item != null) selected = selected - item
        else selected = selected + (choice(row, board.dependencyReport()) ?: return)
        acceptance.reset()
        result = null
        board.specs.observe(null)
    }

    fun move(index: Int, to: Int) {
        if (
            board.busy ||
                result?.folder != null ||
                index !in selected.indices ||
                to !in selected.indices
        )
            return
        selected = selected.toMutableList().apply { add(to, removeAt(index)) }
        acceptance.reset()
        result = null
        board.specs.observe(null)
    }

    fun eligible(sources: List<TrialSource>, report: DependencyReport) =
        sources.all { item ->
            board.jobs.any { it.task.id == item.id && choice(it, report) == item }
        }

    fun build() {
        val owner = board.repository ?: return
        val destination = target ?: return
        val sources = selected
        if (board.busy || result?.folder != null || sources.size < 2) return
        if (!eligible(sources, board.dependencyReport())) {
            board.error =
                tr(
                    "Wait for task checks and select accepted results again.",
                    "Дождитесь проверки задач и снова выберите принятые результаты.",
                )
            return
        }
        acceptance.reset()
        result = null
        board.specs.observe(null)
        board.work({
            TrialIntegration(app.services, owner, it.cancel).build(destination, sources)
        }) {
            received(it)
        }
    }

    fun discard() {
        val owner = board.repository ?: return
        val previous = result ?: return
        if (board.busy || !removing) return
        removing = false
        board.work({ TrialIntegration(app.services, owner, it.cancel).discard(previous, true) }) {
            gate.reset()
            agent.reset()
            acceptance.reset()
            result = null
            board.specs.observe(null)
            selected = emptyList()
            target = null
        }
    }
}
