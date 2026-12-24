// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.editor

import yuphy.desktop.domain.text.DiffBlock
import yuphy.desktop.testing.*

internal fun diffBlockTests() {
    test("diff blocks keep adjacent replacements together across repeated text and CRLF") {
        val before = "same\r\nold\r\nold\r\nsame\r\nold\r\nsame\r\n"
        val after = "same\nnew\nsame\nnew\nnew\nsame\n"
        val content = TabContent.compare("sample.txt", before, after)
        same(listOf(DiffBlock(2..3, 2..2, 1..3), DiffBlock(5..5, 4..5, 5..7)), content.blocks)
        same(after, content.text)
        val sameLines = TabContent.compare("same.txt", before, before.replace("\r\n", "\n"))
        yes(sameLines.blocks.isEmpty() && sameLines.note != null)
        yes(TabContent.compare("data", TabContent.BINARY, after).blocks.isEmpty())
    }
    test("diff blocks preserve insertion points at the start and end and in empty files") {
        fun compare(old: String, new: String) = TabContent.compare("sample", old, new).blocks
        val blocks = compare("one\ntwo\nend", "start\none\ntwo")
        same(2, blocks.size)
        val first = blocks.first()
        yes(first.before.isEmpty())
        same(1, first.before.first)
        same(1..1, first.after)
        val last = blocks.last()
        same(3..3, last.before)
        yes(last.after.isEmpty())
        same(4, last.after.first)
        val added = compare("", "\r\nnew\r\n").single()
        same(1..2, added.after)
        yes(added.before.isEmpty() && added.before.first == 1)
        val removed = compare("old\n\n", "").single()
        same(1..2, removed.before)
        yes(removed.after.isEmpty() && removed.after.first == 1)
        yes(compare("", "").isEmpty())
    }
    test("diff blocks keep source numbers when the viewer wraps paragraphs and expands tabs") {
        val paragraph = "x".repeat(205)
        val before = "$paragraph\n$paragraph\nsame\n\tend"
        val after = "$paragraph\r\n\tfirst\r\nsame\r\n$paragraph"
        val content = TabContent.compare("sample.docx", before, after)
        same(listOf(DiffBlock(2..2, 2..2, 3..6), DiffBlock(4..4, 4..4, 8..11)), content.blocks)
        same("    first", content.rows[6].text())
        same(after, content.text)
    }
}
