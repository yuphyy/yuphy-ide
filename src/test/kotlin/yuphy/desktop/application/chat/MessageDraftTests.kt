// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import java.nio.file.Files
import yuphy.desktop.testing.*

internal fun messageDraftTests(bench: Bench) {
    test("local attachment preview is opt-in, byte counted, bounded and never sends or edits") {
        val root = Files.createTempDirectory("Вложения").toRealPath()
        val draft = MessageDraft(bench.ws.scope)
        val text = "Пример\n" + "a".repeat(2500)
        val original = Files.writeString(root.resolve("тест.java"), text)
        val secret = Files.writeString(root.resolve(".env"), "private")
        val large = Files.write(root.resolve("large.md"), ByteArray(65537))
        val binary = Files.write(root.resolve("test.bin"), byteArrayOf(0, 1))
        onUi { draft.attach(listOf(original, secret, large, binary)) }
        val files = onUi { draft.files.toList() }
        same(4, files.size)
        val info = attachmentInfo(files.first(), false)
        same(Files.size(original), info.size)
        same(null, info.text)
        same(text.take(2000), attachmentInfo(files.first(), true).text)
        files.drop(1).forEach { same(null, attachmentInfo(it, true).text) }
        onUi {
            files.forEach(draft::detach)
            yes(draft.files.isEmpty())
        }
        same(text, Files.readString(original))
        same("private", Files.readString(secret))
    }

    test("selected attachment preview respects the range and rejects a later replacement") {
        val root = Files.createTempDirectory("Проверка ").toRealPath()
        val file =
            Files.writeString(root.resolve("notes 2.txt"), "\uFEFFbefore\r\nselected 🐝\rafter")
        val item = onUi {
            val draft = MessageDraft(bench.ws.scope)
            draft.attach(listOf(file), 2, 2)
            draft.files.single()
        }
        same(null, attachmentInfo(item, false).text)
        same("selected 🐝", attachmentInfo(item, true).text)
        Files.move(file, root.resolve("saved"))
        Files.writeString(file, "before\nreplacement\nafter")
        val result = attachmentInfo(item, true)
        yes(!result.canPreview && result.changed && result.text == null)
    }

    test("draft: quote only in this chat, keep the draft and its files, send explicitly") {
        val file = Files.createTempFile("draft", ".md").toRealPath()
        onUi {
            val draft = MessageDraft(bench.ws.scope)
            draft.quote(" \n ")
            same(0, draft.version)
            draft.text = "Keep this"
            draft.attach(listOf(file))
            draft.quote("Код\r\n  return 42\n\n/test")
            same(1, draft.version)
            val text = "Keep this\n\n> Код\n>   return 42\n> \n> /test\n\n"
            same(text, draft.text)
            draft.switchChat("first", "second")
            same("", draft.text)
            yes(draft.files.isEmpty())
            draft.quote("Other")
            same("> Other\n\n", draft.text)
            draft.switchChat("second", "first")
            draft.quote("More")
            draft.text += "Why?"
            val message = draft.take(draft.text)
            same(text + "> More\n\nWhy?", message.text)
            same(file, message.files.single().path)
            same("", draft.text)
        }
    }
}
