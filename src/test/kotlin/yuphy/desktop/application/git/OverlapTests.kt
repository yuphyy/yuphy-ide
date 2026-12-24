// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.git

import java.nio.file.Files
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import yuphy.desktop.domain.chat.Chat
import yuphy.desktop.domain.chat.EditedFile
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.domain.git.Change
import yuphy.desktop.domain.git.WorkingTree
import yuphy.desktop.testing.*

internal fun overlapTests(b: Bench) {
    test("overlaps include both rename paths and only unreviewed project edits, grouped by chat") {
        val root = Files.createTempDirectory("overlap").toRealPath()
        val base = root.resolve("subfolder")
        val tree = WorkingTree(true, "main", root, listOf(Change("new", "old", "R ")))
        fun pending(path: String) =
            EditedFile().also {
                it.path = path
                it.run = "task"
            }
        fun chat(id: String) =
            Chat().also {
                it.id = id
                it.messages.add(
                    Message().apply {
                        edited.add(pending("one.kt"))
                        edited.add(
                            pending("one.kt").also { it.abs = base.resolve("one.kt").toString() }
                        )
                        edited.add(pending("accepted").also { it.accepted = true })
                        edited.add(pending("undone").also { it.undone = true })
                        edited.add(pending("untracked").also { it.run = "" })
                        edited.add(pending("../../outside"))
                    }
                )
            }
        val work = WorkFiles.current(tree, base, listOf(chat("a"), chat("b")))
        same(setOf("old", "new", "subfolder/one.kt"), work.paths)
        same(mapOf("subfolder/one.kt" to setOf("a", "b")), work.chats)
        yes(WorkFiles.current(null, base, listOf(chat("a"))).paths.isEmpty())
    }

    test("Git Flow overlaps compare exact filenames, root, empty commits, merges and renames") {
        val root = Files.createTempDirectory("overlap-git").toRealPath()
        fun git(vararg args: String) = sh(root, "git", *args).trim()
        fun head() = git("rev-parse", "HEAD")
        git("init", "-q", "-b", "main")
        git("config", "user.name", "Demo")
        git("config", "user.email", "test@example.invalid")
        git("config", "commit.gpgsign", "false")
        val before = "имя с пробелом.txt"
        val after = "новое имя.txt"
        Files.writeString(root.resolve(before), "old")
        Files.writeString(root.resolve("unrelated"), "unchanged")
        git("add", "-A")
        git("commit", "-qm", "initial")
        val start = head()
        git("commit", "--allow-empty", "-qm", "empty")
        val empty = head()
        git("switch", "-qc", "topic")
        git("mv", before, after)
        git("commit", "-qm", "Rename file", "-m", "Keep the full description.")
        val renamed = head()
        git("switch", "-q", "main")
        git("merge", "-q", "--no-ff", "topic", "-m", "Bring in topic")
        val merged = head()
        val workspace = b.workspace(root)
        try {
            val reader = CommitOverlaps(workspace.scope)
            val hashes = listOf(merged, renamed, empty, start)
            val names = setOf(before, after)
            same(
                mapOf(merged to names, renamed to names, start to setOf(before)),
                reader.read(hashes, names),
            )
            same(emptyMap(), reader.read(hashes, setOf("имя", "*.txt", "folder/$before")))
            val flow = GitFlowReader(BranchCommands(b.services, root)).read(20)
            val commit = flow.rows.first { it.commit.hash == renamed }.commit
            val read = CompletableFuture<GitFlow.CommitDetails>()
            onUi {
                workspace.gitFlow.details(
                    commit,
                    { read.completeExceptionally(AssertionError(it)) },
                ) {
                    read.complete(it)
                }
            }
            val details = read.get(15, TimeUnit.SECONDS)
            same("Rename file\n\nKeep the full description.", details.message(commit.subject))
            same(names, WorkFiles.names(details.files))
            reader.cancel()
            yes(reader.read(hashes, names).isEmpty())
        } finally {
            onUi { workspace.dispose() }
        }
    }
}
