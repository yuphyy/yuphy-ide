// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.nio.file.Files
import java.nio.file.Path
import yuphy.desktop.application.editor.TabContent
import yuphy.desktop.common.text
import yuphy.desktop.domain.text.DocumentRows
import yuphy.desktop.testing.Bench
import yuphy.desktop.testing.inBackground
import yuphy.desktop.testing.onUi
import yuphy.desktop.testing.same
import yuphy.desktop.testing.test
import yuphy.desktop.testing.waitFor
import yuphy.desktop.testing.yes
import yuphy.engine.document.FileText
import yuphy.engine.file.Diff
import yuphy.engine.testing.FakeProvider

internal fun documentTests(b: Bench) {
    val ws = b.ws
    val p = b.provider

    fun children(dir: Path) = inBackground { ws.files.children(dir, it) }

    test("files: the tree and the search") {
        same(
            listOf("sub", ".git", "Cart.java").filter { it != ".git" },
            children(b.dir)
                .map { it.path.fileName.toString() }
                .filter { it != ".git" && it != "other.txt" && !it.startsWith("К") },
        )
        yes(children(b.dir).none { it.path.fileName.toString() == ".git" })
        same("Cart.java", inBackground { ws.files.find("cart", it) }.first())
    }

    test("an ordinary chat: no project, no commands, attached files, a file as an answer") {
        val t = b.talk()
        onUi { t.load() }
        yes(t.talk && !ws.talk)
        b.settings.update { it.copy(access = "full") }
        val note = Files.createTempFile("note", ".txt").also { Files.writeString(it, "hello") }
        p.then(
            FakeProvider.calls("Read", FakeProvider.args("file_path", "/etc/hostname")),
            FakeProvider.calls("Bash", FakeProvider.args("command", "echo no")),
            FakeProvider.calls(
                "Write",
                FakeProvider.args("file_path", "plan.md", "content", "# Plan"),
            ),
            FakeProvider.text("Here is the plan."),
        )
        onUi {
            t.draft.attach(listOf(note))
            t.answers.submit("Make a plan")
        }
        waitFor("the answer") { !t.answers.busy }
        val m = onUi { t.chat!!.messages.last() }
        same(null, m.error)
        same("Here is the plan.", m.plain)
        same(listOf("plan.md"), m.made.map { it.name })
        same(0, m.edited.size)
        yes(m.parts.first { it.tool == "Read" }.state != "ok", "a file outside the chat was read")
        yes(m.parts.none { it.state == "ok" && it.tool == "Bash" }, "a command was run")
        val sent = p.last().toString()
        yes(sent.contains("ordinary conversation") && !sent.contains("a coding agent"), "the role")
        for (n in listOf("Bash", "Grep", "Glob", "TodoWrite")) yes(
            !sent.contains("\"name\":\"$n\",\"description\""),
            n,
        )
        yes(
            sent.contains("\"name\":\"Read\",\"description\"") &&
                sent.contains(note.fileName.toString())
        )
        same(
            listOf("compact", "mcp"),
            t.commands.all().filter { !it.skill }.map { it.name }.sorted(),
        )
        onUi { t.commits.refresh() }
        Thread.sleep(600)
        same(null, onUi { t.commits.tree })
        b.settings.update { it.copy(access = "ask") }

        checkToolsFallback(b, t)
        onUi { t.dispose() }
    }

    test("chat and project: tools rejected after stream_options was already disabled") {
        FakeProvider(0).use { provider ->
            val isolated = Bench(provider)
            isolated.settings.update {
                it.copy(model = "glm-5.4-optional-${java.util.UUID.randomUUID()}")
            }
            val talk = isolated.talk()
            try {
                onUi {
                    isolated.ws.openChat(null)
                    talk.load()
                }
                provider.then(
                    FakeProvider.error(400, "unsupported stream_options"),
                    FakeProvider.text("Ready"),
                )
                isolated.ask("Check optional fields")
                same("Ready", isolated.last.plain)
                yes(provider.requests.first().has("stream_options"))
                yes(!provider.last().has("stream_options"))
                checkToolsFallback(isolated, talk)
            } finally {
                onUi { talk.dispose() }
                isolated.close()
            }
        }
    }

    test(
        "documents in a chat: a PDF is made, joined, read and shown, a spreadsheet stands in columns"
    ) {
        val t = b.talk()
        onUi { t.load() }
        val long =
            "The first paragraph is long enough to go over to the next row of the panel, because nobody likes to scroll sideways to read. "
                .repeat(2)
                .trim()
        p.then(
            FakeProvider.calls(
                "Write",
                FakeProvider.args(
                    "file_path",
                    "report.pdf",
                    "content",
                    "# Отчёт\n\n$long\n\n| Name | Price, ₽ |\n|---|---|\n| Hat | 1 200 |\n\n\\newpage\n\n## Дальше\n\n1. Раз\n2. Два 🙂",
                ),
            ),
            FakeProvider.calls(
                "Pdf",
                FakeProvider.args(
                    "file_path",
                    "short.pdf",
                    "parts",
                    "[{\"file\": \"report.pdf\", \"pages\": \"2\"}, {\"file\": \"report.pdf\", \"pages\": \"1\", \"rotate\": 90}]",
                ),
            ),
            FakeProvider.calls(
                "Edit",
                FakeProvider.args("file_path", "report.pdf", "old_string", "Раз", "new_string", "x"),
            ),
            FakeProvider.calls(
                "Pdf",
                FakeProvider.args(
                    "file_path",
                    "bad.pdf",
                    "parts",
                    "[{\"file\": \"report.pdf\", \"pages\": \"7\"}]",
                ),
            ),
            FakeProvider.calls(
                "Write",
                FakeProvider.args(
                    "file_path",
                    "stock.xlsx",
                    "content",
                    "## Stock\n| Name | Count | Sum |\n|---|---|---|\n| Long name of a hat | 3 | =B2*2 |",
                ),
            ),
            FakeProvider.calls("Read", FakeProvider.args("file_path", "short.pdf")),
            FakeProvider.text("Done."),
        )
        onUi { t.answers.submit("Make a report") }
        waitFor("the documents", 60) { !t.answers.busy }
        val m = onUi { t.chat!!.messages.last() }
        same(null, m.error)
        same(
            listOf("ok", "ok", "err", "err", "ok", "ok"),
            m.parts.filter { it.tool.isNotEmpty() }.map { it.state },
        )
        same(listOf("report.pdf", "short.pdf", "stock.xlsx"), m.made.map { it.name }.sorted())
        yes(
            p.last().toString().contains("\"name\":\"Pdf\"") &&
                p.last().toString().contains("Write makes documents"),
            "the tools",
        )
        val dir =
            b.services
                .dataDir()
                .resolve(t.project.key())
                .resolve("chats")
                .resolve(onUi { t.chat!!.id })
        val joined = FileText.read(dir.resolve("short.pdf"))
        yes(joined.indexOf("Дальше") in 0 until joined.indexOf("Отчёт"), joined)
        fun shown(name: String): TabContent {
            onUi { t.editor.open(dir.resolve(name)) }
            waitFor(name) {
                t.editor.current?.let { it.title == name && t.editor.content(it) != null } == true
            }
            return onUi { t.editor.content(t.editor.current!!)!! }
        }
        val pdf = shown("report.pdf")
        yes(
            pdf.rows.all { it.text().length <= 101 } &&
                pdf.rows.any { it.text().contains("Hat 1 200") },
            pdf.rows.toString(),
        )
        same(pdf.rows.size, pdf.pieces.size)
        val sheet = shown("stock.xlsx").rows.map { it.text() }
        same(
            listOf(
                "=== Sheet: Stock ===",
                "   A                   B      C",
                "1  Name                Count  Sum",
                "2  Long name of a hat  3      {=B2*2}",
            ),
            sheet,
        )
        // long paragraphs of a document go on in rows without numbers
        val wrapped = DocumentRows.rows("a.docx", listOf(Diff.Row('+', 0, 5, long)))
        same(listOf(5, 0, 0), wrapped.map { it.after() })
        same(long, wrapped.joinToString("") { it.text() })
        Files.writeString(dir.resolve("broken.pdf"), "this is not a PDF")
        yes(shown("broken.pdf").note!!.contains("cannot be read"))
        onUi { t.dispose() }
    }
}

private fun checkToolsFallback(b: Bench, t: Workspace) {
    val p = b.provider
    val refuse = FakeProvider.error(400, "this model does not support tools")
    val reply = FakeProvider.text("Hi!")
    val previous = p.fallback
    val start = p.requests.size
    // A provider may already have refused stream_options. Count actual attempts, not scripted
    // slots.
    p.fallback =
        FakeProvider.Answer { exchange, request ->
            (if (request.has("tools")) refuse else reply).send(exchange, request)
        }
    try {
        onUi {
            t.openChat(null)
            t.answers.submit("Hello")
        }
        waitFor("the answer without tools") { !t.answers.busy }
        same("Hi!", onUi { t.chat!!.messages.last().plain })
        val attempts = p.requests.drop(start)
        yes(attempts.size >= 2 && attempts.dropLast(1).all { it.has("tools") })
        yes(!p.last().has("tools"), "tools were sent again")
        // A project must not silently fall back to text.
        val projectStart = p.requests.size
        onUi { b.ws.openChat(null) }
        b.ask("Hello")
        yes(b.last.error != null)
        yes(p.requests.size > projectStart && p.requests.drop(projectStart).all { it.has("tools") })
    } finally {
        p.fallback = previous
    }
}
