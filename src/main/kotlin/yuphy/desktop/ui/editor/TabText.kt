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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.nio.file.Path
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
    val list = rememberLazyListState()
    var marked by remember { mutableStateOf<IntRange?>(null) }
    ShowPlace(tab, content, list) { marked = it }
    val range = marked
    val file = fileOf(tab)
    if (range != null && file != null)
        MarkedLines(range, { marked = null }) {
            w.draft.attach(listOf(file), range.first, range.last)
            marked = null
            app.focusComposer()
        }
    Box(Modifier.weight(1f).fillMaxWidth()) {
        CodeRows(content, list, marked) { marked = it }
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

/** Scrolls to the line the tab was asked to show, and in a comparison to the first difference. */
@Composable
private fun ShowPlace(
    tab: Tab,
    content: TabContent,
    list: LazyListState,
    mark: (IntRange) -> Unit,
) {
    val file = tab as? Tab.OpenFile
    val line = file?.line ?: 0
    LaunchedEffect(file?.jump, line) {
        if (line > 0) {
            mark(line..line)
            list.scrollToItem(maxOf(0, content.rows.indexOfFirst { it.after() == line } - 7))
        }
    }
    LaunchedEffect(tab) {
        val first =
            if (tab is Tab.Compare || tab is Tab.Versions)
                content.rows.indexOfFirst { it.kind() != ' ' }
            else -1
        if (first > 0) list.scrollToItem(maxOf(0, first - 4))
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
    mark: (IntRange) -> Unit,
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
                        CodeRow(
                            r,
                            content.pieces.getOrNull(i) ?: emptyList(),
                            digits,
                            marked != null && r.kind() != '-' && r.after() in marked,
                        ) {
                            val n = r.after()
                            val from = marked?.first
                            if (n > 0)
                                mark(
                                    if (keys.isShiftPressed && from != null)
                                        minOf(from, n)..maxOf(from, n)
                                    else n..n
                                )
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
    marked: Boolean,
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
                if (r.kind() == '-' || r.after() == 0) "" else r.after().toString(),
                Modifier.width((digits * 8 + 20).dp).clickable(null, null) { press() },
                mono(p.comment).copy(textAlign = TextAlign.End),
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
