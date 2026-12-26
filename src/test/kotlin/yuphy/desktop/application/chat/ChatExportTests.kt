// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import java.nio.file.Files
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.text.PDFTextStripper
import yuphy.desktop.application.ProjectScope
import yuphy.desktop.domain.chat.AnswerPart
import yuphy.desktop.domain.chat.Chat
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.infrastructure.DesktopServices
import yuphy.desktop.testing.*

internal fun chatExportTests() {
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
