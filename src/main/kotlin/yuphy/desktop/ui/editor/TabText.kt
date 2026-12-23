package yuphy.desktop.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.nio.file.Path
import yuphy.desktop.application.editor.ReviewLines
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.application.editor.TabContent
import yuphy.desktop.application.git.GitFlow
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.text
import yuphy.desktop.common.tr
import yuphy.desktop.domain.text.Piece
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.IconButton
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.Note
import yuphy.desktop.ui.kit.Scroller
import yuphy.desktop.ui.kit.press
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.text.colored
import yuphy.desktop.ui.theme.Icons
import yuphy.desktop.ui.theme.c
import yuphy.desktop.ui.theme.mono
import yuphy.engine.file.Diff

/**
 * The lines of a file or of a comparison. Lines chosen with the mouse on their numbers can go into
 * the chat.
 */
@Composable
internal fun ColumnScope.TabText(app: App, w: Workspace, tab: Tab) {
    app.live()
    val content = w.editor.content(tab)
    if (content == null) {
        Note(tr("Reading…", "Читаю…"), Modifier.padding(14.dp))
        return
    }
    content.note?.let { Note(it, Modifier.padding(14.dp)) }
    if (content.rows.isEmpty()) return
    val blocks = content.blocks
    val cursor = remember(tab, content.text) { if (blocks.isEmpty()) null else DiffCursor(blocks) }
    val list = key(cursor) { rememberLazyListState(cursor?.start ?: 0) }
    var marked by remember(tab, content.text) { mutableStateOf<IntRange?>(null) }
    var anchor by remember(tab, content.text) { mutableStateOf<Int?>(null) }
    fun mark(index: Int, extend: Boolean) {
        val start = if (extend && marked != null) anchor ?: index else index
        anchor = start
        marked = minOf(start, index)..maxOf(start, index)
        cursor?.select(blocks.indexOfFirst { index in it.rows })
    }
    if (tab is Tab.OpenFile) ShowPlace(tab, content, list) { mark(it, false) }
    if (cursor != null) DiffNavigation(cursor, list)
    val lines = remember(content, marked) { marked?.let { ReviewLines.selected(content.rows, it) } }
    val file = fileOf(tab)
    val owner = if (tab is Tab.Compare) w.changes.reviewChat(tab) else null
    if (lines != null && file != null) {
        val range = lines.after
        fun attach() {
            if (range == null) return
            w.draft.attach(listOf(file), range.first, range.last)
            marked = null
            app.focusComposer()
        }
        if (owner != null && tab is Tab.Compare)
            ReviewBar(lines, owner.title, { marked = null }, ::attach) { comment ->
                if (w.draftReview(tab, lines, comment)) {
                    marked = null
                    app.focusComposer()
                }
            }
        else if (range != null) MarkedLines(range, { marked = null }, ::attach)
    }
    Box(Modifier.weight(1f).fillMaxWidth()) {
        CodeRows(
            content,
            list,
            marked,
            cursor?.let { blocks[it.active].rows },
            owner != null,
            ::mark,
        )
        Scroller(list)
    }
}

/** A file of another computer cannot be attached. */
private fun fileOf(tab: Tab): Path? =
    when (tab) {
        is Tab.OpenFile -> tab.file
        is Tab.Compare -> tab.file
        is Tab.Versions,
        is Tab.GitFlow -> null
    }

@Composable
private fun ShowPlace(
    file: Tab.OpenFile,
    content: TabContent,
    list: LazyListState,
    mark: (Int) -> Unit,
) {
    val line = file.line
    LaunchedEffect(file.jump, line, content.text) {
        if (line > 0) {
            val index = content.rows.indexOfFirst { it.after() == line }
            if (index >= 0) mark(index)
            list.scrollToItem(maxOf(0, index - 7))
        }
    }
}

@Composable
private fun MarkedLines(range: IntRange, cancel: () -> Unit, attach: () -> Unit) =
    Row(
        Modifier.fillMaxWidth()
            .background(c.raise)
            .padding(start = 14.dp, end = 6.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Note(
            if (range.first == range.last)
                tr(
                    "Line ${range.first}. Shift+click selects up to another one.",
                    "Строка ${range.first}. Shift+щелчок выделит до другой.",
                )
            else tr("Lines ${range.first}–${range.last}", "Строки ${range.first}–${range.last}"),
            Modifier.weight(1f),
        )
        Action(tr("Add to the chat", "Добавить в чат"), Look.SOFT, small = true, onClick = attach)
        IconButton(Icons.close, tr("Cancel", "Отменить"), size = 24, glyph = 10, onClick = cancel)
    }

/** All the rows have one width, so that they scroll sideways together. */
@Composable
private fun CodeRows(
    content: TabContent,
    list: LazyListState,
    marked: IntRange?,
    activeRows: IntRange?,
    review: Boolean,
    mark: (Int, Boolean) -> Unit,
) {
    val sideways = rememberScrollState()
    val measure = rememberTextMeasurer()
    val style = mono(c.ink)
    val density = LocalDensity.current
    val letter =
        remember(style, density) {
            with(density) { (measure.measure("0".repeat(100), style).size.width / 100f).toDp() }
        }
    val longest = remember(content) { content.rows.maxOf { r -> minOf(5000, r.text().length) } }
    val digits =
        remember(content) {
            content.rows.maxOf { maxOf(it.before(), it.after()) }.toString().length.coerceAtLeast(3)
        }
    val keys = LocalWindowInfo.current.keyboardModifiers
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val width = maxOf(maxWidth, letter * (digits + 6 + longest) + 24.dp)
        SelectionContainer {
            Box(Modifier.fillMaxSize().horizontalScroll(sideways)) {
                LazyColumn(
                    Modifier.width(width).fillMaxHeight(),
                    list,
                    PaddingValues(vertical = 8.dp),
                ) {
                    items(content.rows.size) { i ->
                        val r = content.rows[i]
                        val number = if (review && r.kind() == '-') r.before() else r.after()
                        CodeRow(
                            r,
                            content.pieces.getOrNull(i) ?: emptyList(),
                            digits,
                            number,
                            marked != null && i in marked && (review || r.kind() != '-'),
                            activeRows != null && i in activeRows,
                        ) {
                            mark(i, keys.isShiftPressed)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CodeRow(
    r: Diff.Row,
    pieces: List<Piece>,
    digits: Int,
    number: Int,
    marked: Boolean,
    active: Boolean,
    onNumber: () -> Unit,
) {
    val p = c
    val press by rememberUpdatedState(onNumber)
    val text = remember(r, pieces, p) { colored(r.text(), pieces, p) }
    Row(
        Modifier.fillMaxWidth()
            .background(
                if (marked) p.soft
                else if (r.kind() == '+') p.add
                else if (r.kind() == '-') p.del else Color.Transparent
            )
    ) {
        DisableSelection {
            BasicText(
                if (number == 0) "" else number.toString(),
                Modifier.width((digits * 8 + 20).dp)
                    .background(if (marked) p.accent else Color.Transparent)
                    .drawBehind {
                        if (active) drawRect(p.accent, size = Size(3.dp.toPx(), size.height))
                    }
                    .clickable(null, null, enabled = number > 0) { press() }
                    .padding(end = 5.dp),
                mono(if (marked) p.on else if (r.kind() == '-') p.bad else p.comment)
                    .copy(textAlign = TextAlign.End),
            )
            BasicText(
                if (r.kind() == '+') "+" else if (r.kind() == '-') "−" else " ",
                Modifier.width(26.dp),
                mono(if (r.kind() == '+') p.ok else p.bad).copy(textAlign = TextAlign.Center),
            )
        }
        // an empty line must stay as high as the others
        BasicText(
            if (text.isEmpty()) androidx.compose.ui.text.AnnotatedString(" ") else text,
            style = mono(p.ink),
            softWrap = false,
        )
    }
}
