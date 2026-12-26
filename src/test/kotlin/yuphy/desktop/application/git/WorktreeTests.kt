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
