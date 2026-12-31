// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.state

import androidx.compose.runtime.*
import yuphy.desktop.application.git.*
import yuphy.desktop.application.project.*
import yuphy.desktop.application.spec.Recipients
import yuphy.desktop.application.spec.changedSpec
import yuphy.desktop.domain.git.*
import yuphy.desktop.domain.spec.*
import yuphy.engine.common.Cancel

internal class DashboardDesk(private val app: App, private val board: TaskBoard) {
    var shown by mutableStateOf(false)
        private set

    var page by mutableIntStateOf(0)
    var dimension by mutableStateOf(Facet.STATUS)
    var filter by mutableStateOf<String?>(null)
    var candidate by mutableStateOf<CandidateStatus?>(null)
        private set

    var failed by mutableStateOf(false)
        private set

    private var reading: Cancel? = null
    private val invalid = mutableStateSetOf<String>()
    private val queued = mutableSetOf<String>()

    fun close() {
        shown = false
        if (board.jobs.size == 1 && board.dependencies.decisions.isEmpty()) board.overlaps.stop()
        candidate = null
        reading?.cancel()
        reading = null
        queued.clear()
        invalid.clear()
        failed = false
        page = 0
        filter = null
        dimension = Facet.STATUS
    }

    fun visible() =
        shown &&
            board.shown &&
            board.specs.editor == null &&
            board.planning.form == null &&
            !board.trials.shown &&
            board.review == null

    fun open() {
        if (board.repository == null || board.busy) return
        shown = true
        board.overlaps.watchSingle()
        if (board.jobs.isNotEmpty()) refresh(emptySet())
    }

    fun refresh(ids: Set<String>) {
        val owner = board.repository ?: return
        if (!shown || !board.shown) return
        queued.addAll(ids)
        invalid.addAll(ids)
        if (reading != null) return
        val requested = queued.toSet()
        queued.clear()
        val token = Cancel()
        reading = token
        app.background {
            val updates = runCatching {
                val trees = TaskTrees(app.services, token, localOnly = true)
                if (requested.isEmpty()) emptyList()
                else
                    TaskCatalog(app.services).rows(trees, owner, requested).map {
                        token.check()
                        it to board.specs.load(trees, it.task)
                    }
            }
            val last = runCatching {
                token.check()
                val service = TrialIntegration(app.services, owner, token)
                val run = service.latest() ?: return@runCatching null
                val proofs =
                    if (run.state == TrialState.READY && !run.plan.specifications.isNullOrEmpty())
                        service.matrices(run).associate { it.revision.task.id to it.evidence() }
                    else emptyMap()
                CandidateStatus(run, AgentReview(service).latest(run), proofs)
            }
            app.ui {
                if (reading !== token || !shown || !board.shown || board.repository != owner)
                    return@ui
                reading = null
                val data = updates.getOrNull().orEmpty()
                failed = updates.isFailure || last.isFailure || data.size != requested.size
                if (data.isNotEmpty()) {
                    board.refreshed(data)
                    invalid.removeAll(
                        data.map { it.first.task.id }.filterNot { it in queued }.toSet()
                    )
                }
                candidate = last.getOrNull()
                if (queued.isNotEmpty()) refresh(emptySet())
            }
        }
    }

    private val reviewers by derivedStateOf {
        app.settings.reviewersForTrial().associateBy { it.key }
    }

    fun cards(): List<DashboardCard> {
        val owner = board.repository ?: return emptyList()
        val center = app.projects.firstOrNull { it.base == owner }?.pulls
        val cache = listOfNotNull(center?.selected?.pull) + center?.rows.orEmpty()
        val report = board.dependencyReport()
        val settings = app.settings
        val jobs = board.jobs.associateBy { it.task.id }
        val saved = candidate
        val consistent =
            saved != null &&
                saved.run.state in listOf(TrialState.READY, TrialState.ACCEPTED) &&
                saved.run.plan.sources.all { source ->
                    val row = jobs[source.id] ?: return@all false
                    val info = board.specs.info[source.id]
                    source.id !in invalid &&
                        info?.dirty != true &&
                        saved.matches(row, board.progress(row), info?.evidence) &&
                        report.outcome(source.id) == TaskOutcome.ACCEPTED
                }
        return board.planning.rows().mapNotNull { (id, row) ->
            val job = row?.task
            val plan = board.dependencies.plans[id]
            if (
                job != null && job.origin != owner ||
                    plan != null && plan.project != board.planning.project
            )
                return@mapNotNull null
            val info = board.specs.info[id]
            val progress = row?.let(board::progress)
            val active = job?.let { board.development.busy(it) } == true
            val latest = job?.let { board.development.latest[it] }
            val run = (latest ?: row?.session)?.observation(active)
            val outdated =
                job != null &&
                    (id in invalid ||
                        job in board.overlaps.report?.unknown.orEmpty() ||
                        row.problem != null ||
                        row.head == null ||
                        info == null ||
                        info.outline == null && !info.preliminary ||
                        info.dirty ||
                        info.evidence?.let { it.head != row.head } == true)
            val trial = saved?.takeIf { value -> value.run.plan.sources.any { it.id == id } }
            val valid = trial != null && consistent && !outdated
            val evidence = trial?.proofs?.get(id)?.takeIf { valid } ?: info?.evidence
            val assigned = plan?.staffing
            val roles = assigned?.recipients ?: info?.preferences?.recipients ?: Recipients()
            val worker = info?.outline?.worker?.ifBlank { roles.worker } ?: roles.worker
            val reviewer = info?.outline?.reviewer?.ifBlank { roles.reviewer } ?: roles.reviewer
            val staffIssue =
                assigned != null &&
                    (!assigned.current(settings) ||
                        info?.outline?.let { !assigned.fits(it) } == true)
            val status = report.outcome(id)
            val review =
                if (
                    evidence != null &&
                        !outdated &&
                        !staffIssue &&
                        !active &&
                        progress?.reviewable == true &&
                        status !in
                            listOf(
                                TaskOutcome.BROKEN,
                                TaskOutcome.BLOCKED,
                                TaskOutcome.ARCHIVED,
                                TaskOutcome.CHECKING,
                            ) &&
                        (evidence.needsReviewer(false) || evidence.needsReviewer(true))
                )
                    reviewers[reviewer]?.takeUnless {
                        val key = it.connection.id + "/" + it.model
                        key == worker || key == run?.actor?.worker
                    }
                else null
            val team = info?.outline?.team?.ifBlank { roles.team } ?: roles.team
            DashboardCard(
                id,
                job?.let(board::name) ?: plan?.title.orEmpty(),
                plan,
                row,
                status,
                progress,
                report.links[id].orEmpty(),
                report.links[id].orEmpty().filter {
                    report.outcome(it.predecessor) != TaskOutcome.ACCEPTED
                },
                info,
                evidence,
                run,
                job?.let { board.development.control(it)?.paused } == true,
                staffIssue,
                team,
                worker,
                row?.remoteSignals(
                        cache,
                        center?.snapshot,
                        outdated || center == null || center.busy || center.problem != null,
                    )
                    .orEmpty(),
                trial,
                valid,
                review,
                outdated,
            )
        }
    }

    fun criteria(card: DashboardCard) {
        val job = card.row?.task ?: return
        val trial =
            card.candidate?.run?.takeIf {
                card.validTrial && it.state == TrialState.READY && it.id == card.evidence?.candidate
            }
        board.specs.open(job, if (card.evidence == null) SpecTab.EDITOR else SpecTab.CHECKS, trial)
    }

    fun preview(card: DashboardCard) {
        val model = card.reviewer ?: return
        val expected = card.evidence ?: return
        val job = card.row?.task ?: return
        val trial =
            card.candidate?.run?.takeIf {
                expected.candidate != null && !expected.needsReviewer(false)
            }
        board.specs.open(job, SpecTab.REVIEW, trial) { editor ->
            val now = editor.matrix
            if (
                now == null ||
                    now.dirty ||
                    now.revision.key != expected.key ||
                    now.head != expected.head ||
                    !now.evidence().needsReviewer(trial != null) ||
                    trial != null && now.stamp != expected.stamp ||
                    reviewers[model.key] != model ||
                    board.live(job)?.inUse == true
            )
                board.error = changedSpec
            else {
                editor.model = model
                editor.preview()
            }
        }
    }
}
