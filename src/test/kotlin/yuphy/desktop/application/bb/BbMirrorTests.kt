// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.bb

import java.nio.file.Files
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.testing.BbPlay
import yuphy.desktop.testing.Bench
import yuphy.desktop.testing.FakeBb
import yuphy.desktop.testing.onUi
import yuphy.desktop.testing.same
import yuphy.desktop.testing.sh
import yuphy.desktop.testing.test
import yuphy.desktop.testing.waitFor
import yuphy.desktop.testing.yes
import yuphy.engine.testing.FakeProvider

internal fun bbMirrorTests() {
    test("bb works with the files that are open here") {
        val bb = FakeBb()
        val far = bb.root
        val p = FakeProvider(0)
        val b = Bench(p, bb)
        b.settings.update {
            it.copy(
                gitProjects = setOf(b.ws.project.key()),
                bb =
                    listOf(
                        BbServer(
                            id = "b1",
                            ssh = false,
                            address = "http://bb.test",
                            program = "fake-bb mirror",
                        )
                    ),
            )
        }
        val d = b.dir
        fun text(name: String) = Files.readString(d.resolve(name))
        Files.writeString(d.resolve("a.txt"), "1\r\n2\r\n3\r\n4\r\n5\r\n")
        Files.writeString(d.resolve("b.txt"), "ours\n")
        Files.writeString(d.resolve("gone.txt"), "x\n")
        Files.writeString(d.resolve(".env"), "KEY=1")
        for (c in
            listOf(
                listOf("init", "-q", "-b", "main"),
                listOf("config", "user.name", "Me"),
                listOf("config", "user.email", "me@here"),
                listOf("config", "core.autocrlf", "true"),
                listOf("add", "a.txt", "b.txt", "gone.txt"),
                listOf("commit", "-qm", "start"),
            )) sh(d, "git", *c.toTypedArray())
        val objects = sh(d, "git", "count-objects")
        val w = b.ws
        p.then(FakeProvider.text("The model has answered."))
        b.ask("First")
        onUi { w.selection.use(w.selection.models().last()) }
        yes(w.selection.bb?.id == "b1" && w.chat!!.messages.size == 2, "the chat stays")
        same(listOf("plan", "review", "fix", "test", "init"), w.commands.all().map { it.name })

        // the first time the user is asked
        onUi { w.answers.submit("do: ${BbPlay.EDIT_FILES}") }
        waitFor("the question") { w.answers.needsUser(w.chat) }
        val q = onUi { w.chat!!.messages.last().parts.last() }
        same("bb-copy", q.kind)
        same(".env", q.args)
        yes(!Files.exists(far.resolve("home/.yuphy")), "nothing has left yet")
        onUi { w.answers.approve(q, "yes") }
        waitFor("bb") { !w.answers.busy }
        val m = onUi { w.chat!!.messages.last() }
        same(null, m.error)
        same("1\r\ntwo\r\n3\r\n4\r\n5\r\n", text("a.txt"))
        same("new\n", text("new file.txt"))
        yes(!Files.exists(d.resolve("gone.txt")))
        same("KEY=1", text(".env"))
        same(
            listOf("a.txt", "gone.txt deleted", "new file.txt"),
            m.edited.map { it.path + if (it.deleted) " deleted" else "" }.sorted(),
        )
        yes(m.notes.any { ".env" in it }, m.notes.toString())
        same(objects, sh(d, "git", "count-objects"))
        same("refs/heads/main", sh(d, "git", "for-each-ref", "--format=%(refname)").trim())
        val words = Files.readString(far.resolve("words"))
        yes("The model has answered." in words && "You work with a copy" in words, words)
        val calls = Files.readString(far.resolve("calls"))
        yes(
            "--machine host_1" in calls &&
                "--permission-mode accept-edits" in calls &&
                "--project proj_9" in calls,
            calls,
        )

        // the deleted file is returned, the model hears what bb did, then bb goes on
        onUi { w.changes.revert(w.chat!!, m.edited.filter { it.deleted }) }
        waitFor("the revert") { m.edited.first { it.deleted }.undone }
        same("x\n", text("gone.txt").replace("\r", ""))
        onUi { w.selection.use(w.selection.models().first()) }
        p.then(FakeProvider.text("I see."))
        b.ask("What did it do?")
        yes(
            "Done 10." in p.last().toString() && "new file.txt" in p.last().toString(),
            p.last().toString().takeLast(800),
        )
        onUi { w.selection.use(w.selection.models().last()) }
        onUi { w.answers.submit("do: ${BbPlay.CHANGE_FIVE}") }
        waitFor("sent") {
            w.chat!!.messages.last().status != null &&
                Files.exists(far.resolve("words")) &&
                "FIVE" in Files.readString(far.resolve("words"))
        }
        Files.writeString(d.resolve("a.txt"), "ONE\r\ntwo\r\n3\r\n4\r\n5\r\n")
        Files.writeString(d.resolve("b.txt"), "mine\n")
        Files.createFile(far.resolve("edited"))
        waitFor("bb") { !w.answers.busy }
        val n = onUi { w.chat!!.messages.last() }
        same(null, n.error)
        same("thr_7", n.bbTask!!.thread)
        same("Done 20.", n.plain)
        same("ONE\r\ntwo\r\n3\r\n4\r\nfive\r\n", text("a.txt")) // both changes
        same("mine\n", text("b.txt"))
        same(listOf("b.txt"), n.bbTask!!.files.map { it.path })
        val later = Files.readString(far.resolve("words"))
        yes(
            "I see." in later &&
                "taken back your changes of: gone.txt" in later &&
                "The model has answered." !in later,
            later,
        )
        onUi { w.bbResults.useTheirs(w.chat!!, n, n.bbTask!!.files[0]) }
        waitFor("their version") { n.bbTask!!.files.isEmpty() }
        same("theirs\n", text("b.txt"))
        yes(n.edited.any { it.path == "b.txt" })

        // a branch and commits of the agent are repeated here, with the name of the user
        onUi { w.selection.choose(access = "full") }
        Files.writeString(d.resolve("staged.txt"), "mine\n")
        sh(d, "git", "add", "staged.txt")
        b.ask("do: ${BbPlay.COMMIT}")
        same(null, b.last.error)
        same("feature/T-1", sh(d, "git", "branch", "--show-current").trim())
        same(
            "No gone|Me, Add c|Me, start|Me",
            sh(d, "git", "log", "--format=%s|%an").trim().lines().joinToString(),
        )
        same("c.txt", sh(d, "git", "show", "--name-only", "--format=", "HEAD~1").trim())
        same("c\nmore\n", text("c.txt").replace("\r", ""))
        same(
            "M a.txt, M b.txt, M c.txt, A  staged.txt",
            sh(d, "git", "status", "--short", "-uno").trim().lines().joinToString { it.trim() },
        )
        yes(b.last.notes.any { it == "New branch: feature/T-1" }, b.last.notes.toString())
        same(2, b.last.notes.count { it.startsWith("New commit: ") })
        yes("--permission-mode full" in Files.readString(far.resolve("calls")))

        // the next question begins with them, and nothing is repeated twice
        b.ask("do: ${BbPlay.READ_HISTORY}")
        yes("No gone" in text("seen.txt") && "feature/T-1" in text("seen.txt"), text("seen.txt"))
        same("3", sh(d, "git", "rev-list", "--count", "HEAD").trim())

        // what the user forbids or has done meanwhile stays as it is
        val hook =
            Files.writeString(
                d.resolve(".git/hooks/pre-commit"),
                "#!/bin/sh\necho no >&2\nexit 1\n",
            )
        hook.toFile().setExecutable(true)
        b.ask("do: ${BbPlay.ADD_D}")
        yes(b.last.notes.any { "“Add d” was not repeated: no" in it }, b.last.notes.toString())
        same("d\n", text("d.txt").replace("\r", ""))
        Files.delete(hook)
        b.ask("do: ${BbPlay.MAIN}")
        yes(b.last.notes.any { "there is one with this name here" in it })
        same("feature/T-1", sh(d, "git", "branch", "--show-current").trim())
        b.ask("do: ${BbPlay.DETACH}")
        same("e\n", text("e.txt").replace("\r", ""))
        same(emptyList<String>(), b.last.notes)

        // only looking
        onUi { w.selection.choose(access = "read") }
        b.ask("do: ${BbPlay.READ_ONLY}")
        yes(!Files.exists(d.resolve("no.txt")) && b.last.notes.any { "only read" in it })
        // a path that leads out is never written
        yes(!Files.exists(d.parent.resolve("evil")))
        onUi { w.dispose() }
        b.engine.close()
        p.close()
    }
}
