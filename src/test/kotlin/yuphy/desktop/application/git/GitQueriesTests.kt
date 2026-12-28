// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.git

import java.nio.file.Files
import java.nio.file.Path
import yuphy.desktop.application.project.TrialFixture
import yuphy.desktop.common.WINDOWS
import yuphy.desktop.infrastructure.system.UserProcesses
import yuphy.desktop.testing.*
import yuphy.engine.process.ProcessLauncher
import yuphy.engine.testing.FakeProvider

private class CountGit(private val delegate: ProcessLauncher = UserProcesses()) :
    ProcessLauncher by delegate {
    var calls = 0
    var objectQueries = 0

    override fun startSeparate(
        command: List<String>,
        env: Map<String, String>,
        workDir: Path,
    ): Process {
        calls++
        if ("cat-file" in command) objectQueries++
        return delegate.startSeparate(command, env, workDir)
    }
}

internal fun gitQueriesTests() {
    test(
        "One query per checkout reads its paths and the next verification sees locks and branches"
    ) {
        val count = CountGit()
        val b = Bench(FakeProvider(0), count)
        try {
            val git = TaskTrees(b.services)
            val repo = b.taskRepo()
            val task = git.create(repo, "main", "one", "goal")
            val admin = git.admin(task.dir)
            count.calls = 0
            git.verify(task)
            yes(count.calls <= 4, "verification started Git ${count.calls} times")
            val lock = Files.createFile(admin.resolve("index.lock"))
            blocked { git.verify(task) }
            Files.delete(lock)
            sh(task.dir, "git", "switch", "-qc", "another")
            blocked { git.verify(task) }
            sh(task.dir, "git", "switch", "-q", task.branch)
            git.verify(task)
            blocked { git.repository(Files.createDirectory(repo.resolve("nested"))) }
        } finally {
            b.close()
        }
    }
    test("Git paths with spaces, Cyrillic and embedded line breaks keep the correct repository") {
        val b = Bench(FakeProvider(0))
        try {
            val git = TaskTrees(b.services)
            val name = if (WINDOWS) "Проект и данные" else "Проект\nи данные"
            val repo = Files.move(b.taskRepo(), b.dir.resolve(name)).toRealPath()
            same(repo.resolve(".git").toRealPath(), git.repository(repo))
            git.verify(git.create(repo, "main", "one", "goal"))
        } finally {
            b.close()
        }
    }
    test("A successful cat-file process with a missing or non-commit object is not approval") {
        val count = CountGit()
        val b = Bench(FakeProvider(0), count)
        try {
            val repo = b.taskRepo()
            val git = TaskTrees(b.services)
            val head = git.head(repo)
            val tree = git.run(repo, "rev-parse", "HEAD^{tree}")
            yes(!git.areCommits(repo, listOf(head, "0".repeat(head.length))))
            yes(!git.areCommits(repo, listOf(tree, head)))
            yes(!git.areCommits(repo, listOf(head + "\n" + head)))
            yes(!git.areCommits(repo, emptyList()))
            same(2, count.objectQueries)
        } finally {
            b.close()
        }
    }
    test("Trial checks every pinned object in one batch and rejects a changed source") {
        val count = CountGit()
        TrialFixture(count).use { f ->
            f.independent()
            val plan = f.build().plan
            count.objectQueries = 0
            f.trial.verify(plan)
            same(1, count.objectQueries)
            sh(f.a.dir, "git", "commit", "--allow-empty", "-qm", "moved")
            blocked { f.trial.verify(plan) }
        }
    }
}
