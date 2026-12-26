// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.nio.file.Files
import java.nio.file.Path
import yuphy.desktop.application.git.*
import yuphy.desktop.infrastructure.system.UserProcesses
import yuphy.desktop.testing.*
import yuphy.engine.common.Cancel
import yuphy.engine.process.ProcessLauncher
import yuphy.engine.testing.FakeProvider

internal class TrialFixture(launcher: ProcessLauncher = UserProcesses()) : AutoCloseable {
    val bench = Bench(FakeProvider(0), launcher)
    val app = bench.services
    val git = TaskTrees(app)
    val repo = bench.taskRepo()
    val store = DependencyStore(app, repo)
    val trial = TrialIntegration(app, repo)
    val main = trial.targets().single()
    val a = git.create(repo, "main", "A", "first", "agent/a")
    val b = git.create(repo, "main", "B", "second", "agent/b")
    val sources
        get() = listOf(a, b).map { it.trialSource(store.read().decisions.getValue(it.id)) }

    fun change(task: WorkTask, vararg files: Pair<String, String>) {
        for ((path, text) in files) Files.writeString(task.dir.resolve(path), text)
        sh(task.dir, "git", "add", ".")
        sh(task.dir, "git", "commit", "-qm", task.title)
        decide(task, true)
    }

    fun decide(task: WorkTask, accept: Boolean) {
        store.decide(git, TaskReview(git).inspect(task), taskProgress(null, false, false), accept)
    }

    fun independent() {
        change(a, "Мой файл.txt" to "A")
        change(b, "Other.txt" to "B")
    }

    fun build() = trial.build(main, sources)

    override fun close() {
        bench.close()
        bench.provider.close()
    }
}

private class StopCheckout(
    val stop: Cancel,
    private val delegate: ProcessLauncher = UserProcesses(),
) : ProcessLauncher by delegate {
    override fun startSeparate(
        command: List<String>,
        env: Map<String, String>,
        workDir: Path,
    ): Process {
        val process = delegate.startSeparate(command, env, workDir)
        if ("worktree" in command && "add" in command && "--detach" in command) {
            same(0, process.waitFor())
            stop.cancel()
        }
        return process
    }
}

internal fun trialTests() {
    test(
        "Trial combines two accepted sources in the chosen order without touching a dirty checkout, restores and cleans only its detached tree"
    ) {
        TrialFixture().use { f ->
            with(f) {
                independent()
                sh(repo, "git", "branch", "другая", main.head)
                val target = trial.targets().single { it.branch == "другая" }
                Files.writeString(repo.resolve("Example.kt"), "dirty")
                sh(repo, "git", "add", "Example.kt")
                Files.writeString(repo.resolve("Other.txt"), "private")
                val index = Files.readAllBytes(git.admin(repo).resolve("index"))
                val refs = trial.targets()
                val trialRun = trial.build(target, sources.reversed())
                val candidate = trialRun.candidate!!
                val dir = Path.of(trialRun.folder!!)
                same(0, trialRun.gitCode)
                same(target, trialRun.plan.target)
                same(sources.reversed(), trialRun.plan.sources)
                same("main", git.branch(repo))
                same("dirty", Files.readString(repo.resolve("Example.kt")))
                same("private", Files.readString(repo.resolve("Other.txt")))
                yes(index.contentEquals(Files.readAllBytes(git.admin(repo).resolve("index"))))
                same(refs, trial.targets())
                same(candidate.commit, git.head(dir))
                same(candidate.tree, git.run(dir, "rev-parse", "HEAD^{tree}"))
                same(1, git.result(dir, "symbolic-ref", "-q", "HEAD").code())
                same("A", Files.readString(dir.resolve("Мой файл.txt")))
                same("B", Files.readString(dir.resolve("Other.txt")))
                same(setOf("Мой файл.txt", "Other.txt"), trialRun.paths.toSet())
                same(trialRun, TrialIntegration(app, repo).latest())
                blocked { trial.discard(trialRun, false) }
                blocked { build() }
                val keep = Files.writeString(dir.resolve("keep.local"), "mine")
                blocked { trial.discard(trialRun, true) }
                same("mine", Files.readString(keep))
                same(TrialState.STALE, trial.latest()!!.state)
                Files.delete(keep)
                val marker = git.admin(dir).resolve("yuphy-trial")
                Files.writeString(marker, "foreign")
                blocked { trial.discard(trialRun, true) }
                yes(Files.exists(dir))
                Files.writeString(marker, trialRun.id)
                trial.discard(trialRun, true)
                yes(Files.notExists(dir))
                same(null, trial.latest())
                same(refs, trial.targets())
            }
        }
    }
    test("Trial combines disjoint hunks and identical edits without changing either original") {
        TrialFixture().use { f ->
            with(f) {
                val path = "Один файл.kt"
                val identical = "same.txt" to "identical"
                // Use an existing common base for the disjoint lines.
                val original = "start\n2\n3\n4\n5\n6\nend\n"
                Files.writeString(repo.resolve(path), original)
                sh(repo, "git", "add", ".")
                sh(repo, "git", "commit", "-qm", "lines")
                val tasks = listOf("C", "D").map { git.create(repo, "main", it, "change") }
                val first = original.replace("start", "first")
                val second = original.replace("end", "second")
                change(tasks.first(), path to first, identical)
                change(tasks.last(), path to second, identical)
                val current = trial.targets().single { it.branch == "main" }
                val result =
                    trial.build(
                        current,
                        tasks.map { it.trialSource(store.read().decisions.getValue(it.id)) },
                    )
                val dir = Path.of(result.folder!!)
                same(first.replace("end", "second"), Files.readString(dir.resolve(path)))
                same("identical", Files.readString(dir.resolve("same.txt")))
                same(original, Files.readString(repo.resolve(path)))
                same(first, Files.readString(tasks.first().dir.resolve(path)))
                same(second, Files.readString(tasks.last().dir.resolve(path)))
                trial.discard(result, true)
            }
        }
    }
    test(
        "Trial reports exact conflicted paths and stops before a third task without applying the other changes"
    ) {
        TrialFixture().use { f ->
            with(f) {
                val path = "Спорный файл.txt"
                change(a, "Example.kt" to "from A", path to "A", "first" to "A")
                change(b, "Example.kt" to "from B", path to "B", "second" to "B")
                val c = git.create(repo, "main", "C", "third")
                change(c, "third" to "C")
                val refs = trial.targets()
                val result =
                    trial.build(
                        main,
                        sources + c.trialSource(store.read().decisions.getValue(c.id)),
                    )
                same(TrialState.CONFLICT, result.state)
                same(1, result.gitCode)
                same(null, result.candidate)
                same(null, result.folder)
                same(1, result.steps.size)
                same(b.id, result.plan.sources[result.steps.size].id)
                same(setOf(path, "Example.kt"), result.paths.toSet())
                same("A", Files.readString(a.dir.resolve("first")))
                same("B", Files.readString(b.dir.resolve("second")))
                same("base\n", Files.readString(repo.resolve("Example.kt")))
                same(refs, trial.targets())
                same(result, TrialIntegration(app, repo).latest())
            }
        }
    }
    test("Trial refuses unconfirmed, dirty, repeated and stale selections and a changed target") {
        TrialFixture().use { f ->
            with(f) {
                independent()
                val items = sources
                blocked { trial.build(main, items.take(1)) }
                blocked { trial.build(main, items + items.first()) }
                blocked { trial.build(trial.targets().single { it.branch == a.branch }, items) }
                decide(b, false)
                blocked { trial.build(main, items) }
                decide(b, true)
                val dirty = Files.writeString(a.dir.resolve("other"), "mine")
                blocked { trial.build(main, items) }
                same("mine", Files.readString(dirty))
                Files.delete(dirty)
                change(a, "change.txt" to "new")
                blocked { trial.build(main, items) }
                sh(repo, "git", "commit", "--allow-empty", "-qm", "new target")
                blocked { build() }
                same(null, trial.latest())
            }
        }
    }
    test(
        "Stop after a real detached checkout cleans its verified folder, retains a record and permits a fresh run"
    ) {
        val stop = Cancel()
        TrialFixture(StopCheckout(stop)).use { f ->
            with(f) {
                independent()
                val original = git.run(repo, "worktree", "list", "--porcelain")
                val error =
                    runCatching { TrialIntegration(app, repo, stop).build(main, sources) }
                        .exceptionOrNull()
                yes(error is Cancel.Cancelled)
                same(TrialState.INTERRUPTED, trial.latest()!!.state)
                same(null, trial.latest()!!.folder)
                same(original, git.run(repo, "worktree", "list", "--porcelain"))
                val result = build()
                same(TrialState.READY, result.state)
                trial.discard(result, true)
            }
        }
    }

    test(
        "A source moving after the trial invalidates a saved candidate without modifying the folder"
    ) {
        TrialFixture().use { f ->
            with(f) {
                independent()
                val result = build()
                val dir = Path.of(result.folder!!)
                sh(b.dir, "git", "commit", "--allow-empty", "-qm", "moved")
                val stale = TrialIntegration(app, repo).latest()!!
                same(TrialState.STALE, stale.state)
                same(null, stale.candidate)
                same(result.candidate!!.commit, git.head(dir))
                trial.discard(stale, true)
                same(main.head, git.head(repo))
            }
        }
    }
}
