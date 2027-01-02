// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.spec

import yuphy.desktop.common.tr

internal enum class StepKind {
    AGENT,
    COMMAND,
    CRITERION,
    REVIEW,
    INTEGRATION,
    CI,
    PULL,
    DECISION;

    val effect
        get() = this == AGENT || this == COMMAND

    val criterion
        get() = this == COMMAND || this == CRITERION || this == REVIEW

    val remote
        get() = this == CI || this == PULL

    fun label() =
        when (this) {
            AGENT -> tr("Develop from spec", "Разработка по ТЗ")
            COMMAND -> tr("Run approved test", "Команда из ТЗ")
            CRITERION -> tr("Verify criterion", "Критерий ТЗ")
            REVIEW -> tr("Read reviewer verdict", "Результат ревью")
            INTEGRATION -> tr("Candidate tests", "Проверки кандидата")
            CI -> tr("PR checks", "Проверки PR")
            PULL -> tr("Merged PR", "Слияние PR")
            DECISION -> tr("Human decision", "Решение человека")
        }
}

internal enum class FlowPhase {
    PENDING,
    READY,
    RUNNING,
    BLOCKED,
    WAITING,
    FAILED,
    CANCELLED,
    COMPLETED,
    UNKNOWN;

    fun label() =
        when (this) {
            PENDING -> tr("Waiting for dependencies", "Ждёт предыдущих шагов")
            READY -> tr("Ready", "Можно начать")
            RUNNING -> tr("Running", "Выполняется")
            BLOCKED -> tr("Blocked", "Заблокировано")
            WAITING -> tr("Waiting", "Ожидание")
            FAILED -> tr("Failed", "Ошибка")
            CANCELLED -> tr("Cancelled", "Отменено")
            COMPLETED -> tr("Completed", "Завершено")
            UNKNOWN -> tr("Unknown outcome", "Исход неизвестен")
        }
}

internal enum class FlowReason {
    NONE,
    ACTIVE,
    PARENTS,
    LIMIT,
    ACCESS,
    CHANGED,
    UNAVAILABLE,
    UNCONFIRMED,
    DECLINED,
    STOPPED,
    INTERRUPTED,
    RESULT,
    EXECUTOR,
    REJECTED,
    PAUSE,
    RESUME,
    FINISH;

    fun label() =
        when (this) {
            NONE -> ""
            ACTIVE ->
                tr("The worktree or all slots are busy.", "Рабочая папка или все места заняты.")
            PARENTS -> tr("Check previous steps.", "Проверьте предыдущие шаги.")
            LIMIT -> tr("Limit reached or usage unknown.", "Лимит исчерпан или расход неизвестен.")
            ACCESS ->
                tr(
                    "Check access, assignment and capabilities.",
                    "Проверьте права, назначение и возможности.",
                )
            CHANGED ->
                tr(
                    "Inputs changed. Prepare a new run.",
                    "Данные изменились. Подготовьте новый запуск.",
                )
            UNAVAILABLE -> tr("Refresh and verify the source.", "Обновите и проверьте источник.")
            UNCONFIRMED -> tr("No current proof yet.", "Пока нет актуального подтверждения.")
            DECLINED -> tr("Declined by a person.", "Отклонено человеком.")
            STOPPED ->
                tr(
                    "Stopped. Check any effects already made.",
                    "Остановлено. Проверьте уже выполненные действия.",
                )
            INTERRUPTED ->
                tr(
                    "Check the task history. No automatic retry.",
                    "Сверьте историю задачи. Автоповтора нет.",
                )
            RESULT -> tr("Evidence matched.", "Подтверждение проверено.")
            EXECUTOR ->
                tr(
                    "Worker finished. Acceptance is separate.",
                    "Исполнитель закончил. Приёмка отдельно.",
                )
            REJECTED -> tr("Check the failed result.", "Проверьте неудачный результат.")
            PAUSE -> tr("Paused", "Приостановлено")
            RESUME -> tr("Resumed", "Продолжено")
            FINISH -> tr("Run closed", "Процесс закрыт")
        }
}

internal data class FlowStep(
    val id: Int,
    val kind: StepKind,
    val tasks: List<String>,
    val after: List<Int> = emptyList(),
    val criterion: String = "",
    val pull: Int = 0,
) {
    val task
        get() = tasks.first()
}

// Only stable identifiers, checksums and counters go to the journal. No executable payloads.
internal data class FlowPin(
    val task: String,
    val revision: String,
    val head: String,
    val identity: String,
)

internal data class Workflow(
    val project: String,
    val id: String,
    val steps: List<FlowStep>,
    val pins: List<FlowPin>,
    val parallel: Int = 2,
    val launches: Int = 8,
    val tokens: Long = 0,
    val schema: Int = 1,
) {
    fun validate() {
        require(schema == 1 && project.isNotBlank() && id.isNotBlank())
        require(
            steps.size in 1..24 &&
                parallel in 1..4 &&
                launches in 1..48 &&
                tokens in 0..1_000_000_000
        )
        val keys = pins.map { it.task }
        require(
            keys.distinct().size == pins.size && keys.toSet() == steps.flatMap { it.tasks }.toSet()
        )
        require(
            pins.all {
                it.task.isNotBlank() &&
                    it.revision.isNotBlank() &&
                    it.head.isNotBlank() &&
                    it.identity.isNotBlank()
            }
        )
        require(steps.map { it.id }.distinct().size == steps.size)
        val pending = steps.toMutableList()
        val done = mutableSetOf<Int>()
        while (pending.isNotEmpty()) {
            val step = requireNotNull(pending.firstOrNull { done.containsAll(it.after) })
            require(
                step.id > 0 &&
                    step.after.distinct() == step.after &&
                    step.tasks.distinct() == step.tasks
            )
            require(
                if (step.kind == StepKind.INTEGRATION) step.tasks.size in 2..12
                else step.tasks.size == 1
            )
            require(if (step.kind.remote) step.pull > 0 else step.pull == 0)
            require(
                if (step.kind.criterion) step.criterion.isNotBlank() else step.criterion.isEmpty()
            )
            pending.remove(step)
            done.add(step.id)
        }
    }

    fun step(number: Int) = steps.single { it.id == number }
}

// An attempt belongs to one step of one run. Finishing it twice is a no-op.
internal data class FlowEvent(
    val step: Int,
    val phase: FlowPhase,
    val reason: FlowReason,
    val time: String,
    val attempt: String = "",
    val proof: String = "",
    val head: String = "",
    val tokens: Long? = 0,
    val exit: Int? = null,
)

internal data class FlowRun(
    val graph: Workflow,
    val id: String,
    val started: String,
    val events: List<FlowEvent> = emptyList(),
) {
    val paused
        get() = events.lastOrNull { it.step == 0 }?.reason == FlowReason.PAUSE

    val closed
        get() = events.lastOrNull { it.step == 0 }?.reason == FlowReason.FINISH

    val launches
        get() = events.count { it.phase == FlowPhase.RUNNING }

    val active
        get() = graph.steps.filter { last(it.id)?.phase == FlowPhase.RUNNING }

    val tokens: Long?
        get() {
            var total = 0L
            for (event in events) {
                val usage = event.tokens ?: return null
                if (usage < 0 || usage > Long.MAX_VALUE - total) return null
                total += usage
            }
            return total
        }

    fun last(step: Int) = events.lastOrNull { it.step == step }

    fun head(task: String) =
        events.lastOrNull { it.head.isNotEmpty() && graph.step(it.step).task == task }?.head
            ?: graph.pins.single { it.task == task }.head

    fun state(number: Int): Pair<FlowPhase, FlowReason> {
        val step = graph.step(number)
        val event = last(number)
        if (event != null && event.phase !in listOf(FlowPhase.WAITING, FlowPhase.READY))
            return event.phase to event.reason
        if (closed) return FlowPhase.CANCELLED to FlowReason.STOPPED
        val seen = mutableSetOf<Int>()
        val pending = ArrayDeque(step.after)
        while (pending.isNotEmpty()) {
            val parent = pending.removeFirst()
            if (seen.add(parent)) pending.addAll(graph.step(parent).after)
        }
        val parents = seen.map { last(it)?.phase }
        if (
            parents.any {
                it in
                    listOf(
                        FlowPhase.FAILED,
                        FlowPhase.UNKNOWN,
                        FlowPhase.BLOCKED,
                        FlowPhase.CANCELLED,
                    )
            }
        )
            return FlowPhase.BLOCKED to FlowReason.PARENTS
        if (parents.any { it != FlowPhase.COMPLETED })
            return FlowPhase.PENDING to FlowReason.PARENTS
        if (paused) return FlowPhase.BLOCKED to FlowReason.PAUSE
        if (
            graph.steps.any {
                last(it.id)?.phase == FlowPhase.UNKNOWN && it.tasks.any(step.tasks::contains)
            }
        )
            return FlowPhase.BLOCKED to FlowReason.INTERRUPTED
        if (step.kind.effect && launches >= graph.launches)
            return FlowPhase.BLOCKED to FlowReason.LIMIT
        if (step.kind == StepKind.AGENT && graph.tokens > 0) {
            if (active.any { it.kind == StepKind.AGENT })
                return FlowPhase.BLOCKED to FlowReason.ACTIVE
            val usage = tokens
            if (usage == null || usage >= graph.tokens) return FlowPhase.BLOCKED to FlowReason.LIMIT
        }
        if (
            step.kind.effect && active.size >= graph.parallel ||
                active.any { it.tasks.any(step.tasks::contains) }
        )
            return FlowPhase.BLOCKED to FlowReason.ACTIVE
        if (event?.phase == FlowPhase.WAITING) return event.phase to event.reason
        return if (step.kind == StepKind.DECISION) FlowPhase.WAITING to FlowReason.NONE
        else FlowPhase.READY to FlowReason.NONE
    }

    fun append(event: FlowEvent): FlowRun {
        // Leave room to record every outstanding result, invalidate descendants and close.
        val terminal =
            event.phase in
                listOf(
                    FlowPhase.UNKNOWN,
                    FlowPhase.CANCELLED,
                    FlowPhase.COMPLETED,
                    FlowPhase.BLOCKED,
                    FlowPhase.FAILED,
                )
        check((events.size < 450 || terminal && events.size < 500) && !closed) {
            tr("Journal full. Close this run.", "Журнал заполнен. Завершите процесс.")
        }
        return copy(events = events + event)
    }

    fun reserve(number: Int, attempt: String, time: String): FlowRun {
        check(graph.step(number).kind.effect && state(number).first == FlowPhase.READY)
        check(attempt.isNotBlank() && events.none { it.attempt == attempt })
        return append(FlowEvent(number, FlowPhase.RUNNING, FlowReason.NONE, time, attempt))
    }

    fun finish(run: String, result: FlowEvent): FlowRun {
        val current = last(result.step)
        if (
            id != run ||
                closed ||
                current?.phase != FlowPhase.RUNNING ||
                current.attempt != result.attempt
        )
            return this
        require(
            result.phase in
                listOf(
                    FlowPhase.COMPLETED,
                    FlowPhase.FAILED,
                    FlowPhase.UNKNOWN,
                    FlowPhase.CANCELLED,
                )
        )
        require(result.phase != FlowPhase.COMPLETED || result.proof.isNotBlank())
        require(result.tokens == null || result.tokens >= 0)
        return append(result)
    }

    fun interrupt(time: String): FlowRun =
        active.fold(this) { run, step ->
            run.finish(
                id,
                FlowEvent(
                    step.id,
                    FlowPhase.UNKNOWN,
                    FlowReason.INTERRUPTED,
                    time,
                    last(step.id)!!.attempt,
                    tokens = if (step.kind == StepKind.AGENT) null else 0,
                ),
            )
        }
}
