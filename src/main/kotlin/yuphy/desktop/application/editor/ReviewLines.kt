// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.editor

import yuphy.desktop.common.tr
import yuphy.engine.file.Diff

/** Row indices in a comparison are not line numbers in either file. */
class ReviewLines private constructor(val before: IntRange?, val after: IntRange?) {
    val label: String
        get() =
            listOfNotNull(
                    before?.let { tr("Before · ${line(it)}", "До правки · ${line(it)}") },
                    after?.let { tr("After · ${line(it)}", "После правки · ${line(it)}") },
                )
                .joinToString("   →   ")

    fun request(path: String, comment: String): String =
        tr("Please revise `$path`", "Доработай `$path`") + " ($label)\n" + comment

    private fun line(lines: IntRange): String {
        if (lines.first == lines.last) return tr("line ${lines.first}", "строка ${lines.first}")
        val range = "${lines.first}–${lines.last}"
        return tr("lines $range", "строки $range")
    }

    companion object {
        fun selected(rows: List<Diff.Row>, indices: IntRange): ReviewLines? {
            if (
                indices.isEmpty() || indices.first !in rows.indices || indices.last !in rows.indices
            )
                return null
            val block = rows.subList(indices.first, indices.last + 1)
            fun span(number: (Diff.Row) -> Int): IntRange? {
                val first = block.firstOrNull { number(it) > 0 } ?: return null
                val last = block.last { number(it) > 0 }
                return number(first)..number(last)
            }
            val after = span { it.after() }
            val before = if (block.any { it.kind() == '-' }) span { it.before() } else null
            if (before == null && after == null) return null
            return ReviewLines(before, after)
        }
    }
}
