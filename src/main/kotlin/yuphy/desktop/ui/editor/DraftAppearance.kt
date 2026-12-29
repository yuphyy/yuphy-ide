// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.editor

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt
import yuphy.desktop.application.ProjectScope
import yuphy.desktop.domain.text.Highlight
import yuphy.desktop.domain.text.Piece
import yuphy.desktop.ui.theme.Palette
import yuphy.desktop.ui.theme.c
import yuphy.desktop.ui.theme.mono

/** UTF-16 offsets in the actual buffer. Tabs and soft wraps do not change these offsets. */
internal class DraftLines(val text: String) {
    private val starts: IntArray =
        IntArray(1 + text.count { it == '\n' }).also { offsets ->
            for (index in 1 until offsets.size) offsets[index] =
                text.indexOf('\n', offsets[index - 1]) + 1
        }
    val count: Int
        get() = starts.size

    fun start(index: Int) = starts[index]

    fun position(offset: Int): String {
        val row = starts.binarySearch(offset).let { if (it < 0) -it - 2 else it }
        return (row + 1).toString() + ":" + (offset - start(row) + 1)
    }

    fun visible(layout: TextLayoutResult?, top: Int, height: Int): IntRange {
        if (layout == null || layout.layoutInput.text.text != text || height == 0)
            return IntRange.EMPTY
        // On Desktop getLineStart may point to the preceding newline for a final empty row.
        // Search the same mapping that places the labels, including wrapped continuations.
        fun at(y: Int): Int {
            val row = layout.getLineForVerticalPosition(y.toFloat())
            var low = 0
            var high = count
            while (low + 1 < high) {
                val middle = (low + high) ushr 1
                if (layout.getLineForOffset(start(middle)) <= row) low = middle else high = middle
            }
            return low
        }
        return at(top)..at(top + height - 1)
    }

    fun lineForHighlight(index: Int): String {
        val end = if (index == count - 1) text.length else start(index + 1) - 1
        return if (end - start(index) > Highlight.MAX_LINE) ""
        else text.substring(start(index), end)
    }
}

@Composable
internal fun LineNumbers(
    lines: DraftLines,
    layout: TextLayoutResult?,
    scroll: ScrollState,
    visible: IntRange,
) {
    val style = mono(c.comment)
    val measure = rememberTextMeasurer()
    val digits = lines.count.toString().length.coerceAtLeast(3)
    val width =
        with(LocalDensity.current) {
            measure.measure("0".repeat(digits), style).size.width.toDp() + 28.dp
        }
    Box(
        Modifier.width(width)
            .fillMaxHeight()
            .clipToBounds()
            .scrollable(scroll, Orientation.Vertical, reverseDirection = true)
            .padding(end = 14.dp),
        contentAlignment = Alignment.TopEnd,
    ) {
        if (layout == null) return@Box
        for (index in visible) key(index) {
            val row = layout.getLineForOffset(lines.start(index))
            val baseline = layout.getLineBaseline(row).roundToInt()
            BasicText(
                (index + 1).toString(),
                Modifier.layout { measurable, constraints ->
                    val label = measurable.measure(constraints)
                    layout(label.width, label.height) {
                        label.place(0, baseline - label[FirstBaseline] - scroll.value)
                    }
                },
                style,
            )
        }
    }
}

private const val PAGE_LINES = 80
private const val IMMEDIATE_CHARS = 16000
private const val TYPING_DELAY_MS = 65L

/** Cache a page beyond the viewport so that scrolling rarely changes the text layout. */
internal fun DraftLines.page(visible: IntRange): IntRange {
    val first = if (visible.isEmpty()) 0 else visible.first
    val last = if (visible.isEmpty()) 0 else visible.last
    return ((first / PAGE_LINES - 1) * PAGE_LINES).coerceAtLeast(0) until
        ((last / PAGE_LINES + 2) * PAGE_LINES).coerceAtMost(count)
}

@Composable
internal fun draftColors(
    scope: ProjectScope,
    lines: DraftLines,
    language: String,
    visible: IntRange,
): VisualTransformation {
    val colors = c
    val page = lines.page(visible)
    if (lines.text.length <= IMMEDIATE_CHARS)
        return remember(lines, language, page, colors) { lines.tint(language, page, colors) }
    var result by remember(lines, language, colors) { mutableStateOf(VisualTransformation.None) }
    DisposableEffect(lines, language, page, colors) {
        val cancelled = AtomicBoolean()
        val scheduled =
            scope.later(TYPING_DELAY_MS) {
                scope.background {
                    val tint = lines.tint(language, page, colors, cancelled::get)
                    scope.ui { if (!cancelled.get()) result = tint }
                }
            }
        onDispose {
            cancelled.set(true)
            scheduled?.cancel(false)
        }
    }
    return result
}

internal fun DraftLines.tint(
    language: String,
    page: IntRange,
    colors: Palette,
    cancelled: () -> Boolean = { false },
): VisualTransformation {
    val scan = Highlight.scanner(language) ?: return VisualTransformation.None
    val pieces = mutableListOf<Piece>()
    for (index in 0..page.last) {
        if (cancelled()) return VisualTransformation.None
        val tokens = scan(lineForHighlight(index))
        if (index < page.first) continue
        val offset = start(index)
        for (token in tokens) pieces.add(
            Piece(offset + token.start, offset + token.end, token.token)
        )
    }
    if (pieces.isEmpty()) return VisualTransformation.None
    return VisualTransformation { input ->
        // A field can briefly request a transformation with a newer IME buffer.
        if (input.text != text) VisualTransformation.None.filter(input)
        else {
            val annotated = AnnotatedString.Builder(input)
            for (piece in pieces) annotated.addStyle(
                SpanStyle(color = colors.of(piece.token)),
                piece.start,
                piece.end,
            )
            TransformedText(annotated.toAnnotatedString(), OffsetMapping.Identity)
        }
    }
}
