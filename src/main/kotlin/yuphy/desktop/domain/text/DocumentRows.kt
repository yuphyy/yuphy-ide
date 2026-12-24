// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.text

import yuphy.desktop.common.text
import yuphy.engine.document.Documents
import yuphy.engine.file.Diff

/** How the text of a document is laid out in the panel for code. */
object DocumentRows {
    private const val WIDE = 100
    private const val CELL = 40

    fun isDocument(name: String): Boolean = Documents.canRead(name)

    fun image(name: String): Boolean =
        Documents.extension(name) in setOf("png", "jpg", "jpeg", "bmp", "gif", "tif", "tiff")

    fun office(name: String): Boolean =
        Documents.extension(name) in
            setOf("docx", "docm", "pptx", "pptm", "xlsx", "xlsm", "odt", "ods", "odp")

    fun hasPreview(name: String) = isDocument(name) || image(name) || office(name)

    fun rows(name: String, rows: List<Diff.Row>): List<Diff.Row> =
        if (name.endsWith(".xlsx", true) || name.endsWith(".xlsm", true)) columns(rows)
        else wrapped(rows)

    fun wrappedBlocks(
        blocks: List<DiffBlock>,
        sourceSize: Int,
        rows: List<Diff.Row>,
    ): List<DiffBlock> {
        if (blocks.isEmpty()) return blocks
        val starts = IntArray(sourceSize + 1)
        var source = 0
        rows.forEachIndexed { index, row ->
            if (row.before() != 0 || row.after() != 0) starts[source++] = index
        }
        starts[sourceSize] = rows.size
        return blocks.map { block ->
            block.copy(rows = starts[block.rows.first] until starts[block.rows.last + 1])
        }
    }

    /** Paragraphs are long: they go on in the next row, which has no number of its own. */
    private fun wrapped(rows: List<Diff.Row>): List<Diff.Row> =
        rows.flatMap { r ->
            if (r.text().length <= WIDE) return@flatMap listOf(r)
            val out = ArrayList<Diff.Row>()
            var rest = r.text()
            while (rest.isNotEmpty()) {
                val space = if (rest.length <= WIDE) -1 else rest.lastIndexOf(' ', WIDE)
                val cut =
                    if (rest.length <= WIDE) rest.length
                    else if (space > WIDE / 2) space + 1 else WIDE
                out.add(
                    if (out.isEmpty())
                        Diff.Row(r.kind(), r.before(), r.after(), rest.substring(0, cut))
                    else Diff.Row(r.kind(), 0, 0, rest.substring(0, cut))
                )
                rest = rest.substring(cut)
            }
            out
        }

    /** Cells stand under each other; every sheet has its own widths. */
    private fun columns(rows: List<Diff.Row>): List<Diff.Row> {
        val out = ArrayList<Diff.Row>()
        var i = 0
        while (i < rows.size) {
            var end = i + 1
            while (end < rows.size && !rows[end].text().startsWith("=== ")) end++
            val sheet = rows.subList(i, end).map { it to it.text().split('\t') }
            val widths = IntArray(sheet.maxOf { it.second.size })
            for ((_, cells) in sheet) if (cells.size > 1)
                cells.forEachIndexed { x, s -> widths[x] = maxOf(widths[x], minOf(CELL, s.length)) }
            sheet.mapTo(out) { (r, cells) ->
                if (cells.size == 1) r
                else
                    Diff.Row(
                        r.kind(),
                        r.before(),
                        r.after(),
                        cells
                            .mapIndexed { x, s ->
                                if (x == 0) s.padStart(widths[0]) else s.padEnd(widths[x])
                            }
                            .joinToString("  ")
                            .trimEnd(),
                    )
            }
            i = end
        }
        return out
    }
}
