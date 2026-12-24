// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.text

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.domain.text.Block
import yuphy.desktop.domain.text.Markdown
import yuphy.desktop.domain.text.Span
import yuphy.desktop.ui.git.Item
import yuphy.desktop.ui.kit.Divider
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.round
import yuphy.desktop.ui.theme.Mono
import yuphy.desktop.ui.theme.Palette
import yuphy.desktop.ui.theme.c
import yuphy.desktop.ui.theme.sans

/** "src/App.kt:12" or "App.kt": worth opening from the answer. */
private val PATH =
    Regex("""(?:[\w.@~+-]+[/\\])*[\w.@+-]+\.[A-Za-z][A-Za-z0-9]{0,9}(?::\d+(?:[-–]\d+)?)?""")

private typealias FileLink = (target: String, label: String) -> Unit

/** An answer of the model. [open] shows a file it mentions, [browse] opens a link. */
@Composable
fun MarkdownText(
    text: String,
    open: (String) -> Unit,
    browse: (String) -> Unit,
    copy: (String) -> Unit,
) {
    val blocks = remember(text) { Markdown.parse(text) }
    MarkdownText(blocks, { target, _ -> open(target) }, browse, copy)
}

@Composable
internal fun MarkdownText(
    blocks: List<Block>,
    open: FileLink,
    browse: (String) -> Unit,
    copy: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) { Blocks(blocks, open, browse, copy) }
}

@Composable
private fun Blocks(
    blocks: List<Block>,
    open: FileLink,
    browse: (String) -> Unit,
    copy: (String) -> Unit,
) {
    for (b in blocks) when (b) {
        is Block.Paragraph -> Inline(b.spans, open, browse)
        is Block.Heading ->
            Inline(
                b.spans,
                open,
                browse,
                Modifier.padding(top = 4.dp),
                if (b.level <= 1) 18 else if (b.level == 2) 16 else 14,
                true,
            )
        is Block.Item ->
            Row(Modifier.padding(start = (b.depth * 18).dp)) {
                Label(b.mark, Modifier.widthIn(min = 18.dp), color = c.mute, size = 14.sp)
                Spacer(Modifier.width(4.dp))
                Inline(b.spans, open, browse)
            }
        is Block.Quote ->
            Row(Modifier.height(IntrinsicSize.Min)) {
                Box(Modifier.width(3.dp).fillMaxHeight().background(c.line, round(2)))
                Column(
                    Modifier.padding(start = 11.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Blocks(b.blocks, open, browse, copy)
                }
            }
        is Block.Code -> CodeBlock(b, copy)
        is Block.Table -> Table(b, open, browse)
        Block.Rule -> Divider(Modifier.padding(vertical = 4.dp))
    }
}

@Composable
private fun Inline(
    spans: List<Span>,
    open: FileLink,
    browse: (String) -> Unit,
    modifier: Modifier = Modifier,
    size: Int = 14,
    bold: Boolean = false,
) {
    val p = c
    val openNow by rememberUpdatedState(open)
    val browseNow by rememberUpdatedState(browse)
    val text =
        remember(spans, p) {
            annotated(spans, p, { target, label -> openNow(target, label) }, { browseNow(it) })
        }
    BasicText(
        text,
        modifier,
        sans(p.ink, size.sp, if (bold) FontWeight.SemiBold else FontWeight.Normal),
    )
}

fun annotated(
    spans: List<Span>,
    p: Palette,
    open: FileLink,
    browse: (String) -> Unit,
): AnnotatedString = buildAnnotatedString {
    for ((index, s) in spans.withIndex()) {
        val style =
            SpanStyle(
                fontWeight = if (s.bold) FontWeight.SemiBold else null,
                fontStyle = if (s.italic) FontStyle.Italic else null,
                textDecoration = if (s.strike) TextDecoration.LineThrough else null,
                fontFamily = if (s.code) Mono else null,
                fontSize = if (s.code) 12.5.sp else androidx.compose.ui.unit.TextUnit.Unspecified,
                background = if (s.code) p.raise else androidx.compose.ui.graphics.Color.Unspecified,
            )
        val link = s.link
        val path = s.code && PATH.matches(s.text)
        when {
            link != null && (link.startsWith("http://") || link.startsWith("https://")) ->
                withLink(LinkAnnotation.Clickable("url", linkStyles(p)) { browse(link) }) {
                    withStyle(style) { append(s.text) }
                }
            path || link != null ->
                withLink(
                    LinkAnnotation.Clickable("file", linkStyles(p)) {
                        // A bold word in a link must have the same action as the rest of its label.
                        var first = index
                        if (link != null) while (first > 0 && spans[first - 1].link == link) first--
                        open(link ?: s.text, spans[first].text)
                    }
                ) {
                    withStyle(style) { append(s.text) }
                }
            else -> withStyle(style) { append(s.text) }
        }
    }
}

private fun linkStyles(p: Palette) =
    TextLinkStyles(
        SpanStyle(color = p.accent),
        hoveredStyle = SpanStyle(color = p.accent, textDecoration = TextDecoration.Underline),
    )

@Composable
private fun Table(t: Block.Table, open: FileLink, browse: (String) -> Unit) {
    val p = c
    val columns = t.rows.firstOrNull()?.size ?: return
    // a wide column gets more room, but a narrow one stays readable
    val weights =
        remember(t) {
            List(columns) { i ->
                t.rows.maxOf { r -> r[i].sumOf { it.text.length } }.coerceIn(6, 60).toFloat()
            }
        }
    Column(Modifier.fillMaxWidth().border(1.dp, p.line, round(8))) {
        t.rows.forEachIndexed { n, row ->
            if (n > 0) Divider()
            Row(
                Modifier.fillMaxWidth()
                    .then(if (n == 0) Modifier.background(p.raise, round(8)) else Modifier)
            ) {
                row.forEachIndexed { i, cell ->
                    Inline(
                        cell,
                        open,
                        browse,
                        Modifier.weight(weights[i]).padding(horizontal = 10.dp, vertical = 6.dp),
                        13,
                        n == 0,
                    )
                }
            }
        }
    }
}
