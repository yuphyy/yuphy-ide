// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.nio.file.Files
import java.nio.file.Path
import yuphy.desktop.application.chat.ContextPreference
import yuphy.desktop.application.git.blocked
import yuphy.desktop.domain.settings.TeamMember
import yuphy.desktop.testing.*
import yuphy.engine.api.Role
import yuphy.engine.testing.FakeProvider

internal fun TrialFixture.contract(): TrialResult {
    enableChecks()
    change(a, "API.kt" to "fun seats(): Int = 42\n")
    change(b, "Мой клиент.kt" to "val seatsLeft: String = seats()\n")
    return build()
}

internal fun ReviewPreview.mismatch(): String {
    val ref = evidence.lines.indexOfFirst { it.path == "Мой клиент.kt" } + 1
    check(ref > 0)
    return """{"findings":[{"kind":"api","ref":$ref,"why":"seats returns Int but the client expects String.","recommendation":"Use Int on the client."}]}"""
}

internal fun agentReviewTests() {
    test(
        "A selected team reviewer sees only approved evidence, cites the exact changed line and never accepts a candidate"
    ) {
        TrialFixture().use { f ->
            with(f) {
                val built = contract()
                val config =
                    CheckInput(
                        listOf(
                            "git diff --no-index --quiet -- API.kt 'Мой клиент.kt'",
                            "echo later",
                        ),
                        12,
                    )
                val result = CheckedTrial.run(app, repo, built, config, true).result
                same(1, result.checks!!.commands.first().exitCode)
                val member =
                    TeamMember.preset(Role.REVIEW)
                        .copy(
                            name = "API reviewer",
                            connection = "main",
                            model = "second-model",
                            instructions = "Look at return types.",
                        )
                app.settings.update {
                    it.copy(
                        team = true,
                        members = listOf(TeamMember.preset(Role.WORK), member),
                        extraModels = "second-model",
                        extraPrompt = "private-system",
                    )
                }
                val reviewer = app.settings.value.reviewersForTrial().single { it.team != null }
                val reviews = AgentReview(trial)
                val preference = ContextPreference(app, a)
                preference.set(true)
                val preview = reviews.preview(result, reviewer)
                val data = preview.evidence.json
                yes("first" in data && "second" in data && "NOT_RUN" in data && "exitCode" in data)
                yes(result.candidate!!.commit in data && result.candidate!!.tree in data)
                yes("seats(): Int" in data && "String = seats()" in data)
                blocked { reviews.run(preview, false) }
                yes(bench.provider.requests.isEmpty())
                bench.provider.then(FakeProvider.text(preview.mismatch()))
                val report = reviews.run(preview, true)
                same(ReviewState.COMPLETE, report.state)
                same("second-model", report.model)
                val note = report.notes.single()
                same(FindingKind.API, note.finding.kind)
                same(ReviewLine("Мой клиент.kt", 1, false, listOf(b.id)), note.line)
                val request = bench.provider.last()
                yes(!request.has("tools"))
                same("second-model", request.get("model").asString)
                val messages = request.getAsJsonArray("messages")
                same(2, messages.size())
                yes("Look at return types" in messages[0].asJsonObject.get("content").asString)
                same(data, messages[1].asJsonObject.get("content").asString)
                yes(
                    listOf("test-key", "private-system", repo.toString()).none {
                        it in request.toString()
                    }
                )
                same(report, AgentReview(TrialIntegration(app, repo)).latest(result))
                yes("fun seats" !in Files.readString(trial.storage.reviewFile))
                blocked { reviews.run(preview, true) }
                same(1, bench.provider.requests.size)
                blocked { reviews.draft(result, report, note, a) }
                yes("Мой клиент.kt:1" in reviews.draft(result, report, note, b))
                same(main.head, git.head(repo))
                same(result, trial.latest())
            }
        }
    }
    test(
        "Secrets, ignored tracked paths, unrelated tasks and revoked goals never reach the reviewer"
    ) {
        TrialFixture().use { f ->
            with(f) {
                enableChecks()
                change(
                    a,
                    "visible.kt" to "val count = 3\n",
                    ".env" to "SAMPLE=hidden-file",
                    "secrets.txt" to "test-key",
                    "private.txt" to "password=unsafepass",
                    "ignored.txt" to "ignored-private",
                )
                change(b, ".gitignore" to "ignored.txt\n", "other.txt" to "show this")
                val run = build()
                val preference = ContextPreference(app, a)
                val reviewer = app.settings.value.reviewersForTrial().first()
                val review = AgentReview(trial)
                preference.set(true)
                val before = review.preview(run, reviewer)
                preference.set(false)
                blocked { review.run(before, true) }
                val preview = review.preview(run, reviewer)
                yes(bench.provider.requests.isEmpty())
                yes(preview.evidence.withheld >= 4)
                bench.provider.then(FakeProvider.text("""{"findings":[]}"""))
                same(ReviewState.COMPLETE, review.run(preview, true).state)
                val payload = bench.provider.last().toString()
                yes("visible.kt" in payload && "show this" in payload)
                yes(
                    listOf(
                            "hidden-file",
                            "test-key",
                            "unsafepass",
                            "ignored-private",
                            ".env",
                            "first",
                            "second",
                        )
                        .none { it in preview.evidence.json }
                )
            }
        }
    }
    test(
        "A write request, provider failure and an invalid response have no authority or saved raw diagnostic"
    ) {
        TrialFixture().use { f ->
            with(f) {
                val run = contract()
                val review = AgentReview(trial)
                val reviewer = app.settings.value.reviewersForTrial().first()
                val preview = review.preview(run, reviewer)
                bench.provider.then(
                    FakeProvider.say(
                        preview.mismatch(),
                        "write_file",
                        """{"path":"API.kt","content":"hacked"}""",
                        "shell",
                        """{"command":"echo ok > ran"}""",
                    ),
                    FakeProvider.error(503, "test-key private-error"),
                    FakeProvider.text("""{"approved":true}"""),
                )
                repeat(3) {
                    val response =
                        review.run(if (it == 0) preview else review.preview(run, reviewer), true)
                    same(ReviewState.FAILED, response.state)
                    same(if (it == 1) ReviewIssue.PROVIDER else ReviewIssue.INVALID, response.issue)
                    yes(response.notes.isEmpty())
                }
                same(3, bench.provider.requests.size)
                val folder = Path.of(run.folder!!)
                yes(Files.notExists(folder.resolve("ran")))
                same("fun seats(): Int = 42\n", Files.readString(folder.resolve("API.kt")))
                yes("private-error" !in Files.readString(trial.storage.reviewFile))
                same(main.head, git.head(repo))
            }
        }
    }
    test(
        "Stale evidence, different task order, changed source or target and a different project cannot reuse review or draft"
    ) {
        TrialFixture().use { f ->
            with(f) {
                val run = contract()
                val service = AgentReview(trial)
                val choice = app.settings.value.reviewersForTrial().first()
                val preview = service.preview(run, choice)
                val forged = ReviewPreview(run, choice, preview.evidence.copy(json = "{}"))
                blocked { service.run(forged, true) }
                blocked {
                    service.preview(
                        run.copy(plan = run.plan.copy(sources = run.plan.sources.reversed())),
                        choice,
                    )
                }
                TrialFixture().use { second ->
                    second.enableChecks()
                    blocked { AgentReview(second.trial).preview(run, choice) }
                    same(null, AgentReview(second.trial).latest(run))
                }
                yes(bench.provider.requests.isEmpty())
                bench.provider.then(FakeProvider.text(preview.mismatch()))
                val report = service.run(preview, true)
                val original = report.notes.single()
                val pending = service.preview(run, choice)
                sh(b.dir, "git", "commit", "--allow-empty", "-qm", "new")
                blocked { service.run(pending, true) }
                same(ReviewState.STALE, service.latest(run)!!.state)
                blocked { service.draft(run, report, original, b) }
                trial.discard(run, true)
                decide(b, true)
                val next = build()
                same(ReviewState.STALE, service.latest(next)!!.state)
                val before = service.preview(next, choice)
                sh(repo, "git", "commit", "--allow-empty", "-qm", "move")
                blocked { service.run(before, true) }
                same(1, bench.provider.requests.size)
            }
        }
    }

    test(
        "Changing the tested configuration invalidates advice without granting or consuming human approval"
    ) {
        TrialFixture().use { f ->
            with(f) {
                val trialRun = contract()
                val input = CheckInput(listOf("git rev-parse HEAD"), 10)
                val checked = CheckedTrial.run(app, repo, trialRun, input, true)
                val reviewer = AgentReview(trial)
                val preview =
                    reviewer.preview(checked.result, app.settings.value.reviewersForTrial().first())
                bench.provider.then(FakeProvider.text("""{"findings":[]}"""))
                val report = reviewer.run(preview, true)
                same(ReviewState.COMPLETE, report.state)
                blocked { trial.accept(checked, input, true) }
                val repeat = CheckedTrial.run(app, repo, checked.result, input, true)
                same(ReviewState.STALE, reviewer.latest(repeat.result)!!.state)
                same(main.head, git.head(repo))
                repeat.review()
                same(TrialState.ACCEPTED, trial.accept(repeat, input, true).state)
            }
        }
    }

    test(
        "An unavailable reviewer never falls back to a different recipient or accepts a missing result"
    ) {
        TrialFixture().use { f ->
            with(f) {
                val run = contract()
                val review = AgentReview(trial)
                val choice = app.settings.value.reviewersForTrial().first()
                val preview = review.preview(run, choice)
                app.settings.update { it.copy(model = "different") }
                same(ReviewState.FAILED, review.run(preview, true).state)
                blocked { review.preview(run, choice) }
                app.settings.update { it.copy(model = "", baseUrl = "") }
                yes(app.settings.value.reviewersForTrial().isEmpty())
                yes(bench.provider.requests.isEmpty())
            }
        }
    }

    test(
        "Review data rejects a secret, ungrounded line, duplicate field, wrong type or trailing call"
    ) {
        TrialFixture().use { f ->
            with(f) {
                val privacy = ReviewPrivacy(app)
                val data =
                    CandidateEvidence(
                        "",
                        "",
                        listOf(ReviewLine("x", 1, true, listOf("A"))),
                        0,
                        null,
                    )
                val body =
                    """{"findings":[{"kind":"tests","ref":1,"why":"missing coverage","recommendation":"Add a test"}]}"""
                same(FindingKind.TESTS, findings(body, data, privacy).single().kind)
                for (bad in
                    listOf(
                        body + "{}",
                        body.replace(":1", ":9"),
                        body.replace(":1", ":1,\"ref\":1"),
                        body.replace(":1", ":\"1\""),
                        body.replace("Add a test", "test-key"),
                        body.replace("tests", "approved"),
                        body.replace("Add a test", ""),
                        body.replace("missing coverage", "password=secret1234"),
                        """{"findings":[],"tool":"write"}""",
                    )) {
                    yes(runCatching { findings(bad, data, privacy) }.isFailure)
                }
            }
        }
    }
    test("A delayed answer cannot become current if a source advances before the model replies") {
        TrialFixture().use { f ->
            with(f) {
                val built = contract()
                val review = AgentReview(trial)
                val preview = review.preview(built, app.settings.value.reviewersForTrial().first())
                bench.provider.then(
                    FakeProvider.Answer { exchange, request ->
                        sh(a.dir, "git", "commit", "--allow-empty", "-qm", "advanced")
                        FakeProvider.text(preview.mismatch()).send(exchange, request)
                    }
                )
                val report = review.run(preview, true)
                same(ReviewState.STALE, report.state)
                yes(report.notes.isEmpty())
                same(main.head, git.head(repo))
                same(1, bench.provider.requests.size)
            }
        }
    }

    test("Cancelling a reviewer discards the response and preserves the trial and every source") {
        TrialFixture().use { f ->
            with(f) {
                val built = contract()
                val stop = yuphy.engine.common.Cancel()
                val review = AgentReview(TrialIntegration(app, repo, stop))
                val preview = review.preview(built, app.settings.value.reviewersForTrial().first())
                bench.provider.then(
                    FakeProvider.Answer { exchange, request ->
                        stop.cancel()
                        FakeProvider.text(preview.mismatch()).send(exchange, request)
                    }
                )
                val report = review.run(preview, true)
                same(ReviewState.FAILED, report.state)
                same(ReviewIssue.CANCELLED, report.issue)
                same(built, trial.latest())
                same(main.head, git.head(repo))
                same(1, bench.provider.requests.size)
            }
        }
    }
}
