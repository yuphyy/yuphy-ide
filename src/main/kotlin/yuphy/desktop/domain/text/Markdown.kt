// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.text

/** A piece of a line of text. */
data class Span(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val code: Boolean = false,
    val strike: Boolean = false,
    val link: String? = null,
)

sealed interface Block {
    data class Paragraph(val spans: List<Span>) : Block

    data class Heading(val level: Int, val spans: List<Span>) : Block

    data class Code(val language: String, val text: String) : Block

    data class Item(val depth: Int, val mark: String, val spans: List<Span>) : Block

    data class Quote(val blocks: List<Block>) : Block

    data class Table(val rows: List<List<List<Span>>>) : Block

    data object Rule : Block
}

/** The part of Markdown that models use in their answers. */
object Markdown {
    fun parse(text: String): List<Block> = MarkdownBlocks(text).read()

    /**
     * Code first, then links, bold, italic and strikethrough; marks without a pair stay as they
     * are.
     */
    fun inline(text: String): List<Span> = MarkdownSpans().read(text)
}
