// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import yuphy.desktop.application.git.blocked
import yuphy.desktop.application.spec.*
import yuphy.desktop.domain.spec.*
import yuphy.desktop.infrastructure.system.UserProcesses
import yuphy.desktop.testing.*
import yuphy.desktop.ui.tasks.Scenario
import yuphy.desktop.ui.tasks.scenario
import yuphy.engine.api.Access
import yuphy.engine.common.Cancel
import yuphy.engine.process.ProcessLauncher

internal fun Scenario.workingSession(path: String = "Example.kt"): EditSession {
    val version = approve()
    val request =
        CodeRequest(
            version,
            spec.criteria.single().id,
            CodeScope("", path, 1),
            CodingChoice(),
            Recipients(assignment.worker),
            Access.ASK,
            Automation(),
            null,
            null,
        )
    return EditSession(fixture.app, request, emptyMap(), Cancel()) { true }
}

private val sample =
    """
    class PageSizeExample {
        public static void main(String[] args) {
            int value=normalize(-1);
            if (value == 20) System.out.println("checking how to handle connection refused");
            System.out.println("YUPHY_TEST " + args[0] + " limit " +
                (value == 20 ? "PASS" : "FAIL expected=20 actual=" + value));
            if (value != 20) throw new AssertionError(value);
        }
        static int normalize(int size) {
            return Math.min(size, 100);
        }
    }
    """
        .trimIndent()

internal fun workingTests() {
    test("Only a complete event with the right invocation and test ID counts") {
        val id = UUID.randomUUID()
        val input = Procedure("bash runner {run}", listOf("A", "B"))
        val command = CommandCheck("test", TrialCheckState.EXITED, 0)
        val pass = "YUPHY_TEST $id A PASS\n"
        fun signals(text: String, process: CommandCheck = command): Map<String, TestObservation> {
            val stream = TestSignals(input, id)
            stream.observe(text)
            return stream.finish(process).second
        }
        for (text in
            listOf(
                "",
                pass + pass,
                pass.replace("$id", "${UUID.randomUUID()}"),
                pass + "YUPHY_TEST $id C PASS",
                pass + "[…]",
                pass.repeat(60000),
            )) same(TestSignal.UNKNOWN, signals(text).getValue("A").state)
        same(TestSignal.PASSED, signals(pass).getValue("A").state)
        same(TestSignal.UNKNOWN, signals(pass).getValue("B").state)
        same(TestSignal.SKIPPED, signals(pass.replace("PASS", "SKIP")).getValue("A").state)
        same(TestSignal.UNKNOWN, signals(pass, command.copy(exitCode = null)).getValue("A").state)
        val stream = TestSignals(input, id)
        stream.observe("first\n" + "x".repeat(2200000) + "\nlast")
        val output = stream.finish(command).first.output
        yes(
            output.length <= 3000 &&
                output.startsWith("first") &&
                output.endsWith("last") &&
                "[…]" in output
        )
        yes(!input.copy(outputs = listOf("build/../Main.java")).valid)
        yes(!input.copy(seconds = 121).valid && !input.copy(tests = listOf("A", "A")).valid)
    }
    test(
        "PageSize runs baseline and two distinct edits, with no formal proof, remote call or commit"
    ) {
        scenario {
            val file = task.dir.resolve("PageSizeExample.java")
            Files.writeString(file, sample)
            sh(task.dir, "git", "add", ".")
            sh(task.dir, "git", "commit", "-qm", "sample")
            val session = workingSession("PageSizeExample.java")
            val profile = Procedure("java PageSizeExample.java {run}", listOf("limit"))
            val head = fixture.git.head(task.dir)
            val book = store.read(task)
            fun checkVersion(baseline: Boolean = false) =
                WorkingCheck.prepare(session, profile, baseline).run(session, true)
            val initial = checkVersion(true)
            same(1, initial.command.exitCode)
            same(WorkingFinding.TEST, initial.finding)
            val text = Files.readString(file)
            val source = ExactSource(Files.readAllBytes(file), 10, 10)
            fun change(before: String, after: String) {
                val bytes = Files.readAllBytes(file)
                val block = ExactSource(bytes, 10, 10)
                Files.write(file, block.apply(listOf(Replacement("F1", "V1", before, after))))
            }
            val before = source.selection.trim()
            same("return Math.min(size, 100);", before)
            val wrong = "return Math.max(1, Math.min(size, 100));"
            change(before, wrong)
            blocked { WorkingCheck.prepare(session, profile, true) }
            val first = checkVersion()
            same(1, first.command.exitCode)
            same(" expected=20 actual=1", first.tests.getValue("limit").values)
            yes(initial.tests != first.tests)
            blocked { change(before, "return 0;") }
            val correct = "return size <= 0 ? 20 : Math.min(size, 100);"
            change(wrong, correct)
            val last = checkVersion()
            same(text.replace(before, correct), Files.readString(file))
            same(3, setOf(initial, first, last).map { it.version.inputs }.distinct().size)
            same(0, last.command.exitCode)
            same(WorkingFinding.PASSED, last.finding)
            yes(last.difference("limit", initial) != first.difference("limit", initial))
            val note = WorkingCheck.note(session, profile, last)!!
            same("PageSizeExample.java", note.address)
            yes(!note.toString().contains("java PageSize"))
            same(null, WorkingCheck.note(session, profile.copy(seconds = 6), last))
            same(book, store.read(task))
            same(head, fixture.git.head(task.dir))
            same(null, TrialStorage(fixture.app, task.origin).read())
            yes(provider.requests.isEmpty())
            sh(task.dir, "git", "add", ".")
            sh(task.dir, "git", "commit", "-qm", "fixed")
            same(null, WorkingCheck.note(session, profile, last))
            yes(store.read(task).proofs.isEmpty())
        }
    }
    test(
        "ASK rejection, process ceilings, secrets and input changes invalidate the exact preview"
    ) {
        scenario {
            val session = workingSession()
            val marker = task.dir.resolve("started")
            val input = Procedure("echo ran > started", listOf("Example"))
            fun prepare() = WorkingCheck.prepare(session, input)
            val declined = prepare()
            blocked { declined.run(session, false) }
            blocked { declined.run(session, true) }
            blocked {
                WorkingCheck.prepare(session, input.copy(command = "echo password=secretValue"))
            }
            for (access in listOf(Access.EDIT, Access.READ)) {
                val limited =
                    EditSession(
                        fixture.app,
                        session.request.copy(access = access),
                        emptyMap(),
                        Cancel(),
                    ) {
                        true
                    }
                blocked { WorkingCheck.prepare(limited, input) }
            }
            val limited =
                EditSession(
                    fixture.app,
                    session.request.copy(choice = CodingChoice(readOnly = true)),
                    emptyMap(),
                    Cancel(),
                ) {
                    true
                }
            blocked { WorkingCheck.prepare(limited, input) }
            val preview = prepare()
            Files.writeString(task.dir.resolve("скрипт 1.sh"), "exit 0")
            blocked { preview.run(session, true) }
            val staged = prepare()
            sh(task.dir, "git", "add", ".")
            blocked { staged.run(session, true) }
            val revoked = prepare()
            fixture.app.settings.update { it.copy(access = "edit") }
            blocked { revoked.run(session, true) }
            yes(Files.notExists(marker))
        }
    }
    test(
        "Dirty Kotlin source, reported failures, ignored outputs and changed scripts are separate"
    ) {
        scenario {
            val script =
                """
                echo 'password=hidden-example'
                echo "YUPHY_TEST $1 previous FAIL"
                if grep -q 'bad' Example.kt; then
                  echo "YUPHY_TEST $1 added FAIL"
                else
                  echo "YUPHY_TEST $1 added PASS"
                fi
                mkdir -p build
                echo output > build/report.xml
                exit 1
                """
                    .trimIndent()
            fixture.change(task, "run.sh" to script, ".gitignore" to "build/\n")
            val session = workingSession()
            val input =
                Procedure(
                    "bash run.sh {run}",
                    listOf("previous", "added"),
                    listOf("build/report.xml"),
                )
            val baseline = WorkingCheck.prepare(session, input, true).run(session, true)
            same(WorkingFinding.TEST, baseline.finding)
            val source = task.dir.resolve("Example.kt")
            Files.writeString(source, "fun bad() = 1")
            val latest = WorkingCheck.prepare(session, input).run(session, true)
            yes("hidden-example" !in latest.command.output)
            yes(latest.verified)
            yes(latest.difference("added", baseline) != latest.difference("previous", baseline))
            val scriptChanged = WorkingCheck.prepare(session, input)
            Files.writeString(task.dir.resolve("run.sh"), "exit 0")
            blocked { scriptChanged.run(session, true) }
            val modified = WorkingCheck.prepare(session, input).run(session, true)
            yes(!modified.comparable(baseline))
            fun run(command: String, timeout: Int = 10) =
                WorkingCheck.prepare(
                        session,
                        Procedure(command, listOf("added"), seconds = timeout),
                    )
                    .run(session, true)
            same(WorkingFinding.PARTIAL, run("echo success").finding)
            same(WorkingFinding.ENVIRONMENT, run("echo 'connection refused' && exit 1").finding)
            same(WorkingFinding.ENVIRONMENT, run("exit 127").finding)
            same(WorkingFinding.COMPILER, run("echo 'cannot find symbol' && exit 1").finding)
            val timeout = run("sleep 10", 1)
            same(TrialCheckState.TIMEOUT, timeout.command.state)
            same(null, timeout.command.exitCode)
            val altered = run("echo changed > Example.kt")
            same(0, altered.command.exitCode)
            yes(!altered.verified)
            same(WorkingFinding.INCONCLUSIVE, altered.finding)
        }
    }
    test("A new candidate or approved revision makes a preview and a completed check stale") {
        scenario {
            fixture.independent()
            val trial = fixture.build()
            val session = workingSession()
            val input = Procedure("echo ok", listOf("example"))
            val first = WorkingCheck.prepare(session, input)
            val completed = WorkingCheck.prepare(session, input).run(session, true)
            yes(WorkingCheck.note(session, input, completed) != null)
            fixture.trial.discard(trial, true)
            blocked { first.run(session, true) }
            same(null, WorkingCheck.note(session, input, completed))
            val next = WorkingCheck.prepare(session, input)
            val version = session.request.version
            store.approve(task, version.outline, version.key, true)
            blocked { next.run(session, true) }
            yes(store.read(task).proofs.isEmpty())
        }
    }
    workingInterruptions()
}

private class StopDiagnostic(private val real: ProcessLauncher = UserProcesses()) :
    ProcessLauncher by real {
    var stop: Cancel? = null

    override fun startWithEnvironment(
        command: List<String>,
        env: Map<String, String>,
        workDir: Path,
    ): Process {
        if (command.none { "trial-scripts" in it })
            return real.startWithEnvironment(command, env, workDir)
        val token = stop ?: throw java.io.IOException("private")
        return real.startWithEnvironment(command, env, workDir).also { token.cancel() }
    }
}

private fun workingInterruptions() {
    test("Process start failure and cancellation never confirm selected tests") {
        val launcher = StopDiagnostic()
        TrialFixture(launcher).use { fixture ->
            fixture.enableChecks()
            Scenario(fixture).use {
                val session = it.workingSession()
                val input = Procedure("echo run", listOf("case"))
                val failed = WorkingCheck.prepare(session, input).run(session, true)
                same(TrialCheckState.ERROR, failed.command.state)
                same(null, failed.command.exitCode)
                yes("private" !in failed.command.output)
                launcher.stop = session.cancel
                val stopped = WorkingCheck.prepare(session, input).run(session, true)
                same(TrialCheckState.CANCELLED, stopped.command.state)
                same(WorkingFinding.INCONCLUSIVE, stopped.finding)
            }
        }
    }
}
