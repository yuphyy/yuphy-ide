// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import java.nio.file.Files
import yuphy.desktop.testing.*

internal fun messageDraftTests(bench: Bench) {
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
