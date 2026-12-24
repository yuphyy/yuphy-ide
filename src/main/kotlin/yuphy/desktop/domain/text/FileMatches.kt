// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.text

import yuphy.engine.file.Diff

/** Offsets into the displayed rows, including expanded tabs and both sides of a comparison. */
class FileMatches(rows: List<Diff.Row>, query: String) {
    val length = query.length
    private val first = IntArray(rows.size + 1)
    // A common one-letter query can match millions of times. Keep just an offset per hit.
    private var columns = IntArray(64)
    var size = 0
        private set

    init {
        if (length > 0) {
            for ((index, row) in rows.withIndex()) {
                val line = row.text()
                var from = 0
                while (from <= line.length - length) {
                    val column = line.indexOf(query, from, ignoreCase = true)
                    if (column < 0) break
                    if (size == columns.size) columns = columns.copyOf(size * 2)
                    columns[size++] = column
                    from = column + length
                }
                first[index + 1] = size
            }
        }
    }

    fun indices(row: Int, fromColumn: Int = 0): IntRange {
        val start = first[row]
        val end = first[row + 1]
        if (fromColumn == 0 || start == end) return start until end
        val found = columns.binarySearch(fromColumn, start, end)
        return (if (found < 0) -found - 1 else found) until end
    }

    fun column(index: Int): Int = columns[index]

    fun row(index: Int): Int {
        require(index in 0 until size)
        var low = 0
        var high = first.lastIndex
        while (low + 1 < high) {
            val middle = (low + high) ushr 1
            if (first[middle] <= index) low = middle else high = middle
        }
        return low
    }
}
