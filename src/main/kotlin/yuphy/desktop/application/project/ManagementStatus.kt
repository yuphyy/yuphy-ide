// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.time.Duration
import java.time.Instant
import yuphy.desktop.domain.git.*
import yuphy.desktop.domain.spec.*

/**
 * Read-only observations. No prompts, proof text, tool arguments or commands in this projection.
 */
internal data class CriterionState(
    val id: String,
    val integration: Boolean,
    val required: Boolean,
    val method: Method,
    val status: Status,
    val manual: Status?,
    val review: Status?,
    val test: Status?,
    val hasCommand: Boolean = false,
)

internal data class Evidence(
    val key: String,
    val number: Int,
    val time: String,
    val head: String,
    val stamp: String,
    val criteria: List<CriterionState>,
    val candidate: String?,
) {
    val pending
        get() = criteria.filter { it.required && it.status != Status.PASS }

    val needsManual
        get() =
            pending.any {
                it.method in listOf(Method.COMBINED, Method.MANUAL) && it.manual != Status.PASS
            }

    val integrated
        get() = criteria.any { it.required && it.integration }

    fun needsReviewer(integration: Boolean): Boolean {
        if (integration && candidate == null) return false
        val scope = pending.filter { it.integration == integration }
        return scope.none {
            it.method in listOf(Method.TEST, Method.COMBINED) && it.test != Status.PASS
        } &&
            scope.any {
                it.method in listOf(Method.REVIEW, Method.COMBINED) && it.review != Status.PASS
            }
    }
}

internal fun Matrix.evidence() =
    Evidence(
        revision.key,
        revision.number,
        revision.time,
        head,
        stamp,
        rows.map {
            CriterionState(
                it.criterion.id,
                it.criterion.integration,
                it.criterion.required,
                it.criterion.method,
                it.status,
                it.manual?.status,
                it.review?.status,
                it.test?.status,
                it.criterion.command.isNotBlank(),
            )
        },
        run?.id,
    )

internal data class RemoteSignal(
    val number: Int,
    val state: PullState,
    val ci: CheckState,
    val humanReview: String?,
    val updated: String?,
    val verified: Boolean,
)

/**
 * A receipt survives offline. Only PR Center can attest a server observation for this exact head.
 */
internal fun TaskRow.remoteSignals(
    cache: List<PullRequest>,
    snapshot: PullSnapshot?,
    unavailable: Boolean,
): List<RemoteSignal> =
    pulls
        .filter { it.belongsTo(task) }
        .distinctBy { it.revision.repo to it.revision.number }
        .map { link ->
            val current =
                cache
                    .firstOrNull { link.matches(it) }
                    ?.takeIf {
                        !unavailable &&
                            !link.stale &&
                            problem == null &&
                            it.revision == link.revision &&
                            head == it.revision.head &&
                            snapshot?.job(it)?.job == task
                    }
            RemoteSignal(
                link.revision.number,
                current?.state ?: link.state,
                current?.ci ?: CheckState.UNKNOWN,
                current?.review,
                current?.updated,
                current != null,
            )
        }

internal data class RunStatus(
    val version: String,
    val step: Turn,
    val actor: RunAssignment?,
    val options: Automation,
    val tokens: Long?,
    val blockedSeconds: Long?,
) {
    val estimate
        get() = tokens?.takeIf { options.rate > 0 }?.let(options::cost)

    val tokensLeft
        get() =
            tokens?.takeIf { options.tokens > 0 }?.let { (options.tokens - it).coerceAtLeast(0) }

    val moneyLeft
        get() =
            estimate
                ?.takeIf { options.budget > 0 }
                ?.let { (options.budget - it).coerceAtLeast(0.0) }
}

/** A late delivery cannot revive a completed run. An interrupted run is never replayed. */
internal fun Development.observation(live: Boolean, now: Instant = Instant.now()): RunStatus? {
    val events = turns.distinct()
    val last = events.firstOrNull { !it.stage.running } ?: events.lastOrNull() ?: return null
    val current = if (last.stage.running && !live) last.copy(stage = Stage.INTERRUPTED) else last
    val calls = events.takeWhile { it.stage.running }.filter { it.model.isNotEmpty() }
    val total =
        calls
            .takeIf { it.isNotEmpty() && it.all { t -> (t.tokens ?: -1) >= 0 } }
            ?.let {
                runCatching {
                        it.fold(0L) { sum, turn -> Math.addExact(sum, checkNotNull(turn.tokens)) }
                    }
                    .getOrNull()
            }
    val seconds =
        if (current.stage in listOf(Stage.DECISION, Stage.LIMIT, Stage.RETURN, Stage.CHECK))
            runCatching { Duration.between(Instant.parse(current.time), now).seconds }
                .getOrNull()
                ?.takeIf { it >= 0 }
        else null
    return RunStatus(version, current, assignment, options, total, seconds)
}

internal data class CandidateStatus(
    val run: TrialResult,
    val review: ReviewReport?,
    val proofs: Map<String, Evidence>,
) {
    fun matches(row: TaskRow, progress: TaskProgress, evidence: Evidence?): Boolean {
        val task = row.task
        return run.plan.repository == task.repository &&
            run.plan.common == task.common &&
            run.plan.sources.any {
                it.id == task.id &&
                    it.branch == task.branch &&
                    it.base == task.base &&
                    it.head == row.head &&
                    it.reply == progress.reply
            } &&
            run.plan.specifications?.get(task.id) == evidence?.key &&
            progress.reviewable
    }
}
