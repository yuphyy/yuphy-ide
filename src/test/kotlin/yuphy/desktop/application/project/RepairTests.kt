// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.nio.file.Files
import yuphy.desktop.application.chat.TaskFailure
import yuphy.desktop.application.git.blocked
import yuphy.desktop.domain.spec.Control
import yuphy.desktop.testing.*
import yuphy.desktop.ui.tasks.Scenario
import yuphy.desktop.ui.tasks.onBoard
import yuphy.desktop.ui.tasks.scenario
import yuphy.engine.api.Access
import yuphy.engine.api.CapabilityPolicy
import yuphy.engine.common.Cancel
import yuphy.engine.llm.ProviderProfile
import yuphy.engine.testing.FakeProvider

private const val start = "return Math.min(n, 100);"
private const val wrong = "return Math.max(1, Math.min(n, 100));"
private const val right = "return n <= 0 ? 20 : Math.min(n, 100);"

private class Pilot(val scenario: Scenario, limits: RepairLimits) {
    val task = scenario.task
    val file = task.dir.resolve("PageSize.java")
    val command = Procedure("java PageSize.java {run}", listOf("limit"))
    var live = true
    var clock = 0L
    var advance = 0L
    val session: EditSession
    val offer: EditOffer
    val run: DiagnosticRepair

    init {
        Files.writeString(
            file,
            """
            class PageSize {
              static int normalize(int n) {
                $start
              }
              public static void main(String[] args) {
                int value = normalize(-1);
                System.out.println("private runner text");
                System.out.println("YUPHY_TEST " + args[0] + " limit " +
                    (value == 20 ? "PASS" : "FAIL expected=20 actual=" + value));
                if (value != 20) throw new AssertionError();
              }
            }
            """
                .trimIndent(),
        )
        sh(task.dir, "git", "add", ".")
        sh(task.dir, "git", "commit", "-qm", "repair")
        val original = scenario.workingSession("PageSize.java")
        val request =
            original.request.copy(
                scope = CodeScope("", "PageSize.java", 3),
                choice = CodingChoice(control = Control.AUTO),
            )
        session =
            EditSession(original.app, request, emptyMap(), Cancel()) {
                clock += advance
                advance = 0
                live
            }
        val plan = CodingPlanner(session.app, session.cancel, request, emptyMap()).preview()
        offer = session.prepare(plan, EditFormat.MARKERS, listOf(listOf(plan.context.target!!)))
        run = DiagnosticRepair(session, offer, command, limits) { clock }
    }

    fun checkFiles(): WorkingResult {
        val preview = run.preview(session)
        return run.run(session, preview, true)
    }

    fun reply(value: String, target: EditOffer = run.offer) =
        target.envelope.run { "$begin\n    $value\n$end" }

    fun propose(value: String, provider: Boolean = false): EditProposal {
        val text = reply(value)
        if (provider) scenario.provider.then(FakeProvider.text(text))
        return run.submit(session, run.offer, if (provider) null else text)
    }

    fun change(value: String, provider: Boolean = false) {
        val proposal = propose(value, provider)
        val report = run.apply(session, proposal, proposal.diff)
        same(EditState.CHANGED, report.states.values.single())
        yes(value in Files.readString(file))
    }
}

private fun pilot(limits: RepairLimits = RepairLimits(), body: Pilot.() -> Unit) = scenario {
    Pilot(this, limits).body()
}

internal fun repairTests() {
    test(
        "Compiler evidence ignores location noise but requires the chosen file and keeps signatures"
    ) {
        val note =
            WorkingNote("AC-1", "v1", "PageSize.java", null, WorkingFinding.COMPILER, 1, emptyMap())
        val text = "PageSize.java:4: error: cannot find symbol\n  symbol: method size(int)"
        val cause = note.failureKey(text)
        yes(cause != null)
        same(cause, note.failureKey("D:\\projects\\demo\\" + text.replace(":4:", ":19:")))
        yes(cause != note.failureKey(text.replace("(int)", "(String)")))
        same(null, note.failureKey(text.replace("PageSize.java", "Caller.java")))
        same(null, note.failureKey("command failed: cannot find symbol"))
        same(null, note.copy(exit = 0).failureKey(text))
    }
    test("Comparable history caps only Auto, isolates adapters and restores only after consent") {
        val history = RepairLearning()
        fun key(
            adapter: String = "one",
            model: String = "m-2026-02-03",
            repo: String = "p",
            kind: String = "tools",
        ) =
            history.key(
                repo,
                ProviderProfile.Identity(
                    "conn",
                    "uri",
                    ProviderProfile.Protocol.CHAT_COMPLETIONS,
                    adapter,
                    model,
                    "high",
                    "options",
                ),
                "worker",
                kind,
                "tools/1",
            )
        val first = key()!!
        val sample = history.reset(first, true)
        history.record(sample, "A", Observation.ARGUMENTS)
        history.record(sample, "A", Observation.PASSED)
        history.record(sample, "B", Observation.ARGUMENTS)
        history.record(sample, "C", Observation.PASSED)
        same(0, history.read(first).successes)
        val restricted = history.read(first)
        same(2, restricted.failures)
        same(3, restricted.sample)
        same(null, key(model = "alias"))
        same(0, history.read(key("two")!!).size)
        same(0, history.read(key(repo = "other")!!).size)
        same(0, history.read(key(kind = "line")!!).size)
        listOf("SDK", "timeout", "refusal").forEach { history.record(sample, it, null) }
        same(restricted, history.read(first))
        val capability =
            ProviderProfile.Evidence(
                ProviderProfile.Support.YES,
                ProviderProfile.Support.YES,
                ProviderProfile.Source.SETTINGS,
                "v",
            )
        val profile =
            ProviderProfile(
                ProviderProfile.Identity(
                    "conn",
                    "uri",
                    ProviderProfile.Protocol.CHAT_COMPLETIONS,
                    "one",
                    "m-2026-02-03",
                    "high",
                    "options",
                ),
                10000,
                1000,
                mapOf(
                    ProviderProfile.Feature.TEXT to capability,
                    ProviderProfile.Feature.TOOLS to capability,
                ),
            )
        val choice = CodingChoice(tools = true)
        fun route(current: Comparison) =
            choice.decide(
                profile,
                null,
                CapabilityPolicy.TASK,
                Access.FULL,
                false,
                6,
                current.limited,
            )
        same(Control.GUIDED, route(restricted).control)
        for (name in listOf("D", "E")) history.record(sample, name, Observation.PASSED)
        yes(!history.read(first).canRestore)
        history.record(sample, "F", Observation.PASSED)
        val ready = history.read(first)
        yes(ready.canRestore && ready.limited && ready.size == 5)
        same(Control.AUTONOMOUS, route(history.restore(ready)).control)
        same(Control.GUIDED, route(restricted).control)
        history.reset(first, false)
        history.record(sample, "G", Observation.PASSED)
        same(0, history.read(first).size)
    }
    test("A provider refusal cannot start a second request") {
        pilot {
            checkFiles()
            scenario.provider.then(FakeProvider.error(429, "retry"))
            yes(runCatching { run.submit(session, offer, null) }.isFailure)
            same(1, run.takeResult()!!.sends)
            same(1, scenario.provider.requests.size)
            yes(start in Files.readString(file))
        }
    }
    test("Changed bytes with the same test symptom still stop the run") {
        pilot {
            checkFiles()
            change("return Math.min(n, 99);")
            checkFiles()
            same(noProgress, run.takeResult()!!.message)
            same(0, scenario.provider.requests.size)
        }
    }
    test("One executor repairs the installed line, rechecks it and hands off only once") {
        pilot {
            val head = scenario.fixture.git.head(task.dir)
            same(WorkingFinding.TEST, checkFiles().finding)
            change(wrong, true)
            same(WorkingFinding.TEST, checkFiles().finding)
            val next = run.next(session, false)
            yes(next.envelope.blocks.single().before.trim() == wrong)
            yes(next.envelope.blocks.single().version != offer.envelope.blocks.single().version)
            yes("actual" in next.data && "limit" in next.data)
            yes("private runner text" !in next.data && "java PageSize" !in next.data)
            change(right, true)
            same(WorkingFinding.PASSED, checkFiles().finding)
            val report = run.takeResult()!!
            same(3, report.commands)
            same(2, report.sends)
            same(3, report.history.map { it.version }.distinct().size)
            same(1, report.repairs)
            same(null, run.takeResult())
            blocked { run.next(session, false) }
            val requests = scenario.provider.requests
            same(2, requests.size)
            same(1, requests.map { it.get("model") }.distinct().size)
            yes(requests.none { it.has("tools") })
            same(head, scenario.fixture.git.head(task.dir))
            yes(
                scenario.store.runs(task).sessions.isEmpty() &&
                    scenario.store.read(task).proofs.isEmpty()
            )
            val oracle =
                Files.readString(file).substringBefore("  public static void main") +
                    """
                    public static void main(String[] args) {
                      for (int n : new int[]{Integer.MIN_VALUE,-1,0,1,20,99,100,101,Integer.MAX_VALUE})
                        if (normalize(n) != (n < 1 ? 20 : n > 100 ? 100 : n)) throw new AssertionError(n);
                    }
                    }
                    """
                        .trimIndent()
            Files.writeString(task.dir.resolve("Boundary.java"), oracle)
            sh(task.dir, "java", "Boundary.java")
        }
    }
    test("A B A stops before a write, with no restore over the failed edit") {
        pilot {
            checkFiles()
            change(wrong)
            checkFiles()
            run.next(session, false)
            blocked { propose(start) }
            same(RepairPhase.DONE, run.snapshot().phase)
            yes(wrong in Files.readString(file))
            same(0, run.snapshot().sends)
        }
    }
    test("Compiler progress can reach a failing test and then pass without granting review") {
        pilot {
            checkFiles()
            change("return unknown(n);")
            same(WorkingFinding.COMPILER, checkFiles().finding)
            same(RepairPhase.NEXT, run.snapshot().phase)
            run.next(session, false)
            change(wrong)
            checkFiles()
            run.next(session, false)
            change(right)
            same(WorkingFinding.PASSED, checkFiles().finding)
            same(2, run.snapshot().repairs)
            same(0, scenario.provider.requests.size)
        }
    }
    test("One grant cannot repeat an invalid response or spend a reserved command") {
        pilot(RepairLimits(sends = 1)) {
            checkFiles()
            scenario.provider.then(FakeProvider.text("broken"))
            blocked { run.submit(session, offer, null) }
            blocked { run.next(session, true) }
            same(1, run.snapshot().sends)
            same(1, scenario.provider.requests.size)
            same(0, run.snapshot().changes)
        }
        pilot(RepairLimits(commands = 1)) {
            checkFiles()
            same(repairLimit, run.takeResult()!!.message)
            blocked { propose(right) }
            same(0, scenario.provider.requests.size)
        }
    }
    test("An untracked file after preview blocks the command and releases the task once") {
        pilot {
            val pending = run.preview(session)
            Files.writeString(task.dir.resolve("new.txt"), "new")
            val error = runCatching { run.run(session, pending, true) }.exceptionOrNull()
            yes(error is TaskFailure)
            same(RepairPhase.DONE, run.snapshot().phase)
            same(0, run.snapshot().commands)
            val desk = scenario.desk
            val request = session.request
            onBoard {
                val owners = session.app.diagnosticTasks
                yes(owners.add(task.id))
                desk.finishRepair(request, run)
                yes(task.id !in owners && desk.lastRepair(request)?.phase == RepairPhase.DONE)
                yes(owners.add(task.id))
                desk.finishRepair(request, run)
                yes(owners.remove(task.id))
            }
        }
    }
    test("One format retry uses a fresh envelope and the same physical counter") {
        pilot {
            checkFiles()
            scenario.provider.then(FakeProvider.text("broken"))
            blocked { run.submit(session, offer, null) }
            same(RepairPhase.FORMAT, run.snapshot().phase)
            yes(run.next(session, true).envelope.step != offer.envelope.step)
            scenario.provider.then(FakeProvider.text("broken again"))
            blocked { run.submit(session, run.offer, null) }
            same(2, run.takeResult()!!.sends)
            same(2, scenario.provider.requests.size)
            yes(start in Files.readString(file))
        }
    }
    test("Revocation, a late command, refusal or timeout reserve cannot start another step") {
        pilot {
            val preview = run.preview(session)
            blocked { run.run(session, preview, false) }
            blocked { run.run(session, preview, true) }
            same(0, run.snapshot().commands)
        }
        pilot(RepairLimits(seconds = 5)) {
            blocked { run.preview(session) }
            same(RepairPhase.DONE, run.snapshot().phase)
        }
        pilot {
            checkFiles()
            val p = propose(wrong)
            live = false
            blocked { run.apply(session, p, p.diff) }
            yes(start in Files.readString(file))
        }
    }
    test("A slow refresh consumes the check reserve before the final write") {
        pilot(RepairLimits(seconds = 125)) {
            checkFiles()
            val p = propose(wrong)
            advance = 6_000_000_000L
            blocked { run.apply(session, p, p.diff) }
            same(repairLimit, run.takeResult()!!.message)
            yes(start in Files.readString(file))
        }
    }
    test("Stale checks and stale markers cannot authorize corrections") {
        pilot {
            checkFiles()
            change(wrong)
            checkFiles()
            run.next(session, false)
            blocked { run.submit(session, run.offer, reply(right, offer)) }
            same(RepairPhase.DONE, run.snapshot().phase)
            yes(wrong in Files.readString(file))
        }
        pilot {
            checkFiles()
            change(wrong)
            checkFiles()
            Files.writeString(file, "// human")
            blocked { run.next(session, false) }
            same("// human", Files.readString(file))
        }
    }
}
