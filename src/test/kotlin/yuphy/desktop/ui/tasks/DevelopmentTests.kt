// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import java.nio.file.Files
import java.util.concurrent.*
import javax.swing.SwingUtilities
import yuphy.desktop.application.git.*
import yuphy.desktop.application.project.*
import yuphy.desktop.application.spec.*
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.domain.settings.*
import yuphy.desktop.domain.spec.*
import yuphy.desktop.testing.*
import yuphy.desktop.ui.state.*
import yuphy.engine.api.Access
import yuphy.engine.api.Role
import yuphy.engine.testing.FakeProvider

internal fun <T> onBoard(action: () -> T): T {
    val task = FutureTask(Callable { action() })
    SwingUtilities.invokeLater(task)
    return task.get(30, TimeUnit.SECONDS)
}

internal class Scenario(val fixture: TrialFixture) : AutoCloseable {
    val view = App(fixture.app, fixture.bench.engine)
    val board = view.tasks
    val desk = board.development
    val model = view.settings.reviewersForTrial().first()
    val assignment =
        Assignment(model.connection.id + "/" + model.model, "alone", model.key, Access.ASK)
    val store = SpecStore(fixture.app, fixture.repo)
    val provider = fixture.bench.provider
    val task = fixture.a
    val spec =
        Specification("Export", "Only approved goals")
            .addCriterion(Criterion(expected = "one row", method = Method.REVIEW))

    fun approve(job: WorkTask = task) =
        store.approve(
            job,
            Outline(spec, worker = assignment.worker, team = "alone", reviewer = model.key),
            null,
            true,
        )

    init {
        onBoard {
            view.openProject(fixture.repo)
            board.show(view.workspace!!)
        }
        settled()
    }

    fun settled() {
        waitFor("board", 90) { onBoard { !board.busy } }
        same(null, onBoard { board.error })
    }

    fun start(version: Revision, config: Automation = Automation()) {
        onBoard { desk.launch(version, config, assignment) }
        settled()
    }

    fun end(job: WorkTask = task): Development {
        waitFor("development", 100) { onBoard { !desk.busy(job) } }
        val result = store.runs(job).sessions.last()
        same(result, onBoard { desk.latest[job] })
        return result
    }

    override fun close() {
        onBoard {
            board.overlaps.stop()
            desk.close()
            view.projects.forEach { it.dispose() }
        }
    }
}

internal fun scenario(action: Scenario.() -> Unit) {
    TrialFixture().use { f ->
        f.enableChecks()
        Scenario(f).use { it.action() }
    }
}

private val reviewOptions = Automation(review = true, returnWork = true, repeatReview = true)

private fun verdict(status: String) =
    FakeProvider.text(
        """[{"id":"AC-01","status":"$status","detail":"Example.kt:1 review the contract"}]"""
    )

private fun Scenario.withTeam(role: String): Pair<Revision, Assignment> {
    val group =
        AgentTeam(
            "second",
            "Backend 2",
            listOf(TeamMember("remote", "Lena", role, connection = "far")),
        )
    onBoard {
        view.update {
            it.copy(
                team = true,
                extraTeams = listOf(group),
                bb = listOf(BbServer(id = "far", ssh = false)),
            )
        }
    }
    val job = assignment.copy(team = "team-second")
    val version =
        store.approve(
            task,
            Outline(spec, worker = job.worker, team = job.team, reviewer = model.key),
            null,
            true,
        )
    return version to job
}

internal fun developmentTests() {
    test("The plan supplies the worker after restart without opting into automatic review") {
        scenario {
            val version = store.approve(task, Outline(spec), null, true)
            store.options(null, reviewOptions)
            store.options(task, Automation())
            val roles = fixture.app.settings.value.staffing(Recipients(assignment.worker))
            fixture.store.assign(task, null, roles)
            onBoard { board.show(view.workspace!!) }
            settled()
            onBoard { board.specs.open(task) }
            settled()
            same(0, provider.requests.size)
            provider.then(FakeProvider.text("done"))
            onBoard {
                val state = board.specs.editor!!.runSettings
                same(false, state.options.review)
                same(assignment.worker, state.worker)
                state.start(checkNotNull(state.assignment(version.outline)))
            }
            settled()
            same(assignment.worker, end().assignment?.worker)
            same(1, provider.requests.size)
            same(false, store.runs(task).options?.review)
        }
    }
    test("A separate read-only review without rework does not require an inactive worker") {
        scenario {
            val (version, job) = withTeam(Role.WORK)
            onBoard { board.specs.open(task) }
            settled()
            val options = Automation(review = true)
            onBoard {
                val settings = board.specs.editor!!.runSettings
                settings.options = reviewOptions
                same(null, settings.assignment(version.outline, reviewOnly = true))
                settings.options = options
                same(job, settings.assignment(version.outline, reviewOnly = true))
                same(null, settings.assignment(version.outline))
                provider.then(verdict("PASS"))
                settings.start(job, reviewOnly = true)
            }
            settled()
            same(Stage.READY, end().last.stage)
            same(1, provider.requests.size)
            yes(!provider.last().has("tools"))
        }
    }

    test("An unused bb reviewer cannot block a local approved run or be sent the specification") {
        scenario {
            val (version, job) = withTeam(Role.REVIEW)
            provider.then(FakeProvider.text("finished"))
            onBoard { desk.launch(version, Automation(), job) }
            settled()
            val session = end()
            same(Stage.CHECK, session.last.stage)
            same(1, provider.requests.size)
            yes("Lena" !in provider.last().toString())
            same(1, store.runs(task).sessions.size)
        }
    }
    test(
        "A bb worker blocks the specification before dispatch without phantom runs or changes to the chat"
    ) {
        scenario {
            val (version, job) = withTeam(Role.WORK)
            onBoard { board.specs.open(task) }
            settled()
            onBoard {
                val editor = board.specs.editor!!
                same(null, editor.runSettings.assignment(version.outline))
                editor.set(version.outline.copy(spec = spec.copy(title = "New version")))
                editor.approving = true
                editor.approve()
                yes(!board.busy)
            }
            same(version, store.current(task))
            repeat(2) {
                onBoard { desk.launch(version, Automation(), job) }
                waitFor("blocked start") { onBoard { !board.busy && !desk.busy(task) } }
                val problem = onBoard { board.error.orEmpty() }
                yes("Backend 2" in problem && "Lena" in problem && "bb" in problem, problem)
                yes(store.runs(task).sessions.isEmpty() && onBoard { task !in desk.latest })
                yes(provider.requests.isEmpty())
                same(version, store.current(task))
                yes(onBoard { board.live(task)?.chat?.messages.isNullOrEmpty() })
            }
        }
    }

    test(
        "The builder starts the newly approved version directly. Project defaults are explicit and role-only sources never enter rework"
    ) {
        scenario {
            store.options(null, reviewOptions.copy(tokens = 1))
            provider.then(FakeProvider.text("done"))
            onBoard { board.specs.open(task) }
            settled()
            onBoard {
                val editor = board.specs.editor!!
                same(reviewOptions.copy(tokens = 1), editor.runSettings.options)
                editor.set(
                    Outline(
                        spec,
                        resources = listOf(Resource("private", "reviewer-only", Audience.REVIEW)),
                    )
                )
                editor.runSettings.worker = assignment.worker
                editor.runSettings.reviewer = model.key
                editor.approving = true
                editor.approve(checkNotNull(editor.runSettings.assignment(editor.outline)))
            }
            settled()
            same(Stage.LIMIT, end().last.stage)
            settled()
            same(1, provider.requests.size)
            yes("reviewer-only" !in provider.last().toString())
            val matrix = SpecificationChecks(fixture.app, fixture.git).matrix(task)!!
            val row =
                matrix.rows
                    .single()
                    .copy(
                        review = Proof(status = Status.FAIL, detail = "reviewer-only"),
                        status = Status.FAIL,
                    )
            val feedback = matrix.copy(rows = listOf(row)).feedback()
            yes("AC-01" in feedback && "reviewer-only" !in feedback)
            same(1, store.runs(task).sessions.size)
            same(fixture.repo, onBoard { view.workspace!!.base })
        }
    }
    test("A changed assignment stops any automatic rework. Disabled edit access never start") {
        scenario {
            val version = approve()
            onBoard { desk.launch(version, reviewOptions, assignment.copy(access = Access.READ)) }
            yes(onBoard { board.error != null && !board.busy })
            yes(provider.requests.isEmpty())
            provider.then(
                FakeProvider.text("done"),
                FakeProvider.Answer { ex, req ->
                    onBoard { board.live(task)!!.selection.choose(access = "read") }
                    verdict("FAIL").send(ex, req)
                },
            )
            start(version, reviewOptions)
            same(Stage.DECISION, end().last.stage)
            same(2, provider.requests.size)
            same("read", onBoard { board.live(task)!!.selection.access })
        }
    }

    test(
        "Approval does not dispatch. Direct development sends once without consuming the editor draft, attachments or a one-shot grant"
    ) {
        scenario {
            val version = approve()
            same(Automation(), store.runs(null).options ?: Automation())
            yes(provider.requests.isEmpty())
            onBoard {
                view.openProject(task.dir, task = task)
                val w = view.workspace!!
                w.selection.allowOnce(true)
                w.draft.replace("UNSENT")
                w.draft.attach(listOf(task.dir.resolve("Example.kt")))
                view.openProject(fixture.repo)
                w.selection.allowOnce(true)
            }
            provider.then(FakeProvider.text("finished"))
            start(version)
            val report = end()
            same(Stage.CHECK, report.last.stage)
            same(1, provider.requests.size)
            yes(
                "Only approved goals" in provider.last().toString() &&
                    "UNSENT" !in provider.last().toString()
            )
            onBoard {
                val w = board.live(task)!!
                same("UNSENT", w.draft.text)
                yes(!w.selection.fullOnce)
                same(1, w.draft.files.size)
                same(2, w.chat!!.messages.size)
                same(fixture.repo, view.workspace!!.base)
            }
            same(
                report,
                TaskCatalog(fixture.app)
                    .rows(fixture.git, fixture.repo)
                    .single { it.task == task }
                    .session,
            )
            same(1, provider.requests.size)
        }
    }
    test(
        "Read-only review requests a bounded correction in the original workspace, then verifies the new commit"
    ) {
        scenario {
            val version = approve()
            provider.then(
                FakeProvider.text("first"),
                verdict("FAIL"),
                FakeProvider.Answer { ex, request ->
                    Files.writeString(task.dir.resolve("Example.kt"), "changed")
                    sh(task.dir, "git", "commit", "-qam", "fixed")
                    FakeProvider.text("second").send(ex, request)
                },
                verdict("PASS"),
            )
            start(version, reviewOptions)
            val session = end()
            same(Stage.READY, session.last.stage)
            same(1, session.round)
            same(4, provider.requests.size)
            yes(!provider.requests[1].has("tools") && !provider.requests[3].has("tools"))
            yes("review the contract" in provider.requests[2].toString())
            same(task.branch, fixture.git.branch(task.dir))
            same(task.base, fixture.git.head(fixture.repo))
            same(4, onBoard { board.live(task)!!.chat!!.messages.size })
            yes(fixture.store.read().decisions.isEmpty())
            same(Status.PASS, store.status(task, session.last.head).single().status)
            same(Status.FAIL, store.status(task, task.base).single().status)
        }
    }
    test(
        "A dirty result or a blocked prerequisite spends no reviewer tokens and starts no hidden commands"
    ) {
        scenario {
            val version = approve()
            fixture.store.add(fixture.git, task, fixture.b)
            start(version, reviewOptions)
            same(Stage.ERROR, end().last.stage)
            yes(provider.requests.isEmpty())
            fixture.store.remove(task, fixture.store.read().links.single())
            provider.then(
                FakeProvider.Answer { ex, request ->
                    Files.writeString(task.dir.resolve("New.txt"), "keep")
                    FakeProvider.text("made edits").send(ex, request)
                }
            )
            start(version, reviewOptions)
            same(Stage.CHECK, end().last.stage)
            same(1, provider.requests.size)
            same("keep", Files.readString(task.dir.resolve("New.txt")))
            same(task.base, fixture.git.head(task.dir))
        }
    }
    test(
        "Invalid reviewer data and repeated work without changes cannot loop or replace missing evidence"
    ) {
        scenario {
            val version = approve()
            provider.then(
                FakeProvider.text("first"),
                FakeProvider.text("approved"),
                FakeProvider.text("next"),
                verdict("FAIL"),
                FakeProvider.text("no change"),
            )
            start(version, reviewOptions)
            same(Stage.ERROR, end().last.stage)
            same(Status.UNKNOWN, store.status(task, task.base).single().status)
            start(version, reviewOptions)
            same(Stage.DECISION, end().last.stage)
            same(5, provider.requests.size)
        }
    }
    test(
        "Stopping one development run leaves the other running. A disabled review starts no further requests"
    ) {
        scenario {
            val a = approve()
            val b = approve(fixture.b)
            val gate = CountDownLatch(1)
            val pending =
                FakeProvider.Answer { ex, request ->
                    gate.await(60, TimeUnit.SECONDS)
                    FakeProvider.text("answer").send(ex, request)
                }
            provider.then(pending, pending)
            try {
                start(a, reviewOptions)
                start(b, reviewOptions)
                waitFor("parallel requests", 60) { provider.requests.size == 2 }
                onBoard {
                    desk.stop(a.task)
                    desk.disable(b.task)
                }
            } finally {
                gate.countDown()
            }
            same(Stage.STOPPED, end().last.stage)
            same(Stage.STOPPED, end(b.task).last.stage)
            same(2, provider.requests.size)
            same(null, onBoard { board.live(b.task)!!.chat!!.messages.last().error })
            yes(!onBoard { board.live(b.task)!!.chat!!.messages.last().stopped })
        }
    }
    test(
        "Budgets, unavailable usage, unknown evidence and optional suggestions never cause unbounded paid calls"
    ) {
        val config = reviewOptions.copy(tokens = 1000, rate = 5.0, budget = 0.002)
        yes(!reviewOptions.copy(rounds = 0).valid)
        yes(!Automation(returnWork = true).valid)
        yes(config.exhausted(null) && config.exhausted(401) && !config.exhausted(300))
        val run =
            Development("revision", reviewOptions, listOf(Turn(Stage.RECHECK, 2, "head", "time")))
        val c = Criterion(expected = "correct", method = Method.REVIEW)
        val failure = Assessment(c, Status.FAIL, null, Proof(status = Status.FAIL), null, null)
        same(Stage.LIMIT, run.afterReview(listOf(failure), false))
        same(
            Stage.READY,
            run.afterReview(listOf(failure.copy(criterion = c.copy(required = false))), false),
        )
        same(Stage.DECISION, run.afterReview(listOf(failure.copy(review = null)), false))
        same(Stage.DECISION, run.afterReview(listOf(failure), true))
        same(
            Stage.RETURN,
            run.copy(options = Automation(review = true)).afterReview(listOf(failure), false),
        )
        same(
            Stage.CHECK,
            run.copy(options = reviewOptions.copy(repeatReview = false)).afterWorker(false, true),
        )
    }
}
