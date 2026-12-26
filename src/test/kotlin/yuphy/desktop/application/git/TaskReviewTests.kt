// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.git

import java.nio.file.Files
import java.nio.file.Path
import yuphy.desktop.testing.*
import yuphy.engine.common.Cancel
import yuphy.engine.testing.FakeProvider

fun taskReviewTests() {
    fun commit(dir: Path, path: String, text: String) {
        Files.writeString(dir.resolve(path), text)
        sh(dir, "git", "add", "-f", "--", path)
        sh(dir, "git", "commit", "-qm", "change")
    }
    test(
        "Review pins both heads, previews untracked files, keeps rejected work and merges independent changes"
    ) {
        val b = Bench(FakeProvider(0))
        try {
            val git = TaskTrees(b.services)
            val review = TaskReview(git)
            val dir = b.taskRepo()
            val a = git.create(dir, "main", "A", "test")
            val z = git.create(dir, "main", "B", "test")
            val file = "новый файл.txt"
            Files.writeString(z.dir.resolve(file), "new\n")
            val draft = review.inspect(z)
            same(listOf(file), draft.paths)
            same("" to "new\n", review.versions(draft, file))
            blocked { review.accept(draft, true) }
            commit(z.dir, file, "new\n")
            val stale = review.inspect(z)
            commit(a.dir, "Example.kt", "first\n")
            val view = review.inspect(a)
            same("base\n" to "first\n", review.versions(view, "Example.kt"))
            blocked { review.accept(view, false) }
            same(a.base, git.head(dir))
            val dirty = Files.writeString(dir.resolve("local.txt"), "mine")
            blocked { review.accept(view, true) }
            same("mine", Files.readString(dirty))
            Files.delete(dirty)
            val stop = Cancel().apply { cancel() }
            yes(
                runCatching { TaskReview(TaskTrees(b.services, stop)).accept(view, true) }
                    .exceptionOrNull() is Cancel.Cancelled
            )
            same(a.base, git.head(dir))
            review.accept(view, true)
            same(view.source, git.head(dir))
            yes(review.inspect(a).integrated)
            blocked { review.accept(stale, true) }
            blocked { review.versions(stale, file) }
            val both = review.inspect(z)
            review.accept(both, true)
            same("first\n", Files.readString(dir.resolve("Example.kt")))
            same("new\n", Files.readString(dir.resolve(file)))
            same(2, sh(dir, "git", "show", "-s", "--format=%P").trim().split(" ").size)
            yes(Files.exists(a.dir) && Files.exists(z.dir))
        } finally {
            b.close()
            b.provider.close()
        }
    }
    test("Conflicting edits, an ignored target, an index lock and stale task never change main") {
        val b = Bench(FakeProvider(0))
        try {
            val git = TaskTrees(b.services)
            val review = TaskReview(git)
            val dir = b.taskRepo()
            val a = git.create(dir, "main", "A", "test")
            commit(a.dir, "Example.kt", "agent\n")
            val old = review.inspect(a)
            commit(a.dir, "extra", "new")
            blocked { review.accept(old, true) }
            commit(dir, "Example.kt", "person\n")
            val current = git.head(dir)
            val both = review.inspect(a)
            blocked { review.accept(both, true) }
            same(current, git.head(dir))
            same("", sh(dir, "git", "status", "--porcelain"))
            same("agent\n", Files.readString(a.dir.resolve("Example.kt")))
            same("person\n", Files.readString(dir.resolve("Example.kt")))
            val z = git.create(dir, current, "B", "test")
            commit(z.dir, "private.local", "result")
            val view = review.inspect(z)
            val lock = Files.writeString(git.admin(dir).resolve("index.lock"), "locked")
            blocked { review.accept(view, true) }
            Files.delete(lock)
            val local = Files.writeString(dir.resolve("private.local"), "private")
            blocked { review.accept(view, true) }
            same("private", Files.readString(local))
            same(current, git.head(dir))
        } finally {
            b.close()
            b.provider.close()
        }
    }
}
