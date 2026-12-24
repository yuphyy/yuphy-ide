// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.text

import yuphy.desktop.testing.same
import yuphy.desktop.testing.test
import yuphy.engine.file.Diff

internal fun fileMatchesTests() {
    test("find in file: Cyrillic, literal punctuation, whitespace and skipped rows") {
        val rows = listOf("", "Ёж.ёж. ёж!", "", "  ёЖ.", "").map { Diff.Row(' ', 1, 1, it) }
        val hits = FileMatches(rows, "ЁЖ.")
        same(3, hits.size)
        same(listOf(1, 1, 3), (0 until hits.size).map(hits::row))
        same(listOf(0, 3, 2), (0 until hits.size).map(hits::column))
        same(listOf(0, 1), hits.indices(1).toList())
        same(emptyList(), hits.indices(2).toList())
        same(1, FileMatches(rows, "  ").size)
        same(0, FileMatches(rows, "").size)
        same(1, FileMatches(rows, "ёж. ").size)
        same(0, FileMatches(rows, "ёж!  ёж").size)
    }
    test("find in file: adjacent matches do not overlap or stop at a limit") {
        val hits = FileMatches(listOf(Diff.Row(' ', 1, 1, "a".repeat(20001))), "aa")
        same(10000, hits.size)
        same(19998, hits.column(9999))
        same(0, hits.row(9999))
        same(9999..9999, hits.indices(0, 19997))
        same(9999..9999, hits.indices(0, 19998))
    }
}
