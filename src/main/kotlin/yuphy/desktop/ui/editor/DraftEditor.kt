// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.editor

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import yuphy.desktop.application.editor.FileDraft
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.MAC
import yuphy.desktop.common.tr
import yuphy.desktop.domain.text.FileMatches
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.c
import yuphy.desktop.ui.theme.mono
import yuphy.engine.file.Diff

@Composable
internal fun EditButtons(app: App, w: Workspace, tab: Tab.OpenFile) {
    app.live()
    val draft = tab.draft
    if (draft == null) {
        Action(tr("Edit", "Изменить"), Look.SOFT, small = true) { w.editor.edit(tab) }
        return
    }
    Action(tr("Switch to view", "К просмотру"), Look.QUIET, small = true, enabled = !draft.saving) {
        app.closing.view(w, tab)
    }
    Tip(if (MAC) "⌘S" else "Ctrl+S") {
        Action(
            tr("Save", "Сохранить"),
            Look.MAIN,
            small = true,
            enabled = draft.dirty && !draft.saving && !tab.missing,
        ) {
            w.editor.save(tab)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ColumnScope.DraftEditor(app: App, w: Workspace, tab: Tab.OpenFile, draft: FileDraft) {
    app.live()
    var target by remember(draft) { mutableStateOf<Int?>(null) }
    val keyboard = remember { FocusRequester() }
    val start = w.editor.findStart
    val source = draft.source
    var value by
        remember(draft, source) {
            mutableStateOf(
                TextFieldValue(draft.text, TextRange(draft.caret.coerceIn(0, draft.text.length)))
            )
        }
    var jumped by remember(draft, source) { mutableStateOf(false) }
    fun update(next: TextFieldValue) {
        if (draft.saving) return
        target = null
        jumped = false
        if (value.text != next.text) {
            // A delayed search must not select another match while the user is typing.
            w.editor.closeFind()
            draft.change(next.text)
            w.scope.changed()
        }
        draft.caret = next.selection.end
        tab.caret = draft.caret
        value = next
    }
    val text = value.text
    val lines = remember(text) { DraftLines(text) }
    val selection =
        if (w.editor.findRequest > 0)
            key(start) {
                FindInText(app, w, text, { _, offset -> lines.position(offset) }) { input, place ->
                    val matches = FileMatches(listOf(Diff.Row(' ', 1, 1, text)), input)
                    val from = place?.let { lineStart(text, it.line) } ?: 0
                    FindSelection(matches, matches.indices(0, from).firstOrNull() ?: 0)
                }
            }
        else null
    LaunchedEffect(
        draft,
        tab.jump,
        w.editor.focusEvent,
        w.editor.findRequest,
        app.closing.pending,
    ) {
        if (!w.editor.treeFocus && w.editor.findRequest == 0 && app.closing.pending == null)
            keyboard.requestFocus()
    }
    draft.problem?.let { Note(it, Modifier.padding(8.dp), c.bad) }
    draft.conflict?.let { ConflictNotice(app, w, tab, it.text != null) }
    Box(Modifier.weight(1f).fillMaxWidth()) {
        val scroll = rememberScrollState(tab.editScroll)
        LaunchedEffect(tab, scroll) {
            snapshotFlow { scroll.value }.collect { tab.editScroll = it }
        }
        val navigation = rememberCoroutineScope()
        var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
        LaunchedEffect(tab.jump, layout, scroll.viewportSize) {
            val measured = layout ?: return@LaunchedEffect
            if (
                tab.handledJump == tab.jump ||
                    tab.line <= 0 ||
                    !tab.selectLine ||
                    draft.saving ||
                    scroll.viewportSize == 0 ||
                    measured.layoutInput.text.text != text
            )
                return@LaunchedEffect
            val offset = lineStart(text, tab.line)
            update(value.copy(selection = TextRange(offset)))
            target = offset
            jumped = true
            scroll.scrollTo(
                (measured.getCursorRect(offset).top.toInt() - scroll.viewportSize / 3)
                    .coerceAtLeast(0)
            )
            tab.handledJump = tab.jump
        }
        val tint = c.accent.copy(alpha = 0.13f)
        LaunchedEffect(selection, layout) {
            if (selection?.row == null) return@LaunchedEffect
            val current =
                layout?.takeIf { it.layoutInput.text.text == text } ?: return@LaunchedEffect
            val column = selection.matches.column(selection.index)
            val range = TextRange(column, column + selection.matches.length)
            if (range != value.selection) update(value.copy(selection = range))
            val top = current.getCursorRect(column).top.toInt()
            scroll.scrollTo((top - scroll.viewportSize / 3).coerceAtLeast(0))
        }
        val visible by
            remember(lines, scroll) {
                derivedStateOf { lines.visible(layout, scroll.value, scroll.viewportSize) }
            }
        val reveal = if (jumped) KeepDraftPosition else LocalBringIntoViewSpec.current
        CompositionLocalProvider(LocalBringIntoViewSpec provides reveal) {
            Row(Modifier.fillMaxSize().padding(vertical = 8.dp)) {
                LineNumbers(lines, layout, scroll, visible)
                BasicTextField(
                    value,
                    ::update,
                    Modifier.weight(1f)
                        .fillMaxHeight()
                        .padding(end = 12.dp)
                        .verticalScroll(scroll)
                        .drawBehind {
                            val pos = target ?: return@drawBehind
                            val measured = layout ?: return@drawBehind
                            if (pos <= measured.layoutInput.text.length) {
                                val rect = measured.getCursorRect(pos)
                                drawRect(tint, Offset(0f, rect.top), Size(size.width, rect.height))
                            }
                        }
                        .focusRequester(keyboard)
                        .onFocusChanged { if (it.isFocused) w.editor.treeFocus = false }
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown || draft.saving)
                                return@onPreviewKeyEvent false
                            event.editDraft(value, ::update) { end ->
                                jumped = true
                                navigation.launch {
                                    scroll.scrollTo(if (end) scroll.maxValue else 0)
                                }
                            }
                        },
                    readOnly = draft.saving,
                    visualTransformation =
                        draftColors(w.scope, lines, tab.title.substringAfterLast('.'), visible),
                    textStyle = mono(c.ink),
                    cursorBrush = SolidColor(c.accent),
                    onTextLayout = { layout = it },
                )
            }
        }
        Scroller(scroll)
    }
    Divider()
    DraftStatus(app, w, tab, draft)
}

// Recoloring a page can make Compose reveal the selection anchor, undoing the jump.
// Leave scrolling to the shortcut and the user until the next edit or caret move.
private object KeepDraftPosition : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = 0f
}

private fun KeyEvent.editDraft(
    value: TextFieldValue,
    update: (TextFieldValue) -> Unit,
    scrollToEdge: (end: Boolean) -> Unit,
): Boolean {
    val range = value.selection
    if (key == Key.Tab && !isShiftPressed && !isCtrlPressed && !isMetaPressed) {
        update(
            TextFieldValue(
                value.text.replaceRange(range.min, range.max, "\t"),
                TextRange(range.min + 1),
            )
        )
        return true
    }
    val shortcut = if (isMetaPressed) MAC && !isCtrlPressed else isCtrlPressed
    if (!shortcut || isAltPressed || value.composition != null) return false
    val end =
        when (key) {
            Key.MoveHome,
            Key.NumPadMoveHome -> false
            Key.MoveEnd,
            Key.NumPadMoveEnd -> true
            else -> return false
        }
    val target = if (end) value.text.length else 0
    val anchor = if (isShiftPressed) range.start else target
    update(value.copy(selection = TextRange(anchor, target)))
    // A repeated jump after manual scrolling need not change the selection.
    scrollToEdge(end)
    return true
}

private fun lineStart(text: String, line: Int): Int {
    var offset = 0
    repeat(line - 1) {
        val end = text.indexOf('\n', offset)
        if (end < 0) return text.length
        offset = end + 1
    }
    return offset
}

@Composable
private fun DraftStatus(app: App, w: Workspace, tab: Tab.OpenFile, draft: FileDraft) {
    app.live()
    val source = draft.source
    val format = source.format
    Row(
        Modifier.fillMaxWidth().heightIn(min = 34.dp).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Note(
            when {
                draft.saving -> tr("Saving…", "Сохраняем…")
                draft.problem != null || draft.conflict != null ->
                    tr("Save failed", "Не удалось сохранить")
                tab.missing -> tr("Missing", "Файл не найден")
                draft.dirty -> tr("Unsaved changes", "Есть изменения")
                else -> tr("Saved", "Сохранено")
            },
            color = if (draft.dirty) c.warn else c.mute,
        )
        Spacer(Modifier.weight(1f))
        if (source.previous != null && !draft.dirty && !draft.saving)
            Action(tr("Undo save", "Откатить"), Look.SOFT, small = true) {
                w.editor.save(tab, undo = true)
            }
        Note(
            (if (format.bom()) "UTF-8 BOM" else "UTF-8") +
                " · " +
                if (format.crlf()) "CRLF" else "LF",
            Modifier.padding(start = 10.dp),
        )
    }
}

@Composable
private fun ConflictNotice(app: App, w: Workspace, tab: Tab.OpenFile, comparable: Boolean) {
    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Note(
            if (comparable)
                tr(
                    "The file changed on disk. Your draft is still here.",
                    "Файл изменился на диске. Ваш черновик сохранён в окне.",
                )
            else
                tr(
                    "The file can no longer be edited. Copy your draft before closing.",
                    "Файл больше нельзя изменить. Скопируйте черновик перед закрытием.",
                ),
            color = c.warn,
        )
        Row {
            if (comparable)
                Action(tr("Compare", "Сравнить"), Look.SOFT, small = true) {
                    w.editor.compareDraft(tab)
                }
            Action(tr("Reload from disk", "Перечитать с диска"), Look.QUIET, small = true) {
                app.closing.view(w, tab)
            }
        }
    }
}

@Composable
internal fun DraftComparison(w: Workspace, file: Tab.OpenFile) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Note(tr("On disk → Draft", "На диске → Черновик"), Modifier.weight(1f))
        if (file in w.editor.tabs)
            Action(tr("Back to file", "К файлу"), Look.SOFT, small = true) {
                w.editor.activate(file)
            }
    }
    Divider()
}
