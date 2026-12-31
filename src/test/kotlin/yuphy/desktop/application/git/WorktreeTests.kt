// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.git

import java.nio.file.Files
import java.nio.file.Path
import yuphy.desktop.testing.*
import yuphy.engine.common.Cancel
import yuphy.engine.testing.FakeProvider

internal fun Bench.taskRepo(): Path {
    val repo = Files.createDirectory(dir.resolve("Мой Проект"))
    sh(repo, "git", "init", "-q", "-b", "main")
    Files.writeString(repo.resolve("Example.kt"), "base\n")
    Files.writeString(repo.resolve(".gitignore"), "*.local\n")
    sh(repo, "git", "add", ".")
    sh(repo, "git", "commit", "-qm", "base")
    return repo
}

internal fun blocked(action: () -> Unit) {
    val failure = runCatching { action() }.exceptionOrNull()
    yes(
        failure is IllegalStateException || failure is IllegalArgumentException,
        "expected refusal, got $failure",
    )
}

fun worktreeTests() {
    test("The Commit panel reads a diagnostic in a fixed Git locale, even on a Russian desktop") {
        val launcher = yuphy.desktop.infrastructure.system.UserProcesses()
        var fixedLocale = false
        val translated =
            object : yuphy.engine.process.ProcessLauncher by launcher {
                override fun start(command: List<String>, workDir: Path): Process =
                    launcher.startWithEnvironment(
                        command,
                        launcher.environment() + ("LANGUAGE" to "ru"),
                        workDir,
                    )

                override fun startSeparate(
                    command: List<String>,
                    env: Map<String, String>,
                    workDir: Path,
                ): Process {
                    if ("--show-toplevel" in command) fixedLocale = env["LANGUAGE"] == "en"
                    return launcher.startSeparate(command, mapOf("LANGUAGE" to "ru") + env, workDir)
                }
            }
        val b = Bench(FakeProvider(0), translated)
        try {
            val folder = Files.createDirectory(b.dir.resolve("Нет репозитория"))
            val state = WorkingTreeReader(b.services, folder).read()
            yes(!state.repository && !state.unavailable && fixedLocale)
        } finally {
            b.close()
            b.provider.close()
        }
    }

    test("Git setup distinguishes a folder, empty repository, missing remote and usable base") {
        val b = Bench(FakeProvider(0))
        try {
            val dir = Files.createDirectory(b.dir.resolve("Проект без базы"))
            val trees = TaskTrees(b.services)
            val pr = yuphy.desktop.application.project.PlatformRepository(b.services, dir)
            val reader = WorkingTreeReader(b.services, dir)
            same(GitReadiness.MISSING, trees.readiness(dir))
            yes(!reader.read().repository && !reader.read().unavailable)
            yes(runCatching { pr.snapshot() }.exceptionOrNull() is MissingRepository)
            yes(!missingRepository("fatal: detected dubious ownership in repository"))
            yes(!missingRepository("fatal: not a git repository: broken/.git"))
            same(GitReadiness.UNAVAILABLE, trees.readiness(dir.resolve("not here")))
            sh(dir, "git", "init", "-q", "-b", "main")
            same(GitReadiness.UNBORN, trees.readiness(dir))
            yes(reader.read().unborn)
            yes(pr.snapshot().servers.isEmpty())
            sh(dir, "git", "commit", "--allow-empty", "-qm", "base")
            same(GitReadiness.READY, trees.readiness(dir))
            yes(!reader.read().unborn && !reader.read().unavailable)
            yes(pr.snapshot().servers.isEmpty())
        } finally {
            b.close()
            b.provider.close()
        }
    }

    interruptedTaskTest()
    test("Interruption before worktree creation allows the same planned ID to be bound again") {
        val stop = Cancel()
        val b = Bench(FakeProvider(0), InterruptAdd(stop, before = true))
        try {
            val repo = b.taskRepo()
            val id = java.util.UUID.randomUUID().toString()
            val failed = runCatching {
                TaskTrees(b.services, stop).create(repo, "main", "Plan", "Test", id = id)
            }
            yes(failed.exceptionOrNull() is Cancel.Cancelled)
            val trees = TaskTrees(b.services)
            yes(trees.list(repo).isEmpty())
            same(id, trees.create(repo, "main", "Plan", "Test", id = id).id)
        } finally {
            b.close()
            b.provider.close()
        }
    }
    val b = Bench(FakeProvider(0))
    try {
        val repo = b.taskRepo()
        val trees = TaskTrees(b.services)
        val sha = trees.head(repo)
        Files.writeString(repo.resolve("Example.kt"), "private")
        test("Two tasks pin the same base without touching the checkout or existing branches") {
            val a = trees.create(repo, "main", "A", "goal")
            val other = trees.create(repo, sha, "B", "goal", "branch-b")
            same(sha, a.base)
            same(sha, other.base)
            yes(a.branch != other.branch && a.dir != other.dir)
            for (task in listOf(a, other)) {
                trees.verify(task)
                same("base\n", Files.readString(task.dir.resolve("Example.kt")))
            }
            blocked { trees.create(repo, "main", "C", "goal", "branch-b") }
            blocked { trees.create(repo, "../main", "D", "goal") }
            blocked { trees.create(repo, "main", "D", "goal", "../bad") }
            same(listOf(a, other), TaskTrees(b.services).list(repo))
            same("private", Files.readString(repo.resolve("Example.kt")))
            same("main", trees.branch(repo))
            same(sha, trees.head(repo))
            blocked { trees.remove(a.copy(path = repo.toString()), true) }
            blocked { trees.remove(a.copy(path = other.path), true) }
            blocked { trees.remove(other, false) }
            val open = b.services.projects.open(other.dir)
            blocked { trees.remove(other, true) }
            b.services.projects.close(open)
            val ignored = Files.writeString(other.dir.resolve("draft.local"), "mine")
            blocked { trees.remove(other, true) }
            Files.delete(ignored)
            trees.remove(other, true)
            yes(Files.notExists(other.dir))
            same(sha, sh(repo, "git", "rev-parse", "branch-b").trim())
            Files.writeString(a.dir.resolve("Example.kt"), "mine")
            blocked { trees.remove(a, true) }
            same("mine", Files.readString(a.dir.resolve("Example.kt")))
            same(listOf(a), trees.list(repo))
        }
        test("Incomplete setup, switched branch, cancelled Git and unfinished merge fail closed") {
            val t = trees.create(repo, "HEAD", "other", "test")
            val admin = trees.admin(t.dir)
            val merge = Files.writeString(admin.resolve("MERGE_HEAD"), sha)
            blocked { trees.remove(t, true) }
            Files.delete(merge)
            sh(t.dir, "git", "switch", "-c", "foreign")
            blocked { trees.remove(t, true) }
            sh(t.dir, "git", "switch", t.branch)
            Files.delete(admin.resolve("yuphy-task"))
            yes(t in TaskTrees(b.services).list(repo))
            blocked { trees.verify(t) }
            blocked { trees.remove(t, true) }
            val stop = Cancel().apply { cancel() }
            yes(
                runCatching { TaskTrees(b.services, stop).create(repo, sha, "stop", "goal") }
                    .exceptionOrNull() is Cancel.Cancelled
            )
            yes(Files.exists(t.dir))
        }
    } finally {
        b.close()
        b.provider.close()
    }
}

/** Interrupt on either side of the checkout creation boundary. */
private class InterruptAdd(
    val cancel: Cancel,
    val before: Boolean = false,
    private val launcher: yuphy.engine.process.ProcessLauncher =
        yuphy.desktop.infrastructure.system.UserProcesses(),
) : yuphy.engine.process.ProcessLauncher by launcher {
    override fun startSeparate(
        command: List<String>,
        env: Map<String, String>,
        workDir: Path,
    ): Process {
        if (before && !cancel.isCancelled && "worktree" in command && "add" in command) {
            cancel.cancel()
            throw java.io.IOException("Stopped before starting Git")
        }
        val process = launcher.startSeparate(command, env, workDir)
        if (!before && "worktree" in command && "add" in command) {
            same(0, process.waitFor())
            cancel.cancel()
        }
        return process
    }
}

private fun interruptedTaskTest() =
    test("Interruption after git worktree add never retries or deletes the partial checkout") {
        val stop = Cancel()
        val b = Bench(FakeProvider(0), InterruptAdd(stop))
        try {
            val repo = b.taskRepo()
            val trees = TaskTrees(b.services, stop)
            yes(
                runCatching { trees.create(repo, "main", "unfinished", "test") }.exceptionOrNull()
                    is Cancel.Cancelled
            )
            val again = TaskTrees(b.services)
            val receipt = again.list(repo).single()
            same("main", again.branch(repo))
            same("base\n", Files.readString(receipt.dir.resolve("Example.kt")))
            blocked { again.verify(receipt) }
            blocked { again.remove(receipt, true) }
            same(receipt, again.list(repo).single())
        } finally {
            b.close()
            b.provider.close()
        }
    }
