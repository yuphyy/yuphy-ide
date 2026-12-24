// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.editor

import yuphy.desktop.testing.*
import yuphy.engine.file.Diff

internal fun reviewLinesTests() {
    test("diff selection maps added, removed and mixed ranges to the right versions") {
        val rows = Diff.rows("first\nleft\nright\nlast", "first\ncenter\nlast")
        same(listOf(' ', '-', '-', '+', ' '), rows.map { it.kind() })
        val removed = ReviewLines.selected(rows, 1..2)!!
        same(2..3, removed.before)
        same(null, removed.after)
        same("Before · lines 2–3", removed.label)
        val added = ReviewLines.selected(rows, 3..3)!!
        same(null, added.before)
        same(2..2, added.after)
        same("After · line 2", added.label)
        val mixed = ReviewLines.selected(rows, 1..3)!!
        same(2..3, mixed.before)
        same(2..2, mixed.after)
        same(3..3, ReviewLines.selected(rows, 4..4)!!.after)
        same(null, ReviewLines.selected(rows, 1..5))
        same(null, ReviewLines.selected(rows, 2..1))
        same(null, ReviewLines.selected(listOf(Diff.Row(' ', 0, 0, "wrapped")), 0..0))
    }
}
