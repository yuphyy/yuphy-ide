// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.git

import java.nio.file.Files
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.domain.settings.Connection
import yuphy.desktop.testing.*
import yuphy.engine.file.TaskFiles
import yuphy.engine.testing.FakeProvider
import yuphy.engine.testing.FakeProvider.*

fun parallelTaskTests() {
    test("Two agents edit Example.kt in parallel with independent commands, providers and stop") {
        val b = Bench(FakeProvider(0))
        val other = FakeProvider(0)
        val trees = TaskTrees(b.services)
        val repo = b.taskRepo()
        val a = trees.create(repo, "main", "First", "first job")
        val z = trees.create(repo, "main", "Second", "second job")
        val first = b.workspace(a.dir)
        val second = b.workspace(z.dir)
        try {
            val connection = Connection("two", "Second", other.url(), "deepseek-chat", "")
            b.settings.update { it.withConnections(it.connections() + connection) }
            b.services.providerKeys.setKey(connection, "second-key")
            Files.writeString(repo.resolve("Example.kt"), "mine")
            fun script(p: FakeProvider, name: String) {
                p.then(
                    calls("Read", args("file_path", "Example.kt")),
                    calls(
                        "Edit",
                        args("file_path", "Example.kt", "old_string", "base", "new_string", name),
                    ),
                    calls(
                        "Bash",
                        args("command", "git branch --show-current", "description", name),
                    ),
                    text("$name done"),
                )
            }
            script(b.provider, "alpha")
            script(other, "beta")
            onUi {
                first.load(a)
                second.load(z)
                second.selection.use(second.selection.models().last())
                first.answers.submit(first.draft.text)
                second.answers.submit(second.draft.text)
                first.selection.choose(access = "read")
                b.settings.update { it.copy(model = "different") }
            }
            waitFor("both requests for permission", 55) {
                first.answers.needsUser(first.chat) && second.answers.needsUser(second.chat)
            }
            val before = onUi { listOf(first.chat!!.access, second.chat!!.access) }
            val report = TaskOverlaps(TaskReview(trees)).scan(repo, listOf(a, z))
            same(listOf("Example.kt"), report.pairs.single().actual)
            same(a.branch, trees.branch(a.dir))
            same(z.branch, trees.branch(z.dir))
            onUi {
                yes(first.answers.needsUser(first.chat) && second.answers.needsUser(second.chat))
                same("read", first.chat!!.access)
                same(before, listOf(first.chat!!.access, second.chat!!.access))
                same("ask", second.chat!!.access.ifBlank { b.settings.value.access })
            }
            same("mine", Files.readString(repo.resolve("Example.kt")))
            same("alpha", Files.readString(a.dir.resolve("Example.kt")).trim())
            same("beta", Files.readString(z.dir.resolve("Example.kt")).trim())
            onUi {
                val step = second.chat!!.messages.last().parts.single { it.state == "wait" }
                first.answers.stop()
                second.answers.approve(step, "yes")
            }
            waitFor("parallel answers") { !first.answers.anyBusy && !second.answers.anyBusy }
            onUi {
                yes(first.chat!!.messages.last().stopped)
                val m = second.chat!!.messages.last()
                same("beta done", m.plain)
                val command = m.parts.single { it.command }
                same("ok", command.state)
                yes(z.branch in other.last().toString() && a.branch !in other.last().toString())
                yes("first job" !in other.last().toString())
                same(a.id, first.chat!!.id)
                same(z.id, second.chat!!.id)
                first.openChat(null)
                first.deleteChat(first.chat!!)
                same(a.id, first.chat!!.id)
                second.dispose()
            }
            val again = b.workspace(z.dir)
            onUi {
                again.load(z)
                same("beta done", again.chat!!.messages.last().plain)
                same("two", again.chat!!.connection)
                yes(!again.answers.busy)
                again.dispose()
            }
            same(4, other.requests.size)
        } finally {
            onUi {
                first.dispose()
                if (!second.scope.disposed) second.dispose()
            }
            b.close()
            b.provider.close()
            other.close()
        }
    }
    test(
        "A task denies bb, path escapes, .git, links and a different checkout, and reports provider errors"
    ) {
        val b = Bench(FakeProvider(0))
        val repo = b.taskRepo()
        val t = TaskTrees(b.services).create(repo, "main", "Test", "goal")
        val w = b.workspace(t.dir)
        try {
            val root = t.dir
            yes(!TaskFiles.safe(root, root.resolve("../Example.kt")))
            yes(!TaskFiles.safe(root, root.resolve(".git/config")))
            yes(!TaskFiles.safe(root, repo.resolve("Example.kt")))
            yes(TaskFiles.safe(root, root.resolve("Проект 1/ok.txt")))
            val link = root.resolve("out")
            if (runCatching { Files.createSymbolicLink(link, repo) }.isSuccess)
                yes(!TaskFiles.safe(root, link.resolve("new.txt")))
            val dangling = root.resolve("dangling")
            if (
                runCatching { Files.createSymbolicLink(dangling, repo.resolve("absent")) }.isSuccess
            )
                yes(!TaskFiles.safe(root, dangling))
            b.settings.update {
                it.copy(bb = listOf(BbServer(id = "remote", ssh = false, address = "")))
            }
            onUi {
                w.load(t)
                val model = w.chat!!.connection
                yes(w.selection.models().none { it.connection == "remote" })
                w.chat!!.connection = "remote"
                w.answers.submit("keep")
                same("keep", w.draft.text)
                yes(w.chat!!.messages.isEmpty())
                w.chat!!.connection = model
                b.settings.update {
                    it.copy(
                        team = true,
                        members =
                            listOf(
                                yuphy.desktop.domain.settings.TeamMember(
                                    "a",
                                    "Remote",
                                    connection = "remote",
                                )
                            ),
                    )
                }
                w.answers.submit("no remote team")
                yes(w.chat!!.messages.isEmpty())
                w.selection.workAlone(true)
                w.selection.choose(access = "read")
            }
            sh(t.dir, "git", "switch", "-c", "wrong")
            onUi { w.answers.submit("verify") }
            waitFor("wrong checkout") { !w.answers.busy }
            yes(w.chat!!.messages.last().error != null && b.provider.requests.isEmpty())
            sh(t.dir, "git", "switch", t.branch)
            val outside = repo.resolve("another.txt")
            b.provider.then(
                calls("Write", args("file_path", outside.toString(), "content", "escape")),
                text("denied"),
            )
            onUi {
                w.selection.choose(access = "edit")
                w.answers.submit("write to a different folder")
            }
            waitFor("denied write") { !w.answers.busy }
            yes(Files.notExists(outside))
            yes(w.chat!!.messages.last().parts.any { it.tool == "Write" && it.state == "err" })
            onUi { w.selection.choose(access = "read") }
            b.provider.fallback = FakeProvider.error(401, "test provider rejected request")
            onUi { w.answers.submit("failed request") }
            waitFor("provider error") { !w.answers.busy }
            yes(w.chat!!.messages.last().error != null)
            yes("\"name\":\"Write\"" !in b.provider.last().getAsJsonArray("tools").toString())
        } finally {
            onUi { w.dispose() }
            b.close()
            b.provider.close()
        }
    }
}
