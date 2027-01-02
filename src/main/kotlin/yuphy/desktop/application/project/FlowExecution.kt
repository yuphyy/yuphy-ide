// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.time.Instant
import java.util.UUID
import yuphy.desktop.application.spec.fingerprint
import yuphy.desktop.common.tr
import yuphy.desktop.domain.spec.*

internal fun flowTime() = Instant.now().toString()

internal fun flowId() = UUID.randomUUID().toString()

internal data class FlowSnapshot(
    val graph: Workflow,
    val tasks: Map<String, FlowTask>,
    val readings: Map<Int, FlowReading>,
    val trial: TrialResult?,
) {
    fun current(run: FlowRun, step: FlowStep) =
        step.tasks.all { task ->
            val pin = run.graph.pins.single { it.task == task }
            val actual = graph.pins.single { it.task == task }
            pin.copy(head = run.head(task)) == actual
        }
}

// Read evidence in topological order. An invalid parent also invalidates past human decisions.
internal fun FlowRun.recheck(snapshot: FlowSnapshot): FlowRun {
    if (closed) return this
    check(graph.copy(pins = snapshot.graph.pins) == snapshot.graph) { flowChanged }
    var next = this
    val pending = graph.steps.toMutableList()
    val done = mutableSetOf<Int>()
    while (pending.isNotEmpty()) {
        val step = pending.first { done.containsAll(it.after) }
        pending.remove(step)
        done.add(step.id)
        val event = next.last(step.id)
        if (
            event?.phase in
                listOf(FlowPhase.RUNNING, FlowPhase.CANCELLED, FlowPhase.UNKNOWN, FlowPhase.BLOCKED)
        )
            continue
        val reading = snapshot.readings[step.id]
        val invalid =
            !snapshot.current(next, step) ||
                event?.phase == FlowPhase.COMPLETED &&
                    (reading?.phase != FlowPhase.COMPLETED ||
                        reading.proof != event.proof ||
                        step.after.any { next.last(it)?.phase != FlowPhase.COMPLETED })
        if (invalid)
            next =
                next.append(FlowEvent(step.id, FlowPhase.BLOCKED, FlowReason.CHANGED, flowTime()))
    }
    return next
}

internal fun FlowRun.read(step: FlowStep, reading: FlowReading): FlowRun {
    check(!step.kind.effect && step.kind != StepKind.DECISION)
    check(state(step.id).first in listOf(FlowPhase.READY, FlowPhase.WAITING))
    val next = FlowEvent(step.id, reading.phase, reading.reason, flowTime(), proof = reading.proof)
    return if (last(step.id)?.copy(time = next.time) == next) this else append(next)
}

internal fun FlowRun.decide(step: FlowStep, agree: Boolean, reading: FlowReading): FlowRun {
    check(step.kind == StepKind.DECISION && state(step.id).first == FlowPhase.WAITING)
    check(!agree || reading.phase == FlowPhase.COMPLETED) {
        tr(
            "Check uncommitted files before deciding.",
            "Перед решением проверьте незакоммиченные файлы.",
        )
    }
    return append(
        FlowEvent(
            step.id,
            if (agree) FlowPhase.COMPLETED else FlowPhase.FAILED,
            if (agree) FlowReason.RESULT else FlowReason.DECLINED,
            flowTime(),
            proof = reading.proof,
        )
    )
}

internal fun FlowRun.retry(step: FlowStep): FlowRun {
    val result = last(step.id)
    check(
        !paused &&
            result?.phase == FlowPhase.FAILED &&
            (!step.kind.effect || step.kind == StepKind.COMMAND && result.exit != null)
    )
    return append(FlowEvent(step.id, FlowPhase.READY, FlowReason.NONE, flowTime()))
}

internal fun FlowRun.control(action: FlowReason): FlowRun {
    val phase =
        when (action) {
            FlowReason.PAUSE -> {
                check(!paused)
                FlowPhase.WAITING
            }
            FlowReason.RESUME -> {
                check(paused)
                FlowPhase.READY
            }
            FlowReason.STOPPED -> FlowPhase.CANCELLED
            FlowReason.FINISH ->
                if (graph.steps.all { last(it.id)?.phase == FlowPhase.COMPLETED })
                    FlowPhase.COMPLETED
                else FlowPhase.CANCELLED
            else -> error(flowChanged)
        }
    val run =
        if (action in listOf(FlowReason.STOPPED, FlowReason.FINISH)) interrupt(flowTime()) else this
    return run.append(
        FlowEvent(
            0,
            phase,
            if (action == FlowReason.STOPPED) FlowReason.FINISH else action,
            flowTime(),
        )
    )
}

internal fun FlowRun.cancelStep(step: FlowStep): FlowRun {
    val prior = last(step.id)
    check(prior?.phase !in listOf(FlowPhase.COMPLETED, FlowPhase.UNKNOWN, FlowPhase.CANCELLED))
    val active = prior?.phase == FlowPhase.RUNNING
    return append(
        FlowEvent(
            step.id,
            if (active) FlowPhase.UNKNOWN else FlowPhase.CANCELLED,
            FlowReason.STOPPED,
            flowTime(),
            attempt = prior?.attempt.orEmpty(),
            tokens = if (active && step.kind == StepKind.AGENT) null else 0,
        )
    )
}

internal data class FlowTicket(val run: String, val step: Int, val attempt: String) {
    fun unknown() =
        FlowEvent(
            step,
            FlowPhase.UNKNOWN,
            FlowReason.INTERRUPTED,
            flowTime(),
            attempt,
            tokens = null,
        )

    fun command(reading: FlowReading): FlowEvent {
        if (reading.exit == null || reading.phase !in listOf(FlowPhase.COMPLETED, FlowPhase.FAILED))
            return unknown().copy(tokens = 0)
        return FlowEvent(
            step,
            reading.phase,
            reading.reason,
            flowTime(),
            attempt,
            reading.proof,
            exit = reading.exit,
        )
    }

    fun agent(result: Development?, version: String): FlowEvent {
        if (
            result == null ||
                result.version != version ||
                result.turns.isEmpty() ||
                result.last.stage.running
        )
            return unknown()
        val success =
            result.last.stage in listOf(Stage.READY, Stage.CHECK) &&
                result.turns.any { it.model.isNotEmpty() && it.stage == Stage.WORK }
        if (result.last.stage in listOf(Stage.STOPPED, Stage.INTERRUPTED, Stage.ERROR))
            return unknown()
        return FlowEvent(
            step,
            if (success) FlowPhase.COMPLETED else FlowPhase.FAILED,
            if (success) FlowReason.EXECUTOR else FlowReason.REJECTED,
            flowTime(),
            attempt,
            fingerprint(result),
            if (success) result.last.head else "",
            result.usage,
        )
    }
}
