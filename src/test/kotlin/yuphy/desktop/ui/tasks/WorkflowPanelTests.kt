// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import yuphy.desktop.application.project.*
import yuphy.desktop.application.spec.*
import yuphy.desktop.domain.spec.*
import yuphy.desktop.testing.*
import yuphy.desktop.ui.state.*
import yuphy.engine.llm.ProviderProfile
import yuphy.engine.llm.ProviderProfile.*
import yuphy.engine.testing.FakeProvider

private fun FlowDesk.settled() {
    waitFor("workflow journal", 90) { onBoard { !busy } }
    same(null, onBoard { problem })
}

private fun Scenario.prepareFlow(steps: List<FlowStep>): FlowDesk {
    val flow = onBoard { board.workflows.desk!! }
    flow.settled()
    onBoard {
        board.workflows.open()
        flow.prepare(steps, 2, 4, 0)
    }
    flow.settled()
    same(null, flow.run)
    same(0, provider.requests.size)
    onBoard { flow.start(flow.preview!!) }
    flow.settled()
    return flow
}

internal fun workflowPanelTests() {
    test("Removing a referenced criterion blocks the step without losing the rest of the plan") {
        scenario {
            val first =
                Specification("Discount", "Check version")
                    .addCriterion(Criterion(expected = "Discount applied", method = Method.MANUAL))
            val version = store.approve(task, Outline(first), null, true)
            val flow =
                prepareFlow(
                    listOf(FlowStep(1, StepKind.CRITERION, listOf(task.id), criterion = "AC-01"))
                )
            val next = first.copy(criteria = emptyList()).addCriterion(first.criteria.single())
            store.approve(task, Outline(next), version.key, true)
            onBoard { flow.refresh() }
            flow.settled()
            same(FlowPhase.BLOCKED, flow.run!!.state(1).first)
            same(0, provider.requests.size)
        }
    }
    test("Workflow capability identity is in stable feature order across JVM launches") {
        val facts =
            Feature.values().reversed().associateWith {
                ProviderProfile.Evidence(Support.YES, Support.YES, Source.ADAPTER, "1")
            }
        val profile =
            ProviderProfile(
                Identity(
                    "demo",
                    "org",
                    Protocol.CHAT_COMPLETIONS,
                    "adapter",
                    "test",
                    "effort",
                    "fixed",
                ),
                8192,
                1024,
                facts,
            )
        val features = facts.entries.sortedBy { it.key.name }.map { it.key.name to it.value }
        same(fingerprint(features), fingerprint(profile.workflowIdentity().last()))
    }
    test("Workflow preview rejects a changed approval before sending") {
        scenario {
            val first = approve()
            val flow = onBoard { board.workflows.desk!! }
            flow.settled()
            val graph = listOf(FlowStep(1, StepKind.AGENT, listOf(task.id)))
            onBoard { flow.prepare(graph, 1, 2, 0) }
            flow.settled()
            val preview = flow.preview!!
            store.approve(
                task,
                first.outline.copy(spec = spec.copy(goal = "Updated")),
                first.key,
                true,
            )
            onBoard { flow.start(preview) }
            waitFor("stale preview") { onBoard { !flow.busy } }
            same(null, flow.run)
            yes(flow.problem != null)
            same(0, provider.requests.size)
        }
    }
    test(
        "Only the confirmed workflow worker receives the approved task, once, with no reviewer by default"
    ) {
        scenario {
            val version = approve()
            val agent = FlowStep(1, StepKind.AGENT, listOf(task.id))
            val criterion = FlowStep(2, StepKind.REVIEW, listOf(task.id), listOf(1), "AC-01")
            val flow = prepareFlow(listOf(agent, criterion))
            same(0, provider.requests.size)
            provider.then(FakeProvider.text("done"))
            onBoard {
                flow.change(agent)
                flow.change(agent)
            }
            waitFor("workflow worker", 110) {
                onBoard {
                    flow.problem != null ||
                        !flow.busy && flow.run!!.last(1)?.phase != FlowPhase.RUNNING
                }
            }
            same(null, onBoard { flow.problem })
            same(FlowPhase.COMPLETED, flow.run!!.state(1).first)
            same(1, provider.requests.size)
            same(1, store.runs(task).sessions.size)
            same(version.key, store.runs(task).sessions.single().version)
            onBoard { flow.change(criterion) }
            flow.settled()
            same(FlowPhase.WAITING, flow.run!!.state(2).first)
            same(1, provider.requests.size)
            val again = FlowDesk(view, board, fixture.repo)
            onBoard { again.load() }
            again.settled()
            same(flow.run, again.run)
            same(1, provider.requests.size)
        }
    }
    test(
        "Workflow verifies a real command before manual approval and invalidates the decision on revision change"
    ) {
        scenario {
            val outline =
                Outline(
                    Specification("Confirm", "Check version")
                        .addCriterion(
                            Criterion(
                                expected = "Expected totals",
                                method = Method.TEST,
                                command = "git status --porcelain",
                            )
                        )
                )
            val version = store.approve(task, outline, null, true)
            val summary = board.specs.load(fixture.git, task)
            same(listOf("AC-01"), summary.workflowCriteria(StepKind.COMMAND).map { it.id })
            same(emptyList(), summary.workflowCriteria(StepKind.REVIEW))
            yes(summary.outline?.spec?.criteria.isNullOrEmpty())
            val command = FlowStep(1, StepKind.COMMAND, listOf(task.id), criterion = "AC-01")
            val manual = FlowStep(2, StepKind.DECISION, listOf(task.id), after = listOf(1))
            val flow = prepareFlow(listOf(command, manual))
            onBoard { flow.change(command) }
            waitFor("workflow command", 90) {
                onBoard {
                    flow.problem != null ||
                        !flow.busy && flow.run!!.last(1)?.phase != FlowPhase.RUNNING
                }
            }
            same(null, onBoard { flow.problem })
            same(0, flow.run!!.last(1)?.exit)
            onBoard { flow.change(manual) }
            flow.settled()
            same(FlowPhase.COMPLETED, flow.run!!.state(2).first)
            store.approve(
                task,
                outline.copy(spec = outline.spec.copy(goal = "New goal")),
                version.key,
                true,
            )
            onBoard { flow.control(FlowReason.FINISH) }
            flow.settled()
            same(FlowPhase.CANCELLED, flow.run!!.last(0)?.phase)
            same(FlowPhase.BLOCKED, flow.run!!.state(2).first)
            same(0, provider.requests.size)
        }
    }
}
