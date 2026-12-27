// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.nio.file.Files
import java.nio.file.Path
import yuphy.desktop.application.git.blocked
import yuphy.desktop.infrastructure.system.UserProcesses
import yuphy.desktop.testing.*
import yuphy.engine.common.Cancel
import yuphy.engine.process.ProcessLauncher

internal fun TrialFixture.enableChecks() {
    app.settings.update {
        it.copy(gitProjects = setOf(app.projects.describe(repo).key()), access = "ask")
    }
}

private fun TrialFixture.execute(run: TrialResult, config: CheckInput, cancel: Cancel = Cancel()) =
    CheckedTrial.run(app, repo, run, config, true, cancel)

private class NoExit(private val real: ProcessLauncher = UserProcesses()) :
    ProcessLauncher by real {
    override fun startWithEnvironment(
        command: List<String>,
        env: Map<String, String>,
        workDir: Path,
    ): Process {
        if (workDir.fileName.toString().startsWith("trial-"))
            throw java.io.IOException("provider-private")
        return real.startWithEnvironment(command, env, workDir)
    }
}

private class StopShell(private val real: ProcessLauncher = UserProcesses()) :
    ProcessLauncher by real {
    var stop: Cancel? = null

    override fun startWithEnvironment(
        command: List<String>,
        env: Map<String, String>,
        workDir: Path,
    ): Process {
        val process = real.startWithEnvironment(command, env, workDir)
        if (workDir.fileName.toString().startsWith("trial-")) stop?.cancel()
        return process
    }
}

internal fun gateTests() {
    test("Required checks get tool paths but no private login variables") {
        val real = UserProcesses()
        val launcher =
            object : ProcessLauncher by real {
                override fun environment() =
                    real.environment() +
                        mapOf("JAVA_HOME" to "tool directory", "GATE_PRIVATE" to "synthetic")
            }
        TrialFixture(launcher).use { f ->
            with(f) {
                enableChecks()
                independent()
                val script =
                    """test -z "${'$'}GATE_PRIVATE" && test "${'$'}JAVA_HOME" = "tool directory" && git rev-parse HEAD"""
                val checked = execute(build(), CheckInput(listOf(script), 15))
                val report = checked.result.checks!!
                yes(report.passed)
                same(checked.result.candidate!!.commit, report.commands.single().output.trim())
            }
        }
    }
    test(
        "Git combines an incompatible API and client, a real test fails, only a corrected and reviewed candidate advances the selected target"
    ) {
        TrialFixture().use { f ->
            with(f) {
                enableChecks()
                change(a, "api.txt" to "v2\n")
                change(b, "client.txt" to "v1\n")
                val input =
                    CheckInput(
                        listOf("git diff --no-index --quiet -- api.txt client.txt", "echo done"),
                        15,
                    )
                val run = build()
                val failed = execute(run, input)
                val report = failed.result.checks!!
                same(1, report.commands.first().exitCode)
                same(TrialCheckState.NOT_RUN, report.commands.last().state)
                yes(!report.passed)
                blocked { failed.review() }
                blocked { trial.accept(failed, input, true) }
                same(main.head, git.head(repo))
                trial.discard(failed.result, true)
                change(b, "client.txt" to "v2\n")
                val next = build()
                val verified = execute(next, input)
                val result = verified.result
                yes(result.checks!!.passed)
                same(listOf(0, 0), result.checks.commands.map { it.exitCode })
                yes("done" in result.checks.commands.last().output)
                same(main.head, git.head(repo))
                blocked { trial.accept(verified, input, true) }
                verified.review()
                blocked { trial.accept(verified, input, false) }
                same(main.head, git.head(repo))
                val refs = sources
                val accepted = trial.accept(verified, input, true)
                same(TrialState.ACCEPTED, accepted.state)
                same(next.candidate!!.commit, git.head(repo))
                same("v2\n", Files.readString(repo.resolve("client.txt")))
                same(refs.map { it.head }, listOf(a, b).map { git.head(it.dir) })
                same(accepted, TrialIntegration(app, repo).latest())
                blocked { trial.accept(verified, input, true) }
                trial.discard(accepted, true)
            }
        }
    }
    test(
        "No automatic command, permission bypass, secret in logs, empty success or replay of a saved gate"
    ) {
        TrialFixture().use { f ->
            with(f) {
                independent()
                enableChecks()
                val run = build()
                val dir = Path.of(run.folder!!)
                val marker = dir.resolve("marker")
                val write = CheckInput(listOf("echo test > marker"), 20)
                blocked { CheckedTrial.run(app, repo, run, write, false) }
                blocked { execute(run, CheckInput(emptyList(), 10)) }
                blocked { execute(run, CheckInput(listOf("echo test-key"), 10)) }
                blocked { execute(run, CheckInput(listOf("echo password=supersecret123"), 10)) }
                app.settings.update { it.copy(access = "read") }
                blocked { execute(run, write) }
                app.settings.update { it.copy(access = "edit") }
                blocked { execute(run, write) }
                yes(Files.notExists(marker))
                enableChecks()
                val input = CheckInput(listOf("echo test\"-key\""), 10)
                val pass = execute(run, input)
                val restored = TrialIntegration(app, repo).latest()!!
                same(pass.result, restored)
                val text = restored.checks!!.commands.single().output
                yes("test-key" !in text && "***" in text)
                val receipt =
                    app.dataDir().resolve(app.projects.describe(repo).key()).resolve("trial.json")
                yes("test-key" !in Files.readString(receipt))
                pass.review()
                pass.invalidate()
                blocked { trial.accept(pass, input, true) }
                blocked { execute(restored, write) }
                same(main.head, git.head(repo))
                yes(Files.notExists(marker))
            }
        }
    }
    test(
        "A timeout and cancellation remain distinct from a real exit code; later checks are not started"
    ) {
        val launcher = StopShell()
        TrialFixture(launcher).use { f ->
            with(f) {
                enableChecks()
                independent()
                val input = CheckInput(listOf("sleep 12", "echo later"), 1)
                val timed = execute(build(), input)
                val first = timed.result.checks!!.commands.first()
                same(TrialCheckState.TIMEOUT, first.state)
                same(null, first.exitCode)
                val stop = Cancel()
                launcher.stop = stop
                val cancelled = execute(timed.result, input, stop)
                yes(stop.isCancelled)
                val checks = cancelled.result.checks!!
                same(TrialCheckState.CANCELLED, checks.commands.first().state)
                same(null, checks.commands.first().exitCode)
                same(TrialCheckState.NOT_RUN, checks.commands.last().state)
                yes(!checks.passed)
                same(main.head, git.head(repo))
            }
        }
    }
    test(
        "Cancellation during final validation preserves the command exit but never grants approval"
    ) {
        TrialFixture().use { f ->
            with(f) {
                independent()
                enableChecks()
                val stop = Cancel()
                val input = CheckInput(listOf("git rev-parse HEAD"), 15)
                val interrupted =
                    CheckedTrial.run(app, repo, build(), input, true, stop) {
                        if (it.commands.single().passed) stop.cancel()
                    }
                val report = interrupted.result.checks!!
                same(0, report.commands.single().exitCode)
                yes(!report.passed)
                blocked { interrupted.review() }
                same(main.head, git.head(repo))
            }
        }
    }
    test("A process with no exit status cannot pass or leak launcher diagnostics") {
        TrialFixture(NoExit()).use { f ->
            with(f) {
                enableChecks()
                independent()
                val run = execute(build(), CheckInput(listOf("echo hello"), 5))
                val item = run.result.checks!!.commands.single()
                same(TrialCheckState.ERROR, item.state)
                same(null, item.exitCode)
                yes(!item.passed && "provider-private" !in item.output)
                yes(!item.copy(state = TrialCheckState.EXITED).passed)
                blocked { run.review() }
            }
        }
    }

    test(
        "A changed target, source, working tree, command list or task order cannot use an earlier success"
    ) {
        TrialFixture().use { f ->
            with(f) {
                independent()
                enableChecks()
                val input = CheckInput(listOf("git status --porcelain", "git rev-parse HEAD"), 10)
                var last = build()
                fun pass(): CheckedTrial {
                    val checked = execute(last, input)
                    last = checked.result
                    checked.review()
                    return checked
                }
                blocked {
                    execute(last.copy(plan = last.plan.copy(sources = sources.reversed())), input)
                }
                val changed = pass()
                blocked {
                    trial.accept(changed, input.copy(commands = input.commands.reversed()), true)
                }
                blocked { trial.accept(changed, input, true) }
                yes(!last.checks!!.matches(input.copy(seconds = 11)))
                val old = pass()
                val dirty = Files.writeString(repo.resolve("mine.txt"), "keep")
                blocked { trial.accept(old, input, true) }
                same("keep", Files.readString(dirty))
                Files.delete(dirty)
                blocked { trial.accept(old, input, true) }
                val candidate = pass()
                val local = Path.of(last.folder!!).resolve("Example.kt")
                Files.writeString(local, "changed")
                blocked { trial.accept(candidate, input, true) }
                same("changed", Files.readString(local))
                same(main.head, git.head(repo))
                Files.writeString(local, "base\n")
                val moved = pass()
                sh(a.dir, "git", "commit", "--allow-empty", "-qm", "new")
                blocked { trial.accept(moved, input, true) }
                same(main.head, git.head(repo))
                trial.discard(last, true)
                decide(a, true)
                val again = execute(build(), input)
                again.review()
                sh(repo, "git", "commit", "--allow-empty", "-qm", "updated")
                val newer = git.head(repo)
                blocked { trial.accept(again, input, true) }
                same(newer, git.head(repo))
                same(TrialState.STALE, trial.latest()!!.state)
            }
        }
    }
    test("Zero exit with a modified candidate stops the list and is stale, even after reopening") {
        TrialFixture().use { f ->
            with(f) {
                enableChecks()
                independent()
                val run =
                    execute(
                        build(),
                        CheckInput(listOf("echo changed > Example.kt", "echo should-not-run"), 10),
                    )
                same(TrialState.STALE, run.result.state)
                same(0, run.result.checks!!.commands.first().exitCode)
                same(TrialCheckState.NOT_RUN, run.result.checks.commands.last().state)
                blocked { run.review() }
                same(run.result, trial.latest())
                same("base\n", Files.readString(repo.resolve("Example.kt")))
                same(main.head, git.head(repo))
            }
        }
    }
}
