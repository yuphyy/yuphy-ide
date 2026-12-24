// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.text

/** Reads a text block by block. */
internal class MarkdownBlocks(text: String) {
    private val lines = text.replace("\r\n", "\n").split('\n')
    private val blocks = ArrayList<Block>()
    /** Lines of the paragraph that is not finished yet. */
    private val paragraph = ArrayList<String>()
    /** The line to read next. */
    private var at = 0

    fun read(): List<Block> {
        while (at < lines.size) {
            val line = lines[at]
            val block =
                if (line.isBlank()) null
                else
                    code(line)
                        ?: heading(line)
                        ?: rule(line)
                        ?: quote(line)
                        ?: table(line)
                        ?: item(line)
            when {
                block != null -> blocks.add(block)
                line.isBlank() -> endParagraph()
                else -> paragraph.add(line)
            }
            if (block == null) at++
        }
        endParagraph()
        return blocks
    }

    private fun endParagraph() {
        if (paragraph.isNotEmpty())
            blocks.add(Block.Paragraph(Markdown.inline(paragraph.joinToString("\n") { it.trim() })))
        paragraph.clear()
    }

    /** Another block begins here; the reading goes on after its first line. */
    private fun begin() {
        endParagraph()
        at++
    }

    /** Takes lines while they belong to the block. */
    private fun takeWhile(belongs: (String) -> Boolean): List<String> {
        val from = at
        while (at < lines.size && belongs(lines[at])) at++
        return lines.subList(from, at)
    }

    // --------------------------------------------------------------- the blocks --
    // each returns null when the line begins something else

    private fun code(line: String): Block? {
        val fence = FENCE.matchEntire(line) ?: return null
        begin()
        val (mark, language) = fence.destructured
        val indent = line.length - line.trimStart().length
        val body = takeWhile { l ->
            l.trim().let { !it.startsWith(mark) || it.any { c -> c != mark[0] } }
        }
        at++
        return Block.Code(
            language.lowercase(),
            body.joinToString("\n") {
                if (indent > 0 && it.take(indent).isBlank()) it.drop(indent) else it
            },
        )
    }

    private fun heading(line: String): Block? {
        val (marks, words) = HEADING.matchEntire(line)?.destructured ?: return null
        begin()
        return Block.Heading(marks.length, Markdown.inline(words))
    }

    private fun rule(line: String): Block? {
        if (!RULE.matches(line)) return null
        begin()
        return Block.Rule
    }

    private fun quote(line: String): Block? {
        if (!isQuote(line)) return null
        endParagraph()
        return Block.Quote(
            Markdown.parse(
                takeWhile(::isQuote).joinToString("\n") { it.trimStart().drop(1).removePrefix(" ") }
            )
        )
    }

    private fun isQuote(line: String) = line.trimStart().startsWith(">")

    private fun table(line: String): Block? {
        val under = lines.getOrNull(at + 1) ?: return null
        if ('|' !in line || '-' !in under || '|' !in under || !TABLE_LINE.matches(under))
            return null
        begin()
        at++
        val rows = listOf(cells(line)) + takeWhile { '|' in it && it.isNotBlank() }.map(::cells)
        return Block.Table(rows.map { r -> List(rows[0].size) { r.getOrElse(it) { emptyList() } } })
    }

    private fun cells(line: String): List<List<Span>> {
        val row =
            line.trim().removePrefix("|").let {
                if (it.endsWith("|") && !it.endsWith("\\|")) it.dropLast(1) else it
            }
        val out = arrayListOf(StringBuilder())
        var code = false
        var i = 0
        while (i < row.length) {
            val c = row[i++]
            if (c == '`') code = !code
            when {
                c == '\\' && row.getOrNull(i) == '|' -> {
                    out.last().append('|')
                    i++
                }
                c == '|' && !code -> out.add(StringBuilder())
                else -> out.last().append(c)
            }
        }
        return out.map { Markdown.inline(it.toString().trim()) }
    }

    private fun item(line: String): Block? {
        val (indent, mark, words) = ITEM.matchEntire(line)?.destructured ?: return null
        begin()
        val more = takeWhile {
            it.isNotBlank() && it.startsWith("  ") && !ITEM.matches(it) && !FENCE.matches(it)
        }
        val body = (listOf(words) + more.map { it.trim() }).joinToString("\n")
        val task = TASK.find(body)
        val shown =
            when {
                task != null -> if (task.groupValues[1].isBlank()) "☐" else "☑"
                mark[0].isDigit() -> mark.dropLast(1) + "."
                else -> "•"
            }
        val depth = indent.replace("\t", "    ").length / 2
        return Block.Item(
            minOf(depth, MAX_DEPTH),
            shown,
            Markdown.inline(body.removePrefix(task?.value ?: "")),
        )
    }

    private companion object {
        val FENCE = Regex("""^\s*(`{3,}|~{3,})\s*([^\s`]*).*$""")
        val HEADING = Regex("""^(#{1,6})\s+(.+?)\s*#*$""")
        val ITEM = Regex("""^(\s*)([-*+]|\d{1,4}[.)])\s+(.*)$""")
        val RULE = Regex("""^\s*([-*_])(\s*\1){2,}\s*$""")
        val TABLE_LINE = Regex("""^\s*\|?\s*:?-{1,}:?\s*(\|\s*:?-{1,}:?\s*)*\|?\s*$""")
        val TASK = Regex("""^\[([ xX])]\s+""")
        const val MAX_DEPTH = 6
    }
}
