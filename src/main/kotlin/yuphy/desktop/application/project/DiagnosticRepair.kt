// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import yuphy.desktop.common.tr
import yuphy.desktop.domain.spec.Control
import yuphy.engine.llm.RequestBudget

/**
 * A single manually advanced step. The engine cannot invoke tools or continue it on its own. The
 * same parent budget is charged at transport reservation, even if no reply arrives.
 */
internal class DiagnosticRepair(
    session: EditSession,
    private val original: EditOffer,
    input: Procedure,
    private val limits: RepairLimits = RepairLimits(),
    private val clock: () -> Long = System::nanoTime,
) {
    private val request = session.request
    private val app = session.app
    private val plan = original.plan
    private val base = original.base
    private val path = original.paths.singleOrNull()
    private val limit = minOf(limits.sends, plan.route.limit)
    private val baseline = WorkingCheck.prepare(session, input, true)
    val procedure = baseline.procedure
    private val budget =
        RequestBudget.planned(plan.profile, limit, Long.MAX_VALUE) { !stopped.get() && spare() > 0 }
    private val stopped = AtomicBoolean()
    private val running = AtomicBoolean()
    private val finished = AtomicBoolean()
    private val versions = mutableSetOf<String>()
    private val history = mutableListOf<RepairStep>()
    private val reasons = mutableSetOf<String>()
    private var remaining = limits.nanos
    private var started = 0L

    private fun spare() =
        remaining - (clock() - started) - TimeUnit.SECONDS.toNanos(procedure.seconds.toLong())

    private var sent: Long? = 0
    private var commands = 0
    private var repairs = 0
    private var formats = 0
    private var pasted = 0
    private var comparable = true
    private var observed: Observation? = null
    private var changes = 0
    private var receipt: EditReceipt? = null
    private var result: WorkingResult? = null
    private var failure: WorkingNote? = null
    private var pending: WorkingCheck? = null
    private var proposal: EditProposal? = null
    private var phase = RepairPhase.CHECK
    private var message = ""
    var offer = original
        private set

    init {
        check(
            plan.route.edit &&
                plan.route.terminal &&
                plan.route.control == Control.GUIDED &&
                !original.spent &&
                original.correction == null &&
                path == request.scope.path &&
                original.envelope.format == EditFormat.MARKERS &&
                !original.envelope.blocks.single().before.contains('\n') &&
                "{run}" in procedure.command &&
                request.access.mayEdit() &&
                request.access.mayRun()
        ) {
            repairScope
        }
        original.recheck(session)
        versions.add(image(session).stamp.digest)
    }

    fun snapshot() =
        RepairSummary(
            if (stopped.get()) RepairPhase.DONE else phase,
            limit - budget.remaining(),
            limit,
            commands,
            sent,
            TimeUnit.NANOSECONDS.toMillis(limits.nanos - remaining),
            changes,
            history.toList(),
            message,
            repairs,
            formats,
            pasted,
            if (request.options.rate > 0) sent?.let { request.options.cost(it) } else null,
        )

    fun takeResult(): RepairSummary? =
        if (stopped.get() && !running.get() && finished.compareAndSet(false, true)) {
            val sample = plan.comparison
            if (
                sample != null &&
                    !request.choice.tools &&
                    comparable &&
                    pasted == 0 &&
                    budget.remaining() < limit
            ) {
                request.learning?.record(sample, sessionTask, observed)
            }
            snapshot()
        } else null

    private val sessionTask = request.version.task.id

    fun stop(
        reason: String =
            tr(
                "Stopped. Compare saved files before continuing.",
                "Остановлено. Перед продолжением сверьте сохранённые файлы.",
            )
    ) {
        if (stopped.compareAndSet(false, true)) message = reason
    }

    private fun image(session: EditSession) =
        EditTree(app, session.task, session.cancel).image(checkNotNull(path))

    private fun checkTime() {
        check(spare() > 0 && commands < limits.commands) { repairLimit }
    }

    private inline fun <T> action(session: EditSession, expected: RepairPhase, work: () -> T): T {
        check(running.compareAndSet(false, true)) { staleEdit }
        val start = clock()
        started = start
        val active = AtomicBoolean(true)
        try {
            check(
                !stopped.get() &&
                    phase == expected &&
                    session.app === app &&
                    session.request == request &&
                    session.active(plan)
            ) {
                staleEdit
            }
            check(remaining > 0) { repairLimit }
            val cancellation = session.cancel
            CompletableFuture.delayedExecutor(remaining, TimeUnit.NANOSECONDS).execute {
                if (active.compareAndSet(true, false)) cancellation.cancel()
            }
            val value = work()
            if (clock() - start >= remaining) stop(repairLimit)
            else if (session.cancel.isCancelled) stop()
            return value
        } catch (problem: Exception) {
            if (phase != RepairPhase.FORMAT || expected != RepairPhase.SEND) {
                when (problem.message) {
                    noProgress -> stop(noProgress)
                    repairLimit -> stop(repairLimit)
                    staleCheck,
                    staleEdit -> stop(staleCheck)
                    else -> stop()
                }
            }
            throw problem
        } finally {
            active.set(false)
            remaining = (remaining - (clock() - start)).coerceAtLeast(0L)
            running.set(false)
        }
    }

    private fun verifyInstalled(session: EditSession) {
        val last = receipt
        if (last == null) {
            original.recheck(session)
            return
        }
        val record = last.records.single()
        val tree = EditTree(app, session.task, session.cancel)
        tree.verify(base, request.access, setOf(record.original.path))
        check(
            image(session).stamp ==
                record.original.copy(id = record.installed, digest = record.expected) &&
                EditLedger(app, session.task, session.cancel, session.current).inspect()?.receipt ==
                    last
        ) {
            staleEdit
        }
    }

    fun preview(session: EditSession): WorkingCheck =
        action(session, RepairPhase.CHECK) {
            checkTime()
            verifyInstalled(session)
            val next = if (changes == 0) baseline else WorkingCheck.prepare(session, procedure)
            val now = next.version
            val first = baseline.version
            check(
                pending == null &&
                    first.head == base.head &&
                    first.index == base.index &&
                    first.copy(inputs = now.inputs, outputs = now.outputs, clean = now.clean) ==
                        now &&
                    WorkingTree(session).snapshot(procedure) == now
            ) {
                staleCheck
            }
            pending = next
            next
        }

    fun run(session: EditSession, review: WorkingCheck, confirmed: Boolean): WorkingResult =
        action(session, RepairPhase.CHECK) {
            check(pending === review && confirmed) { checkDenied }
            pending = null
            checkTime()
            verifyInstalled(session)
            val checked =
                review.run(session, true) {
                    check(!stopped.get() && spare() > 0) { repairLimit }
                    commands++
                }
            result = checked
            history.add(
                RepairStep(
                    checked.version.inputs,
                    checked.finding,
                    checked.command.exitCode,
                    checked.tests.filterValues { it.state == TestSignal.FAILED },
                )
            )
            if (!checked.verified || !session.active(plan)) {
                stop(staleCheck)
                return@action checked
            }
            verifyInstalled(session)
            val note = WorkingCheck.note(session, procedure, checked)
            val cause = note?.failureKey(checked.command.output)
            val previous = failure
            failure = note
            if (changes > 0 && observed != Observation.FORMAT) {
                observed =
                    when {
                        note == null -> null
                        note.problem == WorkingFinding.PASSED -> Observation.PASSED
                        cause != null && cause in reasons -> Observation.REPEATED
                        cause != null && repairs == limits.corrections -> Observation.FAILED
                        else -> null
                    }
            }
            when {
                note == null -> stop(staleCheck)
                checked.finding == WorkingFinding.PASSED ->
                    stop(
                        if (changes == 0)
                            tr(
                                "Baseline passed. No repair needed.",
                                "Исходная проверка пройдена. Исправление не требуется.",
                            )
                        else
                            tr(
                                "Tests passed on the last snapshot. Review the diff and commit manually.",
                                "На последнем снимке тесты прошли. Сверьте изменения и сделайте коммит вручную.",
                            )
                    )
                cause == null || note.address != path ->
                    stop(
                        tr(
                            "No confirmed, actionable failure. Check the run manually.",
                            "Нет подтверждённой ошибки для исправления. Проверьте запуск вручную.",
                        )
                    )
                !reasons.add(cause) ||
                    changes > 1 &&
                        previous?.problem == WorkingFinding.TEST &&
                        note.problem == WorkingFinding.COMPILER -> stop(noProgress)
                commands >= limits.commands ||
                    budget.remaining() <= 0 ||
                    request.options.exhausted(sent) -> stop(repairLimit)
                changes == 0 -> phase = RepairPhase.SEND
                repairs >= limits.corrections -> stop(repairLimit)
                else -> phase = RepairPhase.NEXT
            }
            checked
        }

    private fun currentEvidence(session: EditSession) {
        checkTime()
        check(
            !stopped.get() &&
                result?.let { WorkingCheck.note(session, procedure, it) } == failure &&
                failure != null
        ) {
            staleCheck
        }
        verifyInstalled(session)
        checkTime()
    }

    fun next(session: EditSession, format: Boolean): EditOffer =
        action(session, if (format) RepairPhase.FORMAT else RepairPhase.NEXT) {
            currentEvidence(session)
            check(budget.remaining() > 0 && !request.options.exhausted(sent)) { repairLimit }
            if (format) {
                check(formats == 0 && offer.badFormat) { repairLimit }
                formats++
                offer = offer.fresh()
            } else {
                check(repairs < limits.corrections) { repairLimit }
                repairs++
                offer =
                    RepairInput(
                            checkNotNull(receipt),
                            checkNotNull(failure),
                            checkNotNull(result),
                            procedure,
                        )
                        .offer(session, original)
            }
            phase = RepairPhase.SEND
            offer
        }

    fun submit(session: EditSession, shown: EditOffer, text: String?): EditProposal =
        action(session, RepairPhase.SEND) {
            check(shown === offer) { staleEdit }
            currentEvidence(session)
            val projected = sent?.let { it + (offer.bytes + 2) / 3 + plan.budget.reply }
            check(budget.remaining() > 0 && !request.options.exhausted(projected)) { repairLimit }
            if (text != null) pasted++
            val change =
                try {
                    offer.submit(session, text, budget)
                } catch (problem: IllegalStateException) {
                    if (offer.badFormat) observed = Observation.FORMAT
                    if (
                        formats == 0 &&
                            offer.badFormat &&
                            budget.remaining() > 0 &&
                            session.active(plan)
                    )
                        phase = RepairPhase.FORMAT
                    throw problem
                } finally {
                    if (!offer.modelConfirmed) comparable = false
                    if (offer.calls > 0)
                        sent = sent?.let { prior -> offer.usage?.let { prior + it } }
                }
            if (change.checkedLine().digest in versions) {
                observed = Observation.REPEATED
                error(noProgress)
            }
            currentEvidence(session)
            phase = RepairPhase.REVIEW
            proposal = change
            change
        }

    fun apply(session: EditSession, shown: EditProposal, diff: String): EditReport =
        action(session, RepairPhase.REVIEW) {
            check(shown === proposal) { staleEdit }
            currentEvidence(session)
            check(versions.add(shown.checkedLine().digest)) { noProgress }
            proposal = null
            // Keep the command reserve through the last checked rename, including slow Git
            // revalidation.
            val guarded =
                EditSession(app, request, session.progress, session.cancel) {
                    val current = session.current()
                    if (spare() <= 0) stop(repairLimit)
                    current && !stopped.get()
                }
            val report = shown.apply(guarded, diff)
            if (report.message != null || report.states.values.single() != EditState.CHANGED) {
                stop(staleEdit)
            } else {
                changes++
                receipt = report.receipt
                phase = RepairPhase.CHECK
            }
            report
        }
}
