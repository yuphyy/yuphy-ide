// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.nio.file.Files
import yuphy.desktop.application.git.*
import yuphy.desktop.application.spec.*
import yuphy.desktop.domain.git.*
import yuphy.desktop.domain.spec.*
import yuphy.desktop.testing.*
import yuphy.engine.api.Access

private fun graph(): Workflow {
    val jobs = listOf("a", "b")
    return Workflow(
        "project",
        flowId(),
        listOf(
            FlowStep(1, StepKind.AGENT, listOf("a")),
            FlowStep(2, StepKind.AGENT, listOf("b")),
            FlowStep(3, StepKind.INTEGRATION, jobs, listOf(1, 2)),
            FlowStep(4, StepKind.DECISION, listOf("b"), listOf(3)),
        ),
        jobs.map { FlowPin(it, "revision", "head", "identity") },
    )
}

private val verified
    get() = FlowReading(FlowPhase.COMPLETED, flowId())

private fun FlowRun.success(step: Int, usage: Long? = 10): FlowRun {
    val end =
        FlowEvent(
            step,
            FlowPhase.COMPLETED,
            FlowReason.EXECUTOR,
            flowTime(),
            last(step)!!.attempt,
            flowId(),
            tokens = usage,
        )
    return finish(id, end)
}

internal fun workflowTests() {
    test("Workflow validates the entire graph before reserving a step") {
        val graph = graph()
        graph.validate()
        val rest = graph.steps.drop(1)
        for (ids in listOf(listOf(4), listOf(1), listOf(50), listOf(2, 2))) {
            blocked {
                graph.copy(steps = listOf(graph.step(1).copy(after = ids)) + rest).validate()
            }
        }
        blocked { graph.copy(pins = graph.pins.drop(1)).validate() }
        blocked { graph.copy(steps = graph.steps + graph.step(4)).validate() }
        blocked { graph.copy(schema = 2).validate() }
        blocked { graph.copy(parallel = 0).validate() }
    }
    test("Independent workers A and B join at C before one human decision D") {
        val flow = graph()
        val run = FlowRun(flow, flowId(), flowTime())
        val a = run.reserve(1, "A", flowTime())
        same(FlowPhase.READY, a.state(2).first)
        blocked { a.reserve(2, "A", flowTime()) }
        blocked { a.reserve(1, "copy", flowTime()) }
        val b = a.reserve(2, "B", flowTime()).success(2)
        same(FlowPhase.PENDING, b.state(3).first)
        blocked { b.decide(flow.step(4), true, verified) }
        val joined = b.success(1)
        same(FlowPhase.READY, joined.state(3).first)
        same(20L, joined.tokens)
        yes(joined === joined.success(1))
        val c = joined.read(flow.step(3), verified)
        same(FlowPhase.WAITING, c.state(4).first)
        val d = c.decide(flow.step(4), true, verified)
        same(FlowPhase.COMPLETED, d.control(FlowReason.FINISH).last(0)?.phase)
        blocked { d.decide(flow.step(4), true, verified) }
        val changed =
            d.recheck(
                FlowSnapshot(
                    flow,
                    emptyMap(),
                    (1..4).associateWith { n ->
                        FlowReading(
                            FlowPhase.COMPLETED,
                            if (n == 3) "different" else d.last(n)!!.proof,
                        )
                    },
                    null,
                )
            )
        same(FlowPhase.BLOCKED, changed.state(4).first)
        same(FlowPhase.BLOCKED, changed.state(3).first)
    }
    test("Pause, unknown sends, one cancellation, and late delivery never enable a duplicate") {
        val flow = graph()
        val running = FlowRun(flow, flowId(), flowTime()).reserve(1, "a", flowTime())
        val pause = running.control(FlowReason.PAUSE)
        blocked { pause.reserve(2, "b", flowTime()) }
        val stopped =
            pause.control(FlowReason.RESUME).reserve(2, "b", flowTime()).cancelStep(flow.step(1))
        same(FlowPhase.UNKNOWN, stopped.state(1).first)
        yes(stopped === stopped.success(1))
        blocked { stopped.retry(flow.step(1)) }
        same(FlowPhase.COMPLETED, stopped.success(2).state(2).first)
        same(FlowPhase.BLOCKED, stopped.success(2).state(3).first)
        same(FlowPhase.BLOCKED, stopped.success(2).state(4).first)
        val extra = FlowStep(5, StepKind.COMMAND, listOf("a"), criterion = "AC-01")
        val sameTree = stopped.copy(graph = flow.copy(steps = flow.steps + extra))
        same(FlowPhase.BLOCKED, sameTree.state(5).first)
        val unknown = sameTree.interrupt(flowTime())
        same(FlowPhase.UNKNOWN, unknown.state(2).first)
        same(unknown, unknown.interrupt(flowTime()))
        same(null, unknown.tokens)
        blocked { unknown.reserve(5, "5", flowTime()) }
    }
    test(
        "Workflow keeps a slot for shutdown, limits launches and never treats missing usage as zero"
    ) {
        val graph = graph()
        fun first(g: Workflow) = FlowRun(g, flowId(), flowTime()).reserve(1, "a", flowTime())
        same(FlowReason.ACTIVE, first(graph.copy(parallel = 1)).state(2).second)
        same(FlowReason.LIMIT, first(graph.copy(launches = 1)).success(1).state(2).second)
        val limited = first(graph.copy(tokens = 12))
        blocked { limited.reserve(2, "b", flowTime()) }
        same(FlowReason.LIMIT, limited.success(1, null).state(2).second)
        same(FlowReason.LIMIT, limited.success(1, 12).state(2).second)
        same(
            null,
            first(graph).success(1, Long.MAX_VALUE).reserve(2, "b", flowTime()).success(2, 1).tokens,
        )
        var run = first(graph)
        while (run.events.size < 450) run =
            run.control(if (run.paused) FlowReason.RESUME else FlowReason.PAUSE)
        blocked { run.control(FlowReason.RESUME) }
        yes(run.control(FlowReason.STOPPED).closed)
    }
    test(
        "Workflow journal protects project identity, detects stale writers and recovers without replay"
    ) {
        TrialFixture().use { f ->
            val store = FlowStore(f.app, f.repo)
            val flow = graph().copy(project = store.project)
            val initial = FlowRun(flow, flowId(), flowTime())
            blocked { store.save(null, initial.copy(graph = flow.copy(project = "other"))) }
            store.save(null, initial)
            val active = initial.reserve(1, "abc", flowTime())
            store.save(initial, active)
            blocked { store.save(initial, initial.reserve(2, "abc", flowTime())) }
            val after = FlowStore(f.app, f.repo)
            val loaded = after.load()!!
            same(active, loaded)
            val stopped = after.save(loaded, loaded.interrupt(flowTime()))
            same(stopped, after.load())
            same(1, stopped.launches)
            same(FlowPhase.UNKNOWN, stopped.state(1).first)
            val closed = after.save(stopped, stopped.control(FlowReason.STOPPED))
            val next = initial.copy(id = flowId())
            after.save(closed, next)
            val folder = f.app.dataDir().resolve(store.project).resolve("workflows")
            yes(Files.exists(folder.resolve(closed.id + ".json")))
            Files.writeString(folder.resolve("current.json"), "{}")
            blocked { after.load() }
        }
    }
    workflowEvidenceTests()
}

private fun workflowEvidenceTests() {
    test(
        "A successful generic command cannot prove a combined discount criterion or a newer revision"
    ) {
        TrialFixture().use { f ->
            f.enableChecks()
            val spec = SpecStore(f.app, f.repo)
            fun offer(percent: Int) =
                Outline(
                    Specification("Discount", "Check total")
                        .addCriterion(
                            Criterion(
                                expected = "Discount $percent%",
                                method = Method.COMBINED,
                                command = "git status --porcelain",
                            )
                        )
                )
            val old = spec.approve(f.a, offer(15), null, true)
            val command = FlowStep(1, StepKind.COMMAND, listOf(f.a.id), criterion = "AC-01")
            val criterion = command.copy(id = 2, kind = StepKind.CRITERION, after = listOf(1))
            val steps = listOf(command, criterion)
            val checks = FlowChecks(f.app, f.repo, FlowContext())
            val item = checks.load(steps).getValue(f.a.id)
            val graph =
                Workflow(FlowStore(f.app, f.repo).project, flowId(), steps, listOf(item.pin))
            blocked { checks.command(item.copy(access = Access.READ), command) }
            val first = FlowRun(graph, flowId(), flowTime()).reserve(1, "test", flowTime())
            val result = checks.command(item, command)
            same(0, result.exit)
            val done = first.finish(first.id, FlowTicket(first.id, 1, "test").command(result))
            same(FlowPhase.READY, done.state(2).first)
            val current = checks.load(steps)
            same(FlowPhase.WAITING, checks.read(criterion, current).phase)
            same(
                FlowPhase.WAITING,
                checks.read(criterion.copy(kind = StepKind.REVIEW), current).phase,
            )
            spec.approve(f.a, offer(20), old.key, true)
            val updated = checks.load(steps)
            val newer = updated.getValue(f.a.id).pin
            same(item.pin.head, newer.head)
            val stale =
                done.recheck(
                    FlowSnapshot(graph.copy(pins = listOf(newer)), updated, emptyMap(), null)
                )
            same(FlowPhase.BLOCKED, stale.state(1).first)
        }
    }
    test("Only verified PR checks for this exact commit survive a merge without a head change") {
        TrialFixture().use { f ->
            f.enableChecks()
            val task = f.a
            SpecStore(f.app, f.repo)
                .approve(
                    task,
                    Outline(
                        Specification("Ship", "Check release")
                            .addCriterion(Criterion(expected = "Approved"))
                    ),
                    null,
                    true,
                )
            val step = FlowStep(1, StepKind.CI, listOf(task.id), pull = 7)
            val base = FlowChecks(f.app, f.repo, FlowContext()).load(listOf(step)).getValue(task.id)
            val job = PullJob(task, "demo", emptyList(), true)
            val rev =
                PullRevision(
                    "sample/test",
                    7,
                    "PR7",
                    "sample/test",
                    task.branch,
                    base.matrix.head,
                    "main",
                    f.main.head,
                )
            val pr =
                PullRequest(
                    rev,
                    "title",
                    "test",
                    PullState.OPEN,
                    flowTime(),
                    flowTime(),
                    1,
                    1,
                    1,
                    listOf(PullCheck("Test", CheckState.PASSED)),
                    "SUCCESS",
                    true,
                    "APPROVED",
                    "MERGEABLE",
                    "",
                    emptyList(),
                )
            val receipt = job.link(pr)
            val snapshot =
                PullSnapshot(
                    listOf(job),
                    listOf(receipt),
                    OverlapReport(emptyMap(), emptyList()),
                    setOf(rev),
                )
            val item =
                base.copy(
                    row = TaskRow(task, null, pulls = listOf(receipt), head = base.matrix.head)
                )
            val context = FlowContext(pulls = listOf(pr), snapshot = snapshot)
            val pass = item.readRemote(step, context)
            same(FlowPhase.COMPLETED, pass.phase)
            same(noFlowProof, item.readRemote(step, FlowContext()))
            same(
                noFlowProof,
                item.readRemote(
                    step,
                    context.copy(pulls = listOf(pr.copy(revision = rev.copy(head = "old")))),
                ),
            )
            val merged =
                context.copy(
                    pulls = listOf(pr.copy(state = PullState.MERGED, updated = flowTime()))
                )
            same(pass, item.readRemote(step, merged))
            same(
                FlowPhase.COMPLETED,
                item.readRemote(step.copy(kind = StepKind.PULL), merged).phase,
            )
        }
    }
    test("Workflow follows candidate order and real test exits before a manual decision") {
        TrialFixture().use { f ->
            with(f) {
                enableChecks()
                val command = "git diff --no-index --quiet -- api.txt client.txt"
                val suite = CheckInput(listOf(command), 15)
                change(a, "api.txt" to "v2")
                change(b, "client.txt" to "v1")
                val spec =
                    Specification("Client", "Protocol")
                        .addCriterion(
                            Criterion(
                                expected = "Match",
                                method = Method.TEST,
                                command = command,
                                integration = true,
                            )
                        )
                for (task in listOf(a, b)) {
                    SpecStore(app, repo).approve(task, Outline(spec), null, true)
                    decide(task, true)
                }
                val step = FlowStep(1, StepKind.INTEGRATION, listOf(a.id, b.id))
                fun checkCandidate(phase: FlowPhase) {
                    val checks = FlowChecks(app, repo, FlowContext())
                    val tasks = checks.load(listOf(step))
                    same(phase, checks.read(step, tasks).phase)
                    same(noFlowProof, checks.read(step.copy(tasks = step.tasks.reversed()), tasks))
                }
                val first = CheckedTrial.run(app, repo, build(), suite, true)
                checkCandidate(FlowPhase.FAILED)
                trial.discard(first.result, true)
                change(b, "client.txt" to "v2")
                CheckedTrial.run(app, repo, build(), suite, true)
                checkCandidate(FlowPhase.COMPLETED)
                same(main.head, git.head(repo))
            }
        }
    }
}
