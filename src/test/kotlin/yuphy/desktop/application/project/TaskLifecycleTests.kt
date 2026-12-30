// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.nio.file.Files
import yuphy.desktop.application.chat.ChatJson
import yuphy.desktop.application.git.*
import yuphy.desktop.domain.bb.BbTask
import yuphy.desktop.domain.chat.*
import yuphy.desktop.testing.*
import yuphy.engine.testing.FakeProvider

fun taskLifecycleTests() {
    test("Board names and reversible archive preserve signed identity and existing dependencies") {
        lifecycle { trees, task, catalog ->
            val other = trees.create(task.origin, "main", "Other", "B")
            val store = DependencyStore(services, task.origin)
            store.add(trees, other, task)
            blocked { store.rename(trees, task, "   ") }
            blocked { store.rename(trees, task, "x".repeat(121)) }
            store.rename(trees, task, "  Проверка отчёта  ")
            store.archive(trees, task, true)
            val saved = DependencyStore(services, task.origin).read()
            same("Проверка отчёта", saved.names[task.id])
            yes(task.id in saved.archived)
            same(task.id, saved.forTask(other.id).single().predecessor)
            same(task, trees.read(task.id))
            yes(catalog.history(task).chats.single().messages.isEmpty())
            yes(store.archive(trees, task, false).archived.isEmpty())
            val removal = TaskRemoval(trees)
            val plan = removal.preview(task)
            blocked { removal.remove(plan, false) }
            yes(removal.remove(plan, true).isEmpty())
            yes(Files.notExists(task.dir))
            same(task.base, trees.run(task.origin, "rev-parse", task.branch))
            yes(Files.exists(catalog.historyPath(task)))
            same(TaskOutcome.BROKEN, store.read().evaluate(emptyMap(), emptyMap()).outcome(task.id))
            trees.verify(other)
        }
    }
    test(
        "Removal rejects changed chat, unresolved earlier bb turn, open workspace and hidden files"
    ) {
        lifecycle { trees, task, catalog ->
            val r = TaskRemoval(trees)
            val plan = r.preview(task)
            val folder = workspace(task.dir)
            onUi { folder.load(task) }
            blocked { r.remove(plan, true) }
            onUi { folder.dispose() }
            val file = catalog.historyPath(task)
            val saved = catalog.history(task)
            val chat = saved.chats.single()
            val active = BbTask().apply { open = true }
            chat.messages.add(Message().apply { bbTask = active })
            chat.messages.add(Message())
            Files.writeString(file, ChatJson.write(saved))
            blocked { r.preview(task) }
            blocked { r.remove(plan, true, branch = true, chat = true) }
            blocked { DependencyStore(services, task.origin).archive(trees, task, true) }
            active.open = false
            Files.writeString(file, ChatJson.write(saved))
            blocked { r.remove(plan, true, chat = true) }
            val current = r.preview(task)
            val edit = Files.writeString(task.dir.resolve("важное.local"), "keep")
            blocked { r.remove(current, true, branch = true, chat = true) }
            same("keep", Files.readString(edit))
            Files.delete(edit)
            chat.id = "another"
            Files.writeString(file, ChatJson.write(saved))
            blocked { r.preview(task) }
            same("another", ChatJson.read(Files.readString(file)).chats.single().id)
            trees.verify(task)
        }
    }
    test("Only explicitly selected, merged local branch and its own saved chat are removed") {
        lifecycle { trees, task, catalog ->
            val r = TaskRemoval(trees)
            val initial = r.preview(task)
            Files.writeString(task.dir.resolve("Example.kt"), "new")
            sh(task.dir, "git", "commit", "-qam", "edit")
            blocked { r.remove(initial, true, branch = true) }
            val unmerged = r.preview(task)
            yes(!unmerged.merged)
            blocked { r.remove(unmerged, true, branch = true) }
            sh(task.origin, "git", "switch", "--detach", unmerged.head)
            val detached = r.preview(task)
            yes(!detached.merged, "Detached checkout is not a lasting reference")
            blocked { r.remove(detached, true, branch = true) }
            sh(task.origin, "git", "switch", "main")
            sh(task.origin, "git", "merge", "--ff-only", task.branch)
            blocked { r.remove(unmerged, true) }
            val plan = r.preview(task)
            yes(plan.merged)
            sh(task.origin, "git", "switch", "-c", "alias")
            blocked { r.remove(plan, true, branch = true) }
            sh(task.origin, "git", "switch", "main")
            val file = catalog.historyPath(task)
            val other = Files.writeString(file.resolveSibling("keep.txt"), "keep")
            yes(r.remove(plan, true, branch = true, chat = true).isEmpty())
            yes(Files.notExists(file) && Files.notExists(task.dir))
            same("keep", Files.readString(other))
            same("", trees.run(task.origin, "branch", "--list", task.branch))
            same(plan.head, trees.head(task.origin))
            yes(trees.list(task.origin).isEmpty())
        }
    }
}

private fun lifecycle(check: Bench.(TaskTrees, WorkTask, TaskCatalog) -> Unit) {
    val b = Bench(FakeProvider(0))
    try {
        val trees = TaskTrees(b.services)
        val task = trees.create(b.taskRepo(), "main", "Task", "A")
        val w = b.workspace(task.dir)
        onUi {
            w.load(task)
            w.dispose()
        }
        b.check(trees, task, TaskCatalog(b.services))
    } finally {
        b.close()
        b.provider.close()
    }
}
