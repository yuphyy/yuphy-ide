// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import yuphy.desktop.application.git.blocked
import yuphy.desktop.application.spec.*
import yuphy.desktop.domain.spec.*
import yuphy.desktop.testing.*
import yuphy.engine.testing.FakeProvider

internal fun specProviderTests() {
    test(
        "Task author explicitly previews a single tool-free request and decides on individual suggestions"
    ) {
        TrialFixture().use { f ->
            with(f) {
                val client = SpecAssistant(app, git)
                val reviewer = app.settings.value.reviewersForTrial().first()
                val original = Specification(title = "Widget")
                val offer = client.plan(reviewer, "I need a widget", original)
                yes(bench.provider.requests.isEmpty())
                blocked { client.plan(reviewer, "test-key", original) }
                bench.provider.then(
                    FakeProvider.text(
                        """[{"kind":"GOAL","text":"Save"},{"kind":"QUESTION","text":"Format?","choices":"CSV|TXT"}]"""
                    )
                )
                val ideas = client.send(offer).suggestions
                same(2, ideas.size)
                same("CSV", ideas[1].options.first())
                same("Save", ideas[0].apply(original, "Save").goal)
                same("", original.goal)
                blocked { client.send(offer) }
                yes(!bench.provider.last().has("tools"))
                same(null, SpecStore(app, repo).read(a).draft)
                blocked { adviceRows("""[{"kind":"A","kind":"B"}]""") }
                blocked { adviceRows("""[{"kind":true}]""") }
            }
        }
    }

    test(
        "Independent assessment requires each AC exactly once. Bad JSON or an attempted tool call cancels earlier pass"
    ) {
        TrialFixture().use { f ->
            with(f) {
                enableChecks()
                change(a, "Report.kt" to "fun value() = 1")
                val spec =
                    Specification("Report", "Export")
                        .addCriterion(Criterion(expected = "Has output", method = Method.REVIEW))
                        .addCriterion(Criterion(expected = "Rejects empty", method = Method.REVIEW))
                val outline =
                    Outline(
                        spec,
                        listOf(
                            Resource("why", "only-review", Audience.REVIEW),
                            Resource("when", "only-worker", Audience.WORK),
                        ),
                    )
                SpecStore(app, repo).approve(a, outline, null, true)
                val client = SpecAssistant(app, git)
                val reviewer = app.settings.value.reviewersForTrial().first()
                fun matrix() = checkNotNull(SpecificationChecks(app, git).matrix(a))
                fun offer() = client.review(reviewer, matrix())
                val first = offer()
                yes(
                    "Report.kt" in first.data &&
                        "only-review" in first.data &&
                        "only-worker" !in first.data
                )
                val reply =
                    """[{"id":"AC-01","status":"PASS","detail":"Report.kt:1 output"},{"id":"AC-02","status":"FAIL","detail":"Missing guard"}]"""
                bench.provider.then(FakeProvider.text(reply))
                val result = client.send(first)
                same(2, result.proofs.size)
                same(listOf("AC-02"), matrix().blocker)
                yes(!bench.provider.last().has("tools"))
                val worker = client.review(reviewer, matrix(), true)
                yes("only-worker" in worker.data && "only-review" !in worker.data)
                bench.provider.then(FakeProvider.text(reply.replace("FAIL", "PASS")))
                client.send(worker)
                same(listOf("AC-02"), matrix().blocker)
                for (bad in
                    listOf(
                        "invalid",
                        reply.replace("AC-02", "AC-01"),
                        reply.replace("AC-02", "AC-03"),
                        """[{"id":"AC-01","status":"PASS","detail":"partial"}]""",
                    )) {
                    bench.provider.then(FakeProvider.text(bad))
                    blocked { client.send(offer()) }
                    yes(matrix().rows.all { it.status == Status.UNKNOWN })
                }
                bench.provider.then(
                    FakeProvider.calls("Bash", FakeProvider.args("command", "git status"))
                )
                blocked { client.send(offer()) }
                same(2, matrix().blocker.size)
                same(main.head, git.head(repo))
            }
        }
    }

    test(
        "A candidate cannot merge with a pending integration criterion. Matching test and manual evidence expire on a new run"
    ) {
        TrialFixture().use { f ->
            with(f) {
                enableChecks()
                independent()
                val spec =
                    Specification("Combined", "Verify both")
                        .addCriterion(
                            Criterion(
                                expected = "Tracked",
                                method = Method.TEST,
                                command = "git status",
                                integration = true,
                            )
                        )
                        .addCriterion(Criterion(expected = "Both files", integration = true))
                val books = SpecStore(app, repo)
                books.approve(a, Outline(spec), null, true)
                decide(a, true)
                blocked { books.requireReady(a, git.head(a.dir), false) }
                val run = build()
                val input = CheckInput(listOf("git status"), 15)
                val first = CheckedTrial.run(app, repo, run, input, true)
                val next = trial.matrices(first.result).single()
                same(listOf("AC-02"), next.blocker)
                first.review()
                blocked { trial.accept(first, input, true) }
                same(main.head, git.head(repo))
                val checks = SpecificationChecks(app, git)
                checks.manual(next, spec.criteria.last(), true, "verified both")
                trial.requireCriteria(first.result)
                val second = CheckedTrial.run(app, repo, first.result, input, true)
                val fresh = trial.matrices(second.result).single()
                same(listOf("AC-02"), fresh.blocker)
                blocked { checks.manual(next, spec.criteria.last(), true, "old") }
                checks.manual(fresh, spec.criteria.last(), true, "verified again")
                second.review()
                same(TrialState.ACCEPTED, trial.accept(second, input, true).state)
                same(second.result.candidate!!.commit, git.head(repo))
            }
        }
    }
}
