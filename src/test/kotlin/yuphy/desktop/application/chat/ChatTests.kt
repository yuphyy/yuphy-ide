// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import java.nio.file.Files
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.common.text
import yuphy.desktop.domain.settings.Connection
import yuphy.desktop.testing.Bench
import yuphy.desktop.testing.onUi
import yuphy.desktop.testing.same
import yuphy.desktop.testing.test
import yuphy.desktop.testing.waitFor
import yuphy.desktop.testing.yes
import yuphy.engine.testing.FakeProvider

internal fun chatTests(b: Bench) {
    val ws = b.ws
    val p = b.provider

    test("a question, steps, a permission, an edit, its comparison, accepting and reverting") {
        Files.writeString(
            b.dir.resolve("Cart.java"),
            "class Cart {\n    int total;\n    void add(int p) { total -= p; }\n}\n",
        )
        p.then(
            FakeProvider.calls("Read", FakeProvider.args("file_path", "Cart.java")),
            FakeProvider.say(
                "Fixing.",
                "Edit",
                FakeProvider.args(
                    "file_path",
                    "Cart.java",
                    "old_string",
                    "total -= p",
                    "new_string",
                    "total += p",
                ),
            ),
            FakeProvider.calls(
                "Bash",
                FakeProvider.args("command", "echo one; echo two", "description", "Run"),
            ),
            FakeProvider.text("Done: `Cart.java:3`."),
        )
        yes(ws.selection.configured)
        onUi { ws.answers.submit("Fix the **cart** total") }
        same("Fix the **cart** total", onUi { ws.chat!!.title })
        waitFor("a permission") { ws.answers.needsUser(ws.chat) }
        yes(onUi { ws.answers.busy })
        onUi { ws.answers.approve(b.last.parts.first { it.state == "wait" }, "yes") }
        waitFor("the end") { !ws.answers.busy }
        val m = b.last
        same(null, m.error)
        yes(m.done && m.plain.endsWith("Done: `Cart.java:3`."), m.plain)
        same(listOf("Read", "Edit", "Bash"), m.parts.filter { it.type == "step" }.map { it.tool })
        same(listOf("ok", "ok", "ok"), m.parts.filter { it.type == "step" }.map { it.state })
        same(listOf("$ echo one; echo two", "one", "two"), onUi { ws.console.lines.toList() })
        same(1, m.edited.size)
        yes(onUi { ws.chat!!.pendingChanges.size } == 1)

        onUi { ws.changes.compare(ws.chat!!, m.edited[0]) }
        waitFor("the comparison") { ws.editor.current?.let { ws.editor.content(it) } != null }
        val c = onUi { ws.editor.content(ws.editor.current!!)!! }
        same(
            listOf("-    void add(int p) { total -= p; }", "+    void add(int p) { total += p; }"),
            c.rows.filter { it.kind() != ' ' }.map { "" + it.kind() + it.text() },
        )
        same(c.rows.size, c.pieces.size)
        onUi { ws.changes.revert(ws.chat!!, listOf(m.edited[0])) }
        waitFor("reverting") { m.edited[0].undone && ws.editor.tabs.isEmpty() }
        yes(Files.readString(b.dir.resolve("Cart.java")).contains("total -= p"))
        same(0, onUi { ws.chat!!.pendingChanges.size })
    }

    test("what the agent mentions can be opened") {
        onUi { ws.editor.open("Cart.java:3") }
        waitFor("the file") { ws.editor.current?.let { ws.editor.content(it) } != null }
        val t = onUi { ws.editor.current } as Tab.OpenFile
        same(3, t.line)
        same("class Cart {", onUi { ws.editor.content(t)!!.rows[0].text() })
        onUi { ws.editor.open("nothing/here.kt") }
        waitFor("a message") { ws.scope.flash != null }
        onUi { ws.editor.close(t) }
        same(0, onUi { ws.editor.tabs.size })
    }

    test("stop, waiting messages, retry") {
        p.then({ ex, _ ->
            val out = FakeProvider.open(ex)
            for (i in 1..200) {
                FakeProvider.event(out, """{"choices":[{"delta":{"content":"word $i "}}]}""")
                Thread.sleep(50)
            }
        })
        onUi {
            ws.openChat(null)
            ws.answers.submit("long one")
        }
        waitFor("some text") { b.last.plain.contains("word 3") }
        onUi { ws.answers.submit("second") }
        same(1, onUi { ws.answers.queue.size })
        onUi { ws.answers.stop() }
        waitFor("stopping") { !ws.answers.busy }
        yes(b.last.stopped && b.last.error == null, "error: " + b.last.error)
        same("second", onUi { ws.draft.text }) // it came back to the composer
        same(0, onUi { ws.answers.queue.size })
        p.then(FakeProvider.text("again"))
        onUi { ws.answers.retry() }
        waitFor("the second try") { !ws.answers.busy }
        same("again", b.last.plain)
        same(2, onUi { ws.chat!!.messages.size })
        p.then(
            { ex, r ->
                Thread.sleep(400)
                FakeProvider.text("first").send(ex, r)
            },
            FakeProvider.text("second answer"),
        )
        onUi {
            ws.answers.submit("a")
            ws.answers.submit("b")
        }
        waitFor("both answers") { !ws.answers.busy && ws.chat!!.messages.size == 6 }
        same("second answer", b.last.plain)
    }

    test("files and commands go with a message") {
        p.then(FakeProvider.text("ok"))
        val outside = Files.createTempFile("note", ".txt").also { Files.writeString(it, "hello") }
        onUi {
            ws.openChat(null)
            ws.draft.attach(listOf(b.dir.resolve("Cart.java")), 2, 3)
            ws.draft.attach(listOf(outside))
        }
        same("Cart.java:2–3", onUi { ws.draft.files[0].shown })
        b.ask("/plan make it better")
        same(null, b.last.error)
        val sent = p.last().toString()
        yes(sent.contains("`Cart.java` (file of the project, lines 2–3)"), sent)
        yes(sent.contains(outside.fileName.toString()))
        yes(sent.contains("prepare a plan of the work") && sent.contains("make it better"))
        yes(
            !sent.contains("\"name\":\"Bash\"") && !sent.contains("\"name\":\"Problems\""),
            "tools of /plan",
        )
        same("Cart.java:2–3", onUi { ws.chat!!.messages[0].files[0] })
        yes(onUi { ws.draft.files.isEmpty() && ws.draft.text.isEmpty() })
    }

    test("chat: Read cannot expand an attached line interval, external names carry no local path") {
        FakeProvider(0).use { provider ->
            val isolated = Bench(provider)
            try {
                val file =
                    Files.writeString(
                        isolated.dir.resolve("selected 1.txt"),
                        "firstPrivate\nchosen\nlastPrivate\n",
                    )
                val outside =
                    Files.writeString(
                        Files.createTempDirectory("private-directory").resolve("note.md"),
                        "outsideSelected",
                    )
                provider.then(
                    FakeProvider.calls("Read", FakeProvider.args("file_path", "selected 1.txt")),
                    FakeProvider.calls(
                        "Read",
                        FakeProvider.args("file_path", "selected 1.txt", "offset", 1),
                    ),
                    FakeProvider.calls("Read", FakeProvider.args("file_path", "@chat/note.md")),
                    FakeProvider.text("Read completed"),
                )
                onUi {
                    isolated.ws.draft.attach(listOf(file), 2, 2)
                    isolated.ws.draft.attach(listOf(outside))
                }
                isolated.ask("read only this selection")
                same(null, isolated.last.error)
                val sent = provider.last().toString()
                yes("chosen" in sent && "outsideSelected" in sent)
                yes("firstPrivate" !in sent && "lastPrivate" !in sent)
                yes(
                    "private-directory" !in sent &&
                        "private-directory" !in onUi { isolated.ws.chat!!.messages.first().pre }
                )
            } finally {
                isolated.close()
            }
        }
    }

    test("a chat chooses among providers and stays with its own") {
        val other = FakeProvider(0)
        val x =
            Connection(
                "two",
                "Second",
                other.url(),
                "deepseek-chat",
                "deepseek-reasoner | Thinker",
                vision = true,
            )
        b.settings.update { it.withConnections(it.connections() + x) }
        b.services.providerKeys.setKey(x, "second-key")
        val was = ws.chat
        try {
            onUi { ws.openChat(null) }
            same(
                listOf("glm-5.4", "Second", "Second · Thinker"),
                onUi { ws.selection.models().map { it.label } },
            )
            same("glm-5.4", onUi { ws.selection.models().single { it.chosen }.label })
            p.then(
                FakeProvider.calls("Read", FakeProvider.args("file_path", "README.md")),
                FakeProvider.text("First"),
            )
            b.ask("Hello")
            same("", b.last.by)
            same("main", ws.chat!!.connection)

            // the same conversation goes on with another provider: its own address, key and model
            other.then(FakeProvider.text("Second here"))
            onUi { ws.selection.use(ws.selection.models()[2]) }
            b.ask("And you?")
            same("Second here", b.last.plain)
            same("Second", b.last.by)
            same("deepseek-reasoner", other.last().get("model").asString)
            same("Bearer second-key", other.headers.last().getFirst("Authorization"))
            yes(other.last().toString().contains("First"), "the conversation came along")
            same("Bearer test-key", p.headers.last().getFirst("Authorization"))

            // a new chat begins with the main one, the old one remembers its choice after a restart
            // too
            val old = ws.chat!!.id
            onUi { ws.openChat(null) }
            same("main", onUi { ws.selection.connection.id })
            onUi { ws.openChat(ws.conversations.all.first { it.id == old }) }
            same("deepseek-reasoner", onUi { ws.selection.modelId })
            b.settings.update { it.withConnections(it.connections().reversed()) }
            same(
                "two" to "deepseek-reasoner",
                onUi { ws.selection.connection.id to ws.selection.modelId },
            )
            onUi { ws.openChat(null) }
            same(
                "two" to "deepseek-chat",
                onUi { ws.selection.connection.id to ws.selection.modelId },
            )

            // the chosen one is removed: the main one answers
            b.settings.update { s -> s.withConnections(s.connections().filter { it.id == "main" }) }
            onUi { ws.openChat(ws.conversations.all.first { it.id == old }) }
            same("glm-5.4", onUi { ws.selection.modelId })
            p.then(FakeProvider.text("Main again"))
            b.ask("Still there?")
            same("Main again", b.last.plain)
            same("main" to "", ws.chat!!.connection to ws.chat!!.model)
            onUi {
                ws.deleteChat(ws.chat!!)
                ws.openChat(was)
            }
        } finally {
            b.settings.update { s -> s.withConnections(s.connections().filter { it.id == "main" }) }
            other.close()
        }
    }
}
