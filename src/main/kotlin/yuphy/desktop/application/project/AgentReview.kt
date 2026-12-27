// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import com.google.gson.Gson
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean
import yuphy.desktop.application.git.WorkTask
import yuphy.desktop.common.tr
import yuphy.desktop.common.writeAtomically
import yuphy.engine.llm.LlmException

internal class ReviewPreview(
    val trial: TrialResult,
    val reviewer: Reviewer,
    val evidence: CandidateEvidence,
) {
    private val expires = Instant.now().plusSeconds(300)
    private val sent = AtomicBoolean()

    fun consume() = Instant.now().isBefore(expires) && sent.compareAndSet(false, true)
}

internal enum class ReviewState {
    COMPLETE,
    FAILED,
    STALE,
}

internal enum class ReviewIssue {
    CANCELLED,
    INVALID,
    PROVIDER,
    INTERRUPTED;

    fun label() =
        when (this) {
            CANCELLED -> tr("Request cancelled.", "Запрос отменён.")
            INVALID ->
                tr(
                    "The model response was incomplete, unsafe or invalid.",
                    "Ответ модели неполный, небезопасный или неверного формата.",
                )
            PROVIDER -> tr("Check the model and its connection.", "Проверьте модель и подключение.")
            INTERRUPTED -> tr("Request interrupted.", "Запрос прерван.")
        }
}

internal data class ReviewNote(val finding: Finding, val line: ReviewLine) {
    fun location() =
        line.path + ":" + line.number + if (line.removed) tr(" (removed)", " (удалено)") else ""

    fun quote(commit: String) =
        tr("Agent suggestion for ", "Предположение агента для ") +
            commit.take(12) +
            " · " +
            location() +
            "\n" +
            finding.kind.label() +
            " — " +
            finding.why +
            "\n" +
            finding.recommendation
}

internal data class ReviewReport(
    val trial: String,
    val commit: String,
    val tree: String,
    val target: String,
    val checks: String?,
    val digest: String,
    val reviewer: String,
    val model: String,
    val time: String,
    val withheld: Int,
    val state: ReviewState,
    val notes: List<ReviewNote> = emptyList(),
    val issue: ReviewIssue? = null,
) {
    fun matches(run: TrialResult) =
        run.id == trial &&
            run.candidate?.commit == commit &&
            run.candidate?.tree == tree &&
            run.plan.target.head == target &&
            run.checks?.id == checks

    fun stale() = copy(state = ReviewState.STALE, notes = emptyList())
}

/**
 * An advisory report cannot change the trial or grant a gate ticket. Never persist the prompt or
 * raw reply.
 */
internal class AgentReview(private val service: TrialIntegration) {
    private val app = service.app
    private val storage = service.storage
    private val file = storage.reviewFile
    private val cancel = service.token
    private val outdated
        get() =
            tr(
                "Review is out of date. Refresh the candidate.",
                "Ревью устарело. Обновите кандидат.",
            )

    private val unavailable
        get() =
            tr(
                "Review not performed. Check the reviewer and model.",
                "Ревью не выполнено. Проверьте ревьюера и модель.",
            )

    private fun collect(run: TrialResult, privacy: ReviewPrivacy): CandidateEvidence {
        check(app.gitEnabled(app.projects.describe(service.origin))) { outdated }
        service.verifyCandidate(run)
        val evidence = CandidateDiff(service, privacy).collect(run)
        cancel.check()
        return evidence
    }

    fun preview(run: TrialResult, reviewer: Reviewer): ReviewPreview =
        storage.exclusive {
            val privacy = ReviewPrivacy(app)
            check(
                reviewer in app.settings.value.reviewersForTrial() &&
                    reviewer.label.length <= 600 &&
                    privacy.safe(reviewer.label) &&
                    privacy.safe(reviewer.model) &&
                    reviewer.role.instructions().length <= 4000 &&
                    privacy.safe(reviewer.instructions())
            ) {
                unavailable
            }
            ReviewPreview(run, reviewer, collect(run, privacy))
        }

    private fun save(report: ReviewReport): ReviewReport {
        check(Files.notExists(file, NOFOLLOW_LINKS) || Files.isRegularFile(file, NOFOLLOW_LINKS)) {
            unavailable
        }
        writeAtomically(file, Gson().toJson(report))
        return report
    }

    fun run(preview: ReviewPreview, confirmed: Boolean): ReviewReport =
        storage.exclusive {
            check(confirmed && preview.consume()) { outdated }
            val trial = preview.trial
            val candidate = checkNotNull(trial.candidate)
            val evidence = preview.evidence
            val reviewer = preview.reviewer
            val privacy = ReviewPrivacy(app)
            check(collect(trial, privacy) == evidence) { outdated }
            check(
                privacy.safe(reviewer.instructions()) &&
                    privacy.safe(reviewer.label) &&
                    privacy.safe(reviewer.model)
            ) {
                unavailable
            }
            val before =
                ReviewReport(
                    trial.id,
                    candidate.commit,
                    candidate.tree,
                    trial.plan.target.head,
                    trial.checks?.id,
                    evidence.digest,
                    reviewer.label,
                    reviewer.model,
                    Instant.now().toString(),
                    evidence.withheld,
                    ReviewState.FAILED,
                )
            // If the app stops mid-request, an earlier successful report must not stand in for this
            // attempt.
            save(before.copy(issue = ReviewIssue.INTERRUPTED))
            val notes =
                try {
                    reviewer.ask(app, evidence, privacy, cancel).map {
                        ReviewNote(it, evidence.lines[it.ref - 1])
                    }
                } catch (e: Exception) {
                    // Provider errors may echo private headers or payloads. Only the failed state
                    // is public.
                    val issue =
                        when {
                            cancel.isCancelled -> ReviewIssue.CANCELLED
                            e is LlmException ||
                                reviewer !in app.settings.value.reviewersForTrial() ->
                                ReviewIssue.PROVIDER
                            else -> ReviewIssue.INVALID
                        }
                    return@exclusive save(before.copy(issue = issue))
                }
            val current =
                try {
                    collect(trial, ReviewPrivacy(app)) == evidence
                } catch (e: Exception) {
                    // The checkout or permission can have changed during a long call.
                    false
                }
            if (cancel.isCancelled)
                return@exclusive save(before.copy(issue = ReviewIssue.CANCELLED))
            if (!current) return@exclusive save(before.stale())
            save(before.copy(state = ReviewState.COMPLETE, notes = notes))
        }

    private fun read(run: TrialResult): ReviewReport? {
        if (Files.notExists(file, NOFOLLOW_LINKS)) return null
        check(Files.isRegularFile(file, NOFOLLOW_LINKS) && Files.size(file) < 256000) {
            unavailable
        }
        val report = Gson().fromJson(Files.readString(file), ReviewReport::class.java)
        val privacy = ReviewPrivacy(app)
        check(
            report.state in ReviewState.entries &&
                report.notes.size <= 7 &&
                report.commit.matches(Regex("[0-9a-f]{40}([0-9a-f]{24})?")) &&
                report.digest.matches(Regex("[0-9a-f]{64}")) &&
                privacy.safe(report.reviewer) &&
                privacy.safe(report.model) &&
                Instant.parse(report.time).toString() == report.time
        ) {
            unavailable
        }
        if (!report.matches(run)) return report.stale()
        if (report.state != ReviewState.COMPLETE) return report.copy(notes = emptyList())
        val evidence =
            try {
                collect(run, privacy)
            } catch (e: Exception) {
                // A missing worktree or revoked consent cannot support current advice.
                return report.stale()
            }
        if (
            report.digest != evidence.digest ||
                report.notes.any {
                    !it.finding.valid(evidence.lines, privacy) ||
                        it.line != evidence.lines[it.finding.ref - 1]
                }
        )
            return report.stale()
        return report
    }

    fun latest(run: TrialResult): ReviewReport? =
        storage.exclusive {
            try {
                read(run)
            } catch (e: Exception) {
                throw IllegalStateException(unavailable)
            }
        }

    fun draft(run: TrialResult, report: ReviewReport, note: ReviewNote, task: WorkTask): String =
        storage.exclusive {
            check(
                report.state == ReviewState.COMPLETE &&
                    report.matches(run) &&
                    note in report.notes &&
                    task.id in note.line.tasks &&
                    task.origin == service.origin &&
                    service.git.read(task.id) == task &&
                    read(run) == report
            ) {
                outdated
            }
            cancel.check()
            note.quote(report.commit)
        }
}
