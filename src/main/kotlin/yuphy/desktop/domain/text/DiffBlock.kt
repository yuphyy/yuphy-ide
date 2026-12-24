// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.text

import yuphy.engine.file.Diff

/**
 * Source lines are one-based. An empty side starts at the line where the other side fits. [rows]
 * indexes the displayed comparison, starting at zero.
 */
data class DiffBlock(val before: IntRange, val after: IntRange, val rows: IntRange) {
    companion object {
        fun group(source: List<Diff.Row>): List<DiffBlock> = buildList {
            var index = 0
            var before = 1
            var after = 1
            while (index < source.size) {
                val row = source[index]
                if (row.kind() == ' ') {
                    before = row.before() + 1
                    after = row.after() + 1
                    index++
                    continue
                }
                val start = index
                val oldStart = before
                val newStart = after
                while (index < source.size && source[index].kind() != ' ') {
                    val change = source[index++]
                    if (change.before() != 0) before = change.before() + 1
                    if (change.after() != 0) after = change.after() + 1
                }
                add(DiffBlock(oldStart until before, newStart until after, start until index))
            }
        }
    }
}
