// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.editor

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.rememberSelectionState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import java.awt.datatransfer.StringSelection
import java.nio.file.Path
import kotlinx.coroutines.launch
import yuphy.desktop.application.editor.ReviewLines
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.application.editor.TabContent
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.MAC
import yuphy.desktop.common.tr
import yuphy.desktop.domain.text.Piece
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.IconButton
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.Note
import yuphy.desktop.ui.kit.Scroller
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
    val start = w.editor.findStart
    val selection = if (w.editor.findRequest > 0) key(start) { FileFind(app, w, content) } else null
    val blocks = content.blocks
    val cursor =
        remember(tab, content.text) {
            if (blocks.isEmpty()) null
            else DiffCursor(blocks, (tab as? Tab.Compare)?.selectedBlock ?: 0)
        }
    val openTab = tab as? Tab.OpenFile
    val list =
        key(tab, cursor) {
            rememberLazyListState(cursor?.start ?: openTab?.firstRow ?: 0, openTab?.rowOffset ?: 0)
        }
    if (openTab != null)
        LaunchedEffect(openTab, list) {
            snapshotFlow { list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset }
                .collect { (index, offset) ->
                    openTab.firstRow = index
                    openTab.rowOffset = offset
                }
        }
    var marked by remember(tab, content.text, start) { mutableStateOf<IntRange?>(null) }
    var anchor by remember(tab, content.text) { mutableStateOf<Int?>(null) }
    fun mark(index: Int, extend: Boolean) {
        val start = if (extend && marked != null) anchor ?: index else index
        anchor = start
        marked = minOf(start, index)..maxOf(start, index)
        cursor?.select(blocks.indexOfFirst { index in it.rows })
    }
    if (tab is Tab.OpenFile) ShowPlace(tab, content, list) { mark(it, false) }
    val owner = if (tab is Tab.Compare) w.changes.reviewChat(tab) else null
    if (owner != null && content.outdated)
        Note(
            tr(
                "File changed outside this review. Block actions are unavailable.",
                "Файл изменился после правки агента. Действия с блоками недоступны.",
            ),
            Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    if (cursor != null) {
        if (tab is Tab.Compare && tab.edited != null && owner != null && content.blocksAvailable)
            DiffNavigation(
                cursor,
                list,
                !w.answers.busy(owner) && !w.changes.changing(tab.edited),
            ) { index, accept ->
                w.changes.decideBlock(tab, content, index, accept)
            }
        else DiffNavigation(cursor, list)
    }
    val lines = remember(content, marked) { marked?.let { ReviewLines.selected(content.rows, it) } }
    val file = fileOf(tab)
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
            selection,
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
        is Tab.Pulls,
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
        if (line > 0 && file.handledJump != file.jump) {
            val index = content.rows.indexOfFirst { it.after() == line }
            if (index >= 0 && file.selectLine) mark(index)
            list.scrollToItem(maxOf(0, index - 7))
            file.handledJump = file.jump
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

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Modifier.viewerKeys(list: LazyListState, sideways: ScrollState, last: Int): Modifier {
    val keyboard = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    return this.focusRequester(keyboard)
        .onPointerEvent(PointerEventType.Press, pass = PointerEventPass.Initial) {
            keyboard.requestFocus()
        }
        .onPreviewKeyEvent { event ->
            if (
                event.type != KeyEventType.KeyDown ||
                    event.isAltPressed ||
                    event.isShiftPressed ||
                    !(event.isCtrlPressed || MAC && event.isMetaPressed)
            )
                return@onPreviewKeyEvent false
            val index =
                when (event.key) {
                    Key.MoveHome,
                    Key.NumPadMoveHome -> 0
                    Key.MoveEnd,
                    Key.NumPadMoveEnd -> last
                    else -> return@onPreviewKeyEvent false
                }
            scope.launch {
                list.scrollToItem(index)
                sideways.scrollTo(0)
            }
            true
        }
        .focusable()
}

/** All the rows have one width, so that they scroll sideways together. */
@Composable
private fun CodeRows(
    content: TabContent,
    list: LazyListState,
    selection: FindSelection?,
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
    val longest =
        remember(content) { content.rows.maxOf { r -> minOf(MAX_COLUMNS, r.text().length) } }
    val digits =
        remember(content) {
            content.rows.maxOf { maxOf(it.before(), it.after()) }.toString().length.coerceAtLeast(3)
        }
    val keys = LocalWindowInfo.current.keyboardModifiers
    BoxWithConstraints(Modifier.fillMaxSize().viewerKeys(list, sideways, content.rows.lastIndex)) {
        val gutter = (digits * 8 + 20).dp
        val margin = gutter + 26.dp
        val width = maxOf(maxWidth, margin + letter * longest + 24.dp)
        val viewport = maxWidth
        LaunchedEffect(selection, viewport) {
            val row = selection?.row
            if (row == null) {
                sideways.scrollTo(0)
                return@LaunchedEffect
            }
            list.revealMatch(row)
            val line = content.rows[row].text()
            val part = selection.window(line, row)
            val layout = measure.measure(line.substring(part), style, softWrap = false)
            val column = selection.matches.column(selection.index) - part.first
            val end = minOf(part.count(), column + selection.matches.length)
            val left = layout.getBoundingBox(column).left
            val right = layout.getBoundingBox(end - 1).right
            val available = with(density) { (viewport - margin - 12.dp).toPx().coerceAtLeast(1f) }
            if (left < sideways.value || right > sideways.value + available) {
                val context = (available - (right - left)).coerceIn(0f, available / 3)
                val target = if (right <= available) 0 else (left - context).toInt()
                sideways.scrollTo(target.coerceAtLeast(0))
            }
        }
        CodeSelection {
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
                            gutter,
                            sideways,
                            selection,
                            i,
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
    gutter: Dp,
    sideways: ScrollState,
    selection: FindSelection?,
    row: Int,
    number: Int,
    marked: Boolean,
    active: Boolean,
    onNumber: () -> Unit,
) {
    val p = c
    val press by rememberUpdatedState(onNumber)
    val code = remember(r, pieces, p) { colored(r.text(), pieces, p) }
    val text = remember(code, selection, row) { selection?.highlight(code, row, p) ?: code }
    Row(
        Modifier.fillMaxWidth()
            .background(
                if (marked) p.soft
                else if (r.kind() == '+') p.add
                else if (r.kind() == '-') p.del else Color.Transparent
            )
    ) {
        DisableSelection {
            // Counter the scroll in placement only. Keep numbers and diff signs clickable.
            Row(
                Modifier.zIndex(1f)
                    .offset { IntOffset(sideways.value, 0) }
                    .background(p.panel)
                    .background(
                        when {
                            marked -> p.soft
                            r.kind() == '+' -> p.add
                            r.kind() == '-' -> p.del
                            else -> Color.Transparent
                        }
                    )
            ) {
                BasicText(
                    if (number == 0) "" else number.toString(),
                    Modifier.width(gutter)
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
        }
        BasicText(if (text.isEmpty()) emptyRow else text, style = mono(p.ink), softWrap = false)
    }
}

// Compose omits trailing zero-length selections. Mark the layout spacer so that copying
// preserves a selected final newline and never strips a real space from the source.
private val emptyRow = buildAnnotatedString {
    append(" ")
    addStringAnnotation("empty-row", "", 0, 1)
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun CodeSelection(content: @Composable () -> Unit) {
    val selection = rememberSelectionState()
    val system = LocalClipboard.current
    val clipboard =
        remember(system, selection) {
            object : Clipboard by system {
                override suspend fun setClipEntry(clipEntry: ClipEntry?) {
                    val rows = selection.selectedTexts
                    if (clipEntry == null || emptyRow !in rows)
                        return system.setClipEntry(clipEntry)
                    val text = rows.joinToString("\n") { if (it == emptyRow) "" else it.text }
                    system.setClipEntry(ClipEntry(StringSelection(text)))
                }
            }
        }
    CompositionLocalProvider(LocalClipboard provides clipboard) {
        SelectionContainer(selection, content = content)
    }
}
