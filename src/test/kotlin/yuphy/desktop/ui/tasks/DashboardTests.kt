// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import yuphy.desktop.application.project.*
import yuphy.desktop.application.spec.*
import yuphy.desktop.domain.git.*
import yuphy.desktop.domain.spec.*
import yuphy.desktop.testing.*
import yuphy.desktop.ui.agents.costLine
import yuphy.desktop.ui.state.*
import yuphy.engine.testing.FakeProvider

internal fun dashboardTests() {
    test(
        "Dashboard opens candidate evidence for provisional decisions and drops it after a changed source"
    ) {
        scenario {
            val criterion =
                Criterion(expected = "both changes", method = Method.MANUAL, integration = true)
            for (job in listOf(fixture.a, fixture.b)) store.approve(
                job,
                Outline(Specification(job.title, job.goal).addCriterion(criterion)),
                null,
                true,
            )
            fixture.independent()
            val candidate = fixture.build()
            onBoard { board.show(view.workspace!!) }
            settled()
            onBoard { board.dashboard.open() }
            waitFor("current candidate", 90) {
                onBoard { board.dashboard.cards().count { it.validTrial } == 2 }
            }
            val card = onBoard { board.dashboard.cards().first() }
            same(candidate.id, card.evidence?.candidate)
            yes(!card.accepted)
            onBoard { board.dashboard.criteria(card) }
            settled()
            onBoard {
                val editor = checkNotNull(board.specs.editor)
                same(SpecTab.CHECKS, editor.tab)
                same(candidate.id, editor.matrix?.run?.id)
                board.specs.back()
            }
            settled()
            java.nio.file.Files.writeString(task.dir.resolve("More.txt"), "mine")
            onBoard { board.dashboard.refresh(setOf(task.id)) }
            waitFor("invalidated", 90) {
                onBoard { board.dashboard.cards().none { it.validTrial } }
            }
            yes(provider.requests.isEmpty())
            onBoard { board.dashboard.close() }
        }
    }

    test("Dashboard counts tasks once across PRs and keeps manual acceptance independent of CI") {
        scenario {
            fixture.store.add(fixture.git, fixture.b, task)
            fixture.store.createPlan("Without Git", "Review goals", PlanPriority.HIGH, "")
            onBoard { board.show(view.workspace!!) }
            settled()
            val cards = onBoard { board.dashboard.cards() }
            same(3, cards.size)
            same(task.id, cards.single { it.id == fixture.b.id }.waiting.single().predecessor)
            yes(cards.first().row == null)
            val current = cards.single { it.id == task.id }
            val row = checkNotNull(current.row)
            val job = PullJob(task, "Agent A", emptyList(), true)
            val pulls =
                (1..2).map {
                    val p = pullSample(it)
                    p.copy(
                        revision =
                            p.revision.copy(head = checkNotNull(row.head), branch = task.branch),
                        state = PullState.MERGED,
                        rollup = if (it == 2) "FAILURE" else "SUCCESS",
                    )
                }
            val links = pulls.map(job::link)
            val snap =
                PullSnapshot(
                    listOf(job),
                    links,
                    board.overlaps.report
                        ?: yuphy.desktop.application.git.OverlapReport(emptyMap(), emptyList()),
                    pulls.map { it.revision }.toSet(),
                )
            val pair = TaskRow(task, null, pulls = links, head = row.head)
            val signals = pair.remoteSignals(pulls, snap, false)
            same(listOf(CheckState.PASSED, CheckState.FAILED), signals.map { it.ci })
            val withPr = current.copy(pulls = signals)
            yes(withPr.failedCi && !withPr.accepted)
            same(1, withPr.values(Facet.PR).size)
            yes(pair.remoteSignals(pulls, snap, true).none { it.verified })
            yes(
                TaskRow(task, null, pulls = links, head = "other")
                    .remoteSignals(pulls, snap, false)
                    .all { it.ci == CheckState.UNKNOWN }
            )
            val merged = withPr.copy(pulls = signals.take(1))
            yes(
                !merged.failedCi &&
                    !merged.accepted &&
                    merged.pulls.single().humanReview == "APPROVED"
            )
            yes(provider.requests.isEmpty())
        }
    }
    test("Dashboard makes one scoped review preview and never dispatches the stale version") {
        scenario {
            val v = store.approve(task, Outline(spec, reviewer = model.key), null, true)
            onBoard { board.show(view.workspace!!) }
            settled()
            val card = onBoard { board.dashboard.cards().single { it.id == task.id } }
            same(model, card.reviewer)
            onBoard { board.dashboard.preview(card) }
            settled()
            val editor = onBoard { checkNotNull(board.specs.editor) }
            yes(onBoard { editor.offer != null && editor.tab == SpecTab.REVIEW })
            yes(provider.requests.isEmpty())
            store.approve(task, v.outline.copy(spec = spec.copy(title = "Revised")), v.key, true)
            onBoard { editor.send() }
            waitFor("stale review", 60) { onBoard { !board.busy } }
            yes(onBoard { board.error != null })
            yes(provider.requests.isEmpty())
        }
    }
    test(
        "Dashboard criterion scope requires tests before review, and manual evidence after review"
    ) {
        val row = CriterionState("C1", false, true, Method.COMBINED, Status.FAIL, null, null, null)
        fun evidence(item: CriterionState) =
            Evidence("v", 1, "at", "head", "stamp", listOf(item), null)
        yes(!evidence(row).needsReviewer(false))
        val tested = row.copy(test = Status.PASS)
        yes(evidence(tested).needsReviewer(false))
        yes(evidence(tested.copy(review = Status.PASS)).needsManual)
        yes(!evidence(tested.copy(integration = true)).needsReviewer(true))
        yes(evidence(tested.copy(integration = true)).copy(candidate = "run").needsReviewer(true))
        yes(
            !evidence(tested.copy(status = Status.PASS, review = Status.PASS, manual = Status.PASS))
                .needsManual
        )
    }
    test("Dashboard treats terminal events as final and missing usage as unknown") {
        val at = Instant.parse("2026-01-02T00:00:00Z")
        val work = Turn(Stage.WORK, 0, "head", at.toString(), "demo", 120)
        val stop = work.copy(stage = Stage.LIMIT, model = "", tokens = null)
        val run =
            Development(
                "v",
                Automation(tokens = 150, rate = 100.0, budget = 1.0),
                listOf(work, work, stop, work.copy(time = at.plusSeconds(6).toString())),
            )
        val observed = checkNotNull(run.observation(false, at.plusSeconds(10)))
        same(120L, observed.tokens)
        same(30L, observed.tokensLeft)
        same(10L, observed.blockedSeconds)
        same(stop, observed.step)
        yes("0.0120 USD" in observed.costLine())
        val unknown =
            checkNotNull(run.copy(turns = listOf(work.copy(tokens = null))).observation(false))
        same(null, unknown.tokens)
        same(null, unknown.moneyLeft)
        same(Stage.INTERRUPTED, unknown.step.stage)
        yes("0.0000" !in unknown.costLine())
    }
    for (change in listOf(true, false)) {
        test(
            "Dashboard pause before a read revalidates access and controls the next request · change=$change"
        ) {
            scenario {
                val v = approve()
                val release = CountDownLatch(1)
                val returned = CountDownLatch(1)
                provider.then(
                    FakeProvider.Answer { ex, request ->
                        release.await(60, TimeUnit.SECONDS)
                        FakeProvider.calls("Read", FakeProvider.args("file_path", "Example.kt"))
                            .send(ex, request)
                        returned.countDown()
                    },
                    FakeProvider.text("done"),
                )
                try {
                    start(v)
                    waitFor("read", 60) { provider.requests.size == 1 }
                    onBoard { checkNotNull(desk.control(task)).pause() }
                } finally {
                    release.countDown()
                }
                yes(returned.await(60, TimeUnit.SECONDS))
                onBoard {
                    val control = checkNotNull(desk.control(task))
                    yes(control.paused)
                    if (change) board.live(task)!!.selection.choose(access = "read")
                    control.resume()
                }
                val result = end()
                same(if (change) Stage.DECISION else Stage.CHECK, result.last.stage)
                same(if (change) 1 else 2, provider.requests.size)
                if (change) yes(result.last.note.isNotBlank())
            }
        }
    }
}
