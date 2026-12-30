// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.nio.file.Files
import yuphy.desktop.application.git.TaskTrees
import yuphy.desktop.application.git.taskRepo
import yuphy.desktop.testing.*
import yuphy.engine.api.Access
import yuphy.engine.common.Cancel
import yuphy.engine.mcp.TaskMcp.Method
import yuphy.engine.testing.FakeProvider

private fun rejected(action: () -> Any) {
    val result = runCatching(action).exceptionOrNull()
    yes(
        result is PageProblem || result is IllegalStateException || result is Cancel.Cancelled,
        "Expected refusal, got $result",
    )
}

fun taskPageTests() {
    val b = Bench(FakeProvider(0))
    val trees = TaskTrees(b.services)
    val repo = b.taskRepo()
    val path = "Страница 1.txt"
    val text = "строка 🙈"
    val emoji = "😀".repeat(8000)
    Files.writeString(
        repo.resolve(path),
        "\uFEFF" + "first\n".repeat(40) + text + "\n" + "line\n".repeat(39) + "last",
    )
    Files.writeString(repo.resolve("full.txt"), emoji)
    Files.writeString(repo.resolve("long.txt"), emoji + "a")
    Files.writeString(repo.resolve("private.txt"), "test-key")
    Files.writeString(repo.resolve("binary.txt"), "hello\u0000secret")
    sh(repo, "git", "add", ".")
    sh(repo, "git", "commit", "-qm", "pages")
    val a = trees.create(repo, "main", "A", "first")
    val z = trees.create(repo, "main", "B", "second")
    val one = b.workspace(a.dir)
    val two = b.workspace(z.dir)
    val selected = PageChoice(path, 2, Method.READ)
    try {
        onUi {
            one.load(a)
            two.load(z)
        }
        test(
            "Local MCP reads only one selected page from the task commit, with BOM, Cyrillic and Unicode limits"
        ) {
            val pages = TaskPages(one.scope, Access.READ)
            val check = pages.prepare(selected, Cancel())
            Files.writeString(a.dir.resolve(path), "dirty")
            val result = pages.execute(check, Cancel(), true)
            same(41, result.first())
            same(80, result.last())
            same(text + "\n" + "line\n".repeat(38) + "line", result.text())
            same("dirty", Files.readString(a.dir.resolve(path)))
            rejected { pages.execute(check, Cancel(), true) }
            val count = pages.prepare(PageChoice("full.txt", 1, Method.COUNT), Cancel())
            val stats = pages.execute(count, Cancel(), true)
            same("", stats.text())
            same(8000, stats.characters())
            yes(b.ws.chat == null)
        }
        test(
            "Local MCP blocks other worktrees, non-task checkouts, private files, oversize pages, and invalid selections"
        ) {
            val pages = TaskPages(one.scope, Access.FULL)
            rejected { TaskPages(b.ws.scope, Access.FULL).prepare(selected, Cancel()) }
            for (bad in
                listOf(
                    "../" + z.id + "/" + path,
                    z.dir.resolve(path).toString(),
                    ".git/config",
                    "binary.txt",
                    "private.txt",
                    "long.txt",
                    "missing.txt",
                    "C:\\temp.txt",
                    "other/../" + path,
                    ".env.txt",
                    "*/example.kt",
                )) {
                rejected { pages.prepare(PageChoice(bad, 1, Method.READ), Cancel()) }
            }
            for (number in listOf(0, -1, 4, Int.MAX_VALUE)) rejected {
                pages.prepare(selected.copy(page = number), Cancel())
            }
            val wrong = pages.prepare(selected, Cancel())
            rejected { TaskPages(two.scope, Access.FULL).execute(wrong, Cancel(), true) }
            rejected { pages.execute(wrong, Cancel(), true) }
            val denied = pages.prepare(selected, Cancel())
            rejected { pages.execute(denied, Cancel(), false) }
            rejected { pages.execute(denied, Cancel(), true) }
        }
        test(
            "A page preview expires on changed HEAD, ignored path or a link, without modifying the target"
        ) {
            val pages = TaskPages(two.scope, Access.EDIT)
            val before = pages.prepare(selected, Cancel())
            sh(z.dir, "git", "commit", "--allow-empty", "-qm", "changed")
            rejected { pages.execute(before, Cancel(), true) }
            val fresh = pages.prepare(selected, Cancel())
            val ignore = z.dir.resolve(".gitignore")
            val original = Files.readString(ignore)
            Files.writeString(ignore, original + "\n*.txt\n")
            rejected { pages.execute(fresh, Cancel(), true) }
            Files.writeString(ignore, original)
            val clean = pages.prepare(selected, Cancel())
            val file = z.dir.resolve(path)
            val content = Files.readString(file)
            Files.delete(file)
            try {
                runCatching { Files.createSymbolicLink(file, a.dir.resolve(path)) }
                rejected { pages.execute(clean, Cancel(), true) }
            } finally {
                Files.deleteIfExists(file)
                Files.writeString(file, content)
            }
        }
        test(
            "PL-23/25: independent task panels, cancellation and revocation, duplicate clicks, no text in receipts or chat"
        ) {
            val first = one.taskPages
            val second = two.taskPages
            onUi {
                first.show()
                second.show()
                first.prepare(selected)
                second.prepare(selected.copy(method = Method.COUNT))
            }
            waitFor("two local previews", 60) { !first.busy && !second.busy }
            onUi {
                val preview = checkNotNull(first.preview) { first.problem.orEmpty() }
                one.selection.choose(access = "read")
                first.confirm(preview)
                yes(!first.busy && !first.shown)
                val other = checkNotNull(second.preview) { second.problem.orEmpty() }
                first.show()
                first.prepare(selected)
                second.confirm(other)
                second.confirm(other)
                first.close()
            }
            waitFor("second page", 60) { !second.busy }
            val result = onUi {
                yes(first.result == null && first.preview == null)
                yes(two.chat!!.messages.isEmpty() && one.chat!!.messages.isEmpty())
                checkNotNull(second.result) { second.problem.orEmpty() }
            }
            same("", result.text())
            val folder = two.scope.dataDir.resolve("task-mcp")
            same(1L, Files.list(folder).use { it.count() })
            same("page_stats completed", Files.readString(folder.resolve(result.id() + ".txt")))
            onUi { second.close() }
        }
    } finally {
        onUi {
            one.dispose()
            two.dispose()
        }
        b.close()
        b.provider.close()
    }
}
