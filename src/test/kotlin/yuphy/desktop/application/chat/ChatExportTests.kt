// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import java.nio.file.Files
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.text.PDFTextStripper
import org.apache.pdfbox.text.TextPosition
import yuphy.desktop.application.ProjectScope
import yuphy.desktop.domain.chat.AnswerPart
import yuphy.desktop.domain.chat.Chat
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.infrastructure.DesktopServices
import yuphy.desktop.testing.*

internal fun chatExportTests() {
    test("long table cells and headers stay visible across PDF pages") {
        val folder = Files.createTempDirectory("table pages")
        val host = DesktopServices(folder)
        val scope = ProjectScope(host, host.projects.talk(), ::runOnUi, {})
        try {
            val long = "Строка body ".repeat(1000) + "LAST-CELL"
            for (header in listOf(false, true)) {
                val table =
                    if (header) "| Key | $long |\n|---|---|\n| A | Value |"
                    else "| Key | Description |\n|---|---|\n| A | $long |"
                val chat =
                    Chat().apply {
                        messages.add(
                            Message().apply {
                                role = Message.USER
                                text = "$table\n| B | END-ROW |\n\nAfter"
                            }
                        )
                    }
                val pdf = folder.resolve("table-$header.pdf")
                onUi { ChatExport(scope).save(chat, ChatFormat.PDF) { pdf } }
                waitFor("PDF with a large cell") { Files.exists(pdf) }
                PDDocument.load(pdf.toFile()).use { document ->
                    val reader =
                        object : PDFTextStripper() {
                            override fun processTextPosition(position: TextPosition) {
                                yes(
                                    position.yDirAdj in 0f..position.pageHeight,
                                    "text outside page at ${position.yDirAdj}",
                                )
                                super.processTextPosition(position)
                            }
                        }
                    val text = reader.getText(document)
                    same(1000, Regex("Строка").findAll(text).count())
                    yes(
                        text.contains("LAST-CELL") &&
                            text.contains("END-ROW") &&
                            text.contains("After")
                    )
                    if (!header) yes(Regex("Description").findAll(text).count() > 1)
                }
            }
        } finally {
            scope.dispose()
        }
    }

    test("export masks a private block spanning multiple messages with a provider configured") {
        val b = Bench(yuphy.engine.testing.FakeProvider(0))
        try {
            val chat =
                transcript().apply {
                    messages.first().text = "-----BEGIN PRIVATE KEY-----"
                    messages.last().parts.first { it.type == "text" }.text =
                        "sensitive-fixture-987\n-----END PRIVATE KEY-----"
                }
            val output = b.dir.resolve("test.md")
            onUi { b.ws.chatExport.save(chat, ChatFormat.MARKDOWN) { output } }
            waitFor("redacted Markdown") { Files.exists(output) }
            yes("sensitive-fixture" !in Files.readString(output))
        } finally {
            b.close()
            b.provider.close()
        }
    }

    test("a configured opaque key is hidden even without a password label") {
        val provider = yuphy.engine.testing.FakeProvider(0)
        val b = Bench(provider)
        try {
            val opaque = "opaque-fixture-79236"
            b.services.providerKeys.setKey(b.settings.value.connection(null), opaque)
            val chat =
                transcript().apply {
                    title = "Notes $opaque"
                    messages.first().text = "User $opaque"
                }
            val md = b.dir.resolve("export.md")
            val pdf = b.dir.resolve("export.pdf")
            val suggestions = mutableListOf<String>()
            onUi {
                b.ws.chatExport.save(chat, ChatFormat.MARKDOWN) {
                    suggestions.add(it)
                    md
                }
                b.ws.chatExport.save(chat, ChatFormat.PDF) {
                    suggestions.add(it)
                    pdf
                }
            }
            waitFor("masked exports") { Files.exists(md) && Files.exists(pdf) }
            yes(opaque !in Files.readString(md))
            yes(opaque !in PDDocument.load(pdf.toFile()).use { PDFTextStripper().getText(it) })
            yes(suggestions.size == 2 && suggestions.none { opaque in it })
        } finally {
            b.close()
            provider.close()
        }
    }

    test("export to an unavailable directory cannot damage an earlier file") {
        val dir = Files.createTempDirectory("export-error")
        val host = DesktopServices(dir)
        val scope = ProjectScope(host, host.projects.talk(), ::runOnUi, {})
        try {
            val previous = Files.writeString(dir.resolve("earlier.md"), "keep")
            onUi {
                ChatExport(scope).save(transcript(), ChatFormat.MARKDOWN) {
                    previous.resolve("copy")
                }
            }
            waitFor("disk error") { scope.flash?.contains("Could not save") == true }
            same("keep", Files.readString(previous))
            yes(!Files.exists(dir.resolve("copy.md")))
        } finally {
            scope.dispose()
        }
    }

    test(
        "long bilingual exports hide split instructions and secrets without losing the last page"
    ) {
        val dir = Files.createTempDirectory("Документы ")
        val host = DesktopServices(dir)
        val scope = ProjectScope(host, host.projects.talk(), ::runOnUi, {})
        try {
            val chat = transcript()
            val answer = chat.messages.last()
            fun add(value: String) {
                answer.parts.add(
                    AnswerPart().apply {
                        type = "text"
                        text = value
                    }
                )
            }
            add("\n~~~delegate\n")
            add("internal-split-998\n~~~\n")
            add("password = ")
            add("confidential-value-9128\n")
            add("\n[Link](https://example.org)\n" + "Длинная строка English ".repeat(600))
            add(
                "\n```text\n" +
                    (1..130).joinToString("\n") { "Строка $it" } +
                    "\n```\nПоследняя строка"
            )
            chat.messages.add(Message().apply { role = Message.USER })
            val initial = answer.parts.map { it.text }
            val md = dir.resolve("Чат.md")
            val pdf = dir.resolve("Чат.pdf")
            val export = ChatExport(scope)
            onUi {
                export.save(chat, ChatFormat.MARKDOWN) { md }
                export.save(chat, ChatFormat.PDF) { pdf }
            }
            waitFor("long exports", 45) { Files.exists(pdf) && Files.exists(md) }
            val printed =
                PDDocument.load(pdf.toFile()).use {
                    yes(it.numberOfPages > 2)
                    PDFTextStripper().getText(it)
                }
            for (output in listOf(Files.readString(md), printed)) {
                yes("internal-split" !in output && "confidential-value" !in output)
                yes("Строка 130" in output && "Последняя строка" in output && "Link" in output)
            }
            same(initial, answer.parts.map { it.text })
        } finally {
            scope.dispose()
        }
    }

    test("Markdown and PDF export only visible text in order, including clarifications") {
        val dir = Files.createTempDirectory("Экспорт чата ")
        val host = DesktopServices(dir)
        val scope = ProjectScope(host, host.projects.talk(), ::runOnUi, {})
        try {
            val export = ChatExport(scope)
            val chat = transcript()
            val md = dir.resolve("копия.md")
            val pdf = dir.resolve("копия.PDF")
            onUi {
                export.save(chat, ChatFormat.MARKDOWN) { name ->
                    yes(name.endsWith(".md") && '/' !in name && ':' !in name)
                    dir.resolve("копия")
                }
                export.save(chat, ChatFormat.PDF) { pdf }
                chat.messages.last().parts.last().text = "changed-after-snapshot"
            }
            waitFor("both exports") { Files.exists(md) && Files.exists(pdf) }
            val markdown = Files.readString(md)
            yes(markdown.startsWith("# План") && "## You" in markdown && "## Assistant" in markdown)
            yes("<img" !in markdown && "![" !in markdown)
            yes("```java" in markdown && "if (a < b)" in markdown, markdown)
            val printed = PDDocument.load(pdf.toFile()).use { PDFTextStripper().getText(it) }
            for (text in listOf(markdown, printed)) {
                var end = -1
                for (word in listOf("План", "Вопрос", "note.txt", "Начало", "Уточнение", "Ответ")) {
                    val index = text.indexOf(word)
                    yes(index > end, text)
                    end = index
                }
                for (hidden in
                    listOf(
                        "internal-only",
                        "changed-after-snapshot",
                        "private-dir",
                        "confidential",
                    )) {
                    yes(hidden !in text, text)
                }
            }
        } finally {
            scope.dispose()
        }
    }

    test("export can be cancelled and never replaces an existing file") {
        val dir = Files.createTempDirectory("chat-export")
        val host = DesktopServices(dir)
        val scope = ProjectScope(host, host.projects.talk(), ::runOnUi, {})
        try {
            val export = ChatExport(scope)
            val original = Files.writeString(dir.resolve("readme.md"), "original")
            onUi {
                export.save(transcript(), ChatFormat.PDF) { null }
                same(null, scope.flash)
                export.save(transcript(), ChatFormat.MARKDOWN) { original }
            }
            waitFor("collision reported") { scope.flash?.contains("already exists") == true }
            same("original", Files.readString(original))
        } finally {
            scope.dispose()
        }
    }
}

private fun transcript() =
    Chat().apply {
        title = "План: 1/2"
        archived = true
        messages.add(
            Message().apply {
                role = Message.USER
                text = "Вопрос\npassword = confidential-9128"
                files.add("C:\\private-dir\\note.txt")
                pre = "internal-only"
            }
        )
        messages.add(
            Message().apply {
                role = Message.ASSISTANT
                done = true
                fun part(kind: String, content: String) {
                    parts.add(
                        AnswerPart().apply {
                            type = kind
                            text = content
                        }
                    )
                }
                part("think", "internal-only")
                part("step", "internal-only")
                part("text", "Начало\n```delegate\ninternal-only\n```")
                part("guidance", "Уточнение")
                part(
                    "text",
                    "Ответ\n```java\nif (a < b) return;\n```\n![photo](missing.png)\n<img src='missing.png'>",
                )
            }
        )
    }
