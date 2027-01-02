// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.state

import androidx.compose.runtime.*
import java.nio.file.Path
import yuphy.desktop.application.git.WorkTask
import yuphy.desktop.application.project.*
import yuphy.desktop.application.spec.changedSpec
import yuphy.desktop.common.tr
import yuphy.desktop.domain.spec.*
import yuphy.engine.common.Cancel
import yuphy.engine.common.Secrecy

internal class FlowHub(private val app: App, private val board: TaskBoard) {
    private val sessions = mutableMapOf<Path, FlowDesk>()
    var desk by mutableStateOf<FlowDesk?>(null)
    var shown by mutableStateOf(false)

    fun attach(owner: Path) {
        val current = sessions.getOrPut(owner) { FlowDesk(app, board, owner) }
        desk = current
        current.load()
    }

    fun close() {
        sessions.values.forEach { it.close() }
    }

    fun open() {
        shown = true
        desk?.refresh()
    }
}

// One window owns all transitions for a project. A process-wide file lock also guards the
// compare-and-swap on disk. Keeping this actor alive across tab changes preserves cancellation.
internal class FlowDesk(private val app: App, val board: TaskBoard, val owner: Path) {
    var run by mutableStateOf<FlowRun?>(null)
        private set

    var view by mutableStateOf<FlowPreview?>(null)
        private set

    var preview by mutableStateOf<FlowPreview?>(null)
        private set

    var busy by mutableStateOf(false)
        private set

    var problem by mutableStateOf<String?>(null)
        private set

    var loaded by mutableStateOf(false)
        private set

    private val pending = ArrayDeque<() -> Unit>()
    private val cancellations = mutableMapOf<FlowTicket, Cancel>()
    private val actors = mutableMapOf<FlowTicket, WorkTask>()
    private var closing = false

    fun close() {
        closing = true
        cancellations.values.forEach { it.cancel() }
    }

    var steps by mutableStateOf(listOf<FlowStep>())
    var parallel by mutableIntStateOf(2)
    var launches by mutableIntStateOf(8)
    var tokens by mutableStateOf("")

    fun reset() {
        if (run?.closed != true || busy) return
        val original = checkNotNull(run).graph
        steps = original.steps
        parallel = original.parallel
        launches = original.launches
        tokens = original.tokens.takeIf { it > 0 }?.toString().orEmpty()
        preview = null
        view = null
        problem = null
        composing = true
    }

    var composing by mutableStateOf(false)
        private set

    private fun <T> work(read: () -> T, update: (T) -> Unit) {
        check(!busy)
        busy = true
        problem = null
        app.background {
            val result = runCatching { read() }
            app.ui {
                result
                    .mapCatching { update(it) }
                    .onFailure {
                        problem =
                            Secrecy.mask(
                                it.message?.takeIf { message -> message.isNotBlank() }
                                    ?: flowChanged
                            )
                    }
                busy = false
                while (!busy && pending.isNotEmpty()) pending.removeFirst()()
            }
        }
    }

    fun load() {
        if (loaded || busy) return
        work({
            val storage = FlowStore(app.services, owner)
            val before = storage.load()
            if (before != null && before.active.isNotEmpty())
                storage.save(before, before.interrupt(flowTime()))
            else before
        }) {
            run = it
            loaded = true
            if (board.workflows.shown && board.repository == owner) pending.add { refresh() }
        }
    }

    private fun context(): FlowContext {
        val center = app.projects.firstOrNull { it.base == owner }?.pulls?.takeIf { it.available }
        val jobs = board.jobs.filter { it.task.origin == owner }
        return FlowContext(
            jobs
                .mapNotNull { row -> board.live(row.task)?.chat?.access?.let { row.task.id to it } }
                .toMap(),
            jobs.associate { it.task.id to board.progress(it) },
            listOfNotNull(center?.selected?.pull) + center?.rows.orEmpty(),
            center?.snapshot,
        )
    }

    fun prepare(steps: List<FlowStep>, parallel: Int, launches: Int, tokens: Long) {
        if (busy || !loaded || board.repository != owner || run?.closed == false) return
        val settings = app.settings
        val keys = app.services.providerKeys.revision
        val input = context()
        preview = null
        work({
            val storage = FlowStore(app.services, owner)
            val graph =
                Workflow(
                    storage.project,
                    flowId(),
                    steps.toList(),
                    emptyList(),
                    parallel,
                    launches,
                    tokens,
                )
            FlowChecks(app.services, owner, input).plan(graph, settings, keys, true)
        }) {
            preview = it
        }
    }

    fun edit() {
        if (!busy) preview = null
    }

    fun start(shown: FlowPreview) {
        if (busy || shown !== preview || board.repository != owner || run?.closed == false) return
        val settings = app.settings
        val keys = app.services.providerKeys.revision
        val input = context()
        val previous = run
        work({
            val fresh =
                FlowChecks(app.services, owner, input).plan(shown.graph, settings, keys, true)
            check(fresh.graph == shown.graph && keys == shown.keys) { flowChanged }
            FlowStore(app.services, owner)
                .save(previous, FlowRun(shown.graph, flowId(), flowTime()))
        }) {
            run = it
            composing = false
            view = shown
            preview = null
        }
    }

    fun refresh() {
        if (!loaded) return load()
        if (run == null || run?.closed == true) return
        change(null)
    }

    private fun available(step: FlowStep): Boolean {
        val row =
            board.jobs.singleOrNull { it.task.id == step.task && it.task.origin == owner }
                ?: return false
        val task = row.task
        return !closing &&
            !board.busy &&
            board.repository == owner &&
            !board.development.busy(task) &&
            board.live(task)?.inUse != true &&
            !board.unresolved(task) &&
            task.id !in app.services.diagnosticTasks &&
            task.id !in board.dependencyReport().blocked
    }

    fun change(step: FlowStep?, agree: Boolean = true, retry: Boolean = false) {
        val before = run ?: return
        if (busy || before.closed || board.repository != owner) return
        if (step != null && before.graph.step(step.id) != step) return
        if (step?.kind == StepKind.AGENT && view?.keys != app.services.providerKeys.revision) {
            problem =
                tr(
                    "Credentials changed. Refresh and check the connection.",
                    "Ключи изменились. Обновите процесс и проверьте подключение.",
                )
            return
        }
        if (step?.kind?.effect == true && !retry && !available(step)) {
            problem =
                tr(
                    "Finish other work and resolve task dependencies.",
                    "Завершите другую работу и проверьте зависимости задачи.",
                )
            return
        }
        val input = context()
        val settings = app.settings
        val keys = app.services.providerKeys.revision
        work({
            val checks = FlowChecks(app.services, owner, input)
            val fresh = checks.plan(before.graph, settings, keys, false)
            val observed = before.recheck(fresh.snapshot)
            val next =
                if (step == null || observed !== before) observed
                else {
                    val item = fresh.snapshot.tasks.getValue(step.task)
                    val reading = fresh.snapshot.readings.getValue(step.id)
                    when {
                        retry -> observed.retry(step)
                        step.kind == StepKind.DECISION -> observed.decide(step, agree, reading)
                        step.kind.effect -> {
                            checks.validate(step, item)
                            if (step.kind == StepKind.AGENT && before.graph.tokens > 0) {
                                val remaining =
                                    before.graph.tokens - (before.tokens ?: before.graph.tokens)
                                check(item.options.tokens in 1..remaining) {
                                    tr(
                                        "Set a task token limit within the remaining budget.",
                                        "Задайте лимит токенов задачи в пределах остатка.",
                                    )
                                }
                            }
                            observed.reserve(step.id, flowId(), flowTime())
                        }
                        else -> observed.read(step, reading)
                    }
                }
            val storage = FlowStore(app.services, owner)
            if (before != next) storage.save(before, next)
            else check(storage.load() == before) { flowChanged }
            next to fresh
        }) { (next, fresh) ->
            run = next
            view = fresh
            if (
                step != null &&
                    next.events.lastOrNull()?.phase == FlowPhase.RUNNING &&
                    next !== before
            ) {
                val event = next.events.last()
                check(event.step == step.id)
                dispatch(FlowTicket(next.id, step.id, event.attempt), step, next, fresh)
            }
        }
    }

    private fun dispatch(ticket: FlowTicket, step: FlowStep, state: FlowRun, fresh: FlowPreview) {
        val item = fresh.snapshot.tasks.getValue(step.task)
        val task = item.task
        fun current() =
            run?.id == ticket.run &&
                run?.last(step.id)?.attempt == ticket.attempt &&
                run?.last(step.id)?.phase == FlowPhase.RUNNING &&
                app.settings == fresh.settings &&
                app.services.providerKeys.revision == fresh.keys
        if (!current() || !available(step))
            return settle(
                ticket,
                if (step.kind == StepKind.AGENT) ticket.unknown()
                else ticket.unknown().copy(tokens = 0),
            )
        when (step.kind) {
            StepKind.COMMAND -> {
                val cancel = Cancel()
                val input = context()
                cancellations[ticket] = cancel
                app.background {
                    val result = runCatching {
                        val checks = FlowChecks(app.services, owner, input, cancel)
                        val now = checks.plan(state.graph, fresh.settings, fresh.keys, false)
                        check(
                            state.recheck(now.snapshot) === state &&
                                now.snapshot.current(state, step)
                        ) {
                            changedSpec
                        }
                        cancel.check()
                        ticket.command(checks.command(now.snapshot.tasks.getValue(step.task), step))
                    }
                    app.ui {
                        settle(ticket, result.getOrElse { ticket.unknown().copy(tokens = 0) })
                    }
                }
            }
            StepKind.AGENT -> {
                actors[ticket] = task
                val flow =
                    FlowDispatch(ticket, item.matrix.head, ::current) {
                        settle(ticket, ticket.agent(it, item.version.key))
                    }
                board.development.launch(
                    item.version,
                    item.options,
                    fresh.assignments.getValue(step.task),
                    workflow = flow,
                )
            }
            else -> error(flowChanged)
        }
    }

    private fun settle(ticket: FlowTicket, event: FlowEvent) {
        cancellations.remove(ticket)
        actors.remove(ticket)
        if (busy) {
            pending.add { settle(ticket, event) }
            return
        }
        val before = run ?: return
        val next = before.finish(ticket.run, event)
        if (before === next) return
        work({ FlowStore(app.services, owner).save(before, next) }) {
            run = it
            if (board.repository == owner && board.workflows.shown && pending.isEmpty())
                pending.add { refresh() }
        }
    }

    fun control(action: FlowReason, step: FlowStep? = null) {
        val before = run ?: return
        if (busy || before.closed) return
        val stop = action == FlowReason.STOPPED || action == FlowReason.FINISH || step != null
        val input = context()
        val settings = app.settings
        val keys = app.services.providerKeys.revision
        work({
            val next =
                if (step != null) before.cancelStep(step)
                else {
                    if (action == FlowReason.RESUME) {
                        val scan =
                            FlowChecks(app.services, owner, input)
                                .plan(before.graph, settings, keys, false)
                        check(
                            before.recheck(scan.snapshot) === before &&
                                before.active.all { scan.snapshot.current(before, it) }
                        ) {
                            flowChanged
                        }
                    }
                    if (
                        action == FlowReason.FINISH &&
                            before.graph.steps.all {
                                before.last(it.id)?.phase == FlowPhase.COMPLETED
                            }
                    ) {
                        val scan =
                            FlowChecks(app.services, owner, input)
                                .plan(before.graph, settings, keys, false)
                        before.recheck(scan.snapshot).control(action)
                    } else before.control(action)
                }
            FlowStore(app.services, owner).save(before, next)
        }) {
            run = it
            if (stop)
                cancellations
                    .filterKeys { key -> step == null || key.step == step.id }
                    .values
                    .forEach { token -> token.cancel() }
            for ((ticket, task) in actors.toMap()) {
                val agent = board.development.control(task) ?: continue
                if (agent.workflow?.ticket != ticket || step != null && ticket.step != step.id)
                    continue
                when {
                    stop -> agent.stop()
                    it.paused -> agent.pause()
                    else -> agent.resume()
                }
            }
        }
    }
}
