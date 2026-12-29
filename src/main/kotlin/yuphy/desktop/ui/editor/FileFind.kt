// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.editor

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import yuphy.desktop.application.editor.EditorTabs
import yuphy.desktop.application.editor.TabContent
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.tr
import yuphy.desktop.domain.text.FileMatches
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.Icons
import yuphy.desktop.ui.theme.Palette
import yuphy.desktop.ui.theme.c
import yuphy.engine.file.Diff

internal const val MAX_COLUMNS = 5000
private const val FIND_DELAY_MS = 75L

internal class FindSelection(val matches: FileMatches, val index: Int = 0) {
    val row = if (matches.size == 0) null else matches.row(index)

    fun move(step: Int) =
        if (row == null) this else FindSelection(matches, (index + step).mod(matches.size))

    /** Keep the editor's width limit even for a hit deep inside a minified line. */
    fun window(line: String, number: Int): IntRange {
        if (line.length <= MAX_COLUMNS) return line.indices
        if (number != row || matches.column(index) + matches.length <= MAX_COLUMNS)
            return 0 until MAX_COLUMNS
        val context = (MAX_COLUMNS - matches.length).coerceAtLeast(0) / 2
        val start = (matches.column(index) - context).coerceIn(0, line.length - MAX_COLUMNS)
        return start until start + MAX_COLUMNS
    }

    fun highlight(code: AnnotatedString, number: Int, colors: Palette): AnnotatedString {
        val part = window(code.text, number)
        val hits = matches.indices(number, part.first)
        if (hits.isEmpty()) return code
        val current = SpanStyle(color = colors.on, background = colors.accent)
        val other = SpanStyle(color = colors.ink, background = colors.soft)
        return buildAnnotatedString {
            append(code.subSequence(part.first, part.last + 1))
            for (hit in hits) {
                val column = matches.column(hit)
                if (column > part.last) break
                val from = column - part.first
                addStyle(
                    if (hit == index) current else other,
                    from,
                    minOf(from + matches.length, length),
                )
            }
        }
    }
}

internal fun LazyListState.revealMatch(row: Int) {
    val info = layoutInfo
    val item = info.visibleItemsInfo.firstOrNull { it.index == row }
    if (
        item != null &&
            item.offset >= info.viewportStartOffset &&
            item.offset + item.size <= info.viewportEndOffset
    )
        return
    val context = minOf(4, info.visibleItemsInfo.size / 4)
    // Highlighting changes the rows in this frame. Let the next layout place them together.
    requestScrollToItem(maxOf(0, row - context))
}

@Composable
internal fun FileFind(app: App, w: Workspace, content: TabContent): FindSelection? =
    FindInText(app, w, content.text, { r, col -> matchPosition(content.rows[r], col) }) {
        input,
        start ->
        val result = FileMatches(content.rows, input)
        val index =
            if (start != null && start.line in 1..content.rows.size)
                result.indices(start.line - 1).firstOrNull() ?: 0
            else 0
        FindSelection(result, index)
    }

internal fun matchPosition(row: Diff.Row, offset: Int): String {
    val line = if (row.kind() == '-') "-" + row.before() else row.after().toString()
    return line + ":" + (offset + 1)
}

@Composable
internal fun FindInText(
    app: App,
    w: Workspace,
    text: String?,
    position: (Int, Int) -> String,
    search: (String, EditorTabs.FindStart?) -> FindSelection,
): FindSelection? {
    app.live()
    val keyboard = remember { FocusRequester() }
    val start = w.editor.findStart
    var query by remember { mutableStateOf(start?.query.orEmpty()) }
    // Each request owns its result. A late answer cannot replace a newer query or another file.
    var selection by remember(text, query) { mutableStateOf<FindSelection?>(null) }
    LaunchedEffect(w.editor.findRequest) {
        if (w.editor.findRequest == 1) app.workFocus.saveFocusedChild()
        keyboard.requestFocus()
    }
    LaunchedEffect(text, query) {
        val input = query
        if (input.isEmpty()) return@LaunchedEffect
        delay(FIND_DELAY_MS)
        w.scope.background {
            val result = search(input, start?.takeIf { it.query == input })
            w.scope.ui { selection = result }
        }
    }
    FindBar(
        keyboard,
        query,
        { query = it },
        selection,
        position,
        { selection = selection?.move(it) },
        { app.closeFind(w.editor) },
    )
    return selection
}

@Composable
private fun FindBar(
    keyboard: FocusRequester,
    query: String,
    change: (String) -> Unit,
    selection: FindSelection?,
    position: (Int, Int) -> String,
    move: (Int) -> Unit,
    close: () -> Unit,
) {
    val found = selection?.row != null
    val arrow = Modifier.alpha(if (found) 1f else 0.38f)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Field(
            query,
            change,
            Modifier.weight(1f).focusRequester(keyboard).onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Enter,
                    Key.NumPadEnter -> move(if (event.isShiftPressed) -1 else 1)
                    Key.DirectionUp -> move(-1)
                    Key.DirectionDown -> move(1)
                    else -> return@onPreviewKeyEvent false
                }
                true
            },
            tr("Find in file", "Найти в файле"),
        )
        if (query.isNotEmpty()) {
            Note(
                when {
                    selection == null -> "…"
                    !found -> tr("No matches", "Не найдено")
                    else -> "${selection.index + 1} / ${selection.matches.size}"
                },
                Modifier.padding(horizontal = 8.dp),
                color = if (selection != null && !found) c.bad else c.accent,
            )
        }
        val row = selection?.row
        if (row != null && selection.matches.column(selection.index) >= 0) {
            Note(
                position(row, selection.matches.column(selection.index)),
                Modifier.padding(end = 5.dp),
            )
        }
        IconButton(
            Icons.up,
            tr("Previous match (Shift+Enter)", "Назад (Shift+Enter)"),
            arrow,
            size = 26,
            enabled = found,
        ) {
            move(-1)
        }
        IconButton(
            Icons.down,
            tr("Next match (Enter)", "Далее (Enter)"),
            arrow,
            size = 26,
            enabled = found,
        ) {
            move(1)
        }
        IconButton(
            Icons.close,
            tr("Close search (Esc)", "Закрыть поиск (Esc)"),
            size = 26,
            glyph = 10,
            onClick = close,
        )
    }
    Divider()
}
