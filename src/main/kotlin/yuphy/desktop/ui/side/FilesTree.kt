// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.side

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import java.nio.file.Path
import yuphy.desktop.application.editor.ProjectEntry
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.application.editor.TreeEntry
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.tr
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.Icons
import yuphy.desktop.ui.theme.c
import yuphy.desktop.ui.theme.sans

// ------------------------------------------------------------------- files --

private class TreeNode(val path: Path, val depth: Int, val folder: Boolean)

private fun flatten(
    open: Map<Path, List<TreeEntry>>,
    dir: Path,
    depth: Int = 0,
    to: MutableList<TreeNode> = ArrayList(),
): List<TreeNode> {
    for (e in open[dir] ?: return to) {
        to.add(TreeNode(e.path, depth, e.folder))
        if (e.folder) flatten(open, e.path, depth + 1, to)
    }
    return to
}

@Composable
internal fun ColumnScope.FilesTree(app: App, w: Workspace) {
    app.live()
    val open = remember(w) { mutableStateMapOf<Path, List<TreeEntry>>() }
    fun read(dir: Path) = w.files.children(dir) { open[dir] = it }
    LaunchedEffect(w, w.files.treeVersion) {
        read(w.base)
        for (d in open.keys.toList()) if (d != w.base) read(d)
    }
    var entry by remember(w) { mutableStateOf<ProjectEntry?>(null) }
    LaunchedEffect(app.createEntry, w) {
        app.createEntry
            ?.takeIf { it.parent == w.base }
            ?.let {
                entry = it
                app.createEntry = null
            }
    }
    var menu by remember(w) { mutableStateOf(false) }
    fun request(next: ProjectEntry) {
        entry = next
    }
    PanelHead(tr("Project", "Проект")) {
        Box {
            Action(tr("Create", "Создать"), Look.SOFT, small = true) { menu = true }
            Menu(menu, { menu = false }, creation(w.base, ::request))
        }
        IconButton(Icons.refresh, tr("Refresh", "Обновить"), size = 28) {
            w.filesChanged()
            w.scope.changed()
        }
    }
    val operation = entry
    if (operation != null && operation.original == null)
        key(operation) {
            NameField(w, operation, { entry = null }) { path ->
                if (operation === entry) entry = null
                read(operation.parent)
                if (operation.folder) read(path)
            }
        }
    else if (open[w.base]?.isEmpty() == true) {
        Column(
            Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Note(tr("Start with a file or folder.", "Начните с файла или папки."))
            for ((index, item) in creation(w.base, ::request).withIndex()) {
                Action(
                    item.title,
                    if (index == 0 && w.editor.tabs.isNotEmpty()) Look.MAIN else Look.SOFT,
                    Modifier.fillMaxWidth(),
                    onClick = item.pick,
                )
            }
        }
    }
    val rows by remember(w) { derivedStateOf { flatten(open, w.base) } }
    val git = w.commits.tree
    val touched =
        remember(git) {
            git?.changes?.mapTo(HashSet()) { git.root.resolve(it.path).normalize() }
                ?: emptySet<Path>()
        }
    val shown = (w.editor.current as? Tab.OpenFile)?.file
    var refocus by remember(w) { mutableStateOf<Path?>(null) }
    val list = rememberLazyListState()
    Box(Modifier.weight(1f)) {
        LazyColumn(
            Modifier.fillMaxSize(),
            list,
            PaddingValues(start = 6.dp, end = 6.dp, bottom = 8.dp),
        ) {
            items(rows.size, { rows[it].path.toString() }) { i ->
                val n = rows[i]
                val focus = remember { FocusRequester() }
                if (operation != null && operation.original == n.path) {
                    NameField(
                        w,
                        operation,
                        {
                            entry = null
                            refocus = n.path
                        },
                    ) { path ->
                        entry = null
                        if (n.folder) {
                            open.keys.filter { it.startsWith(n.path) }.forEach { open.remove(it) }
                            read(path)
                        }
                        read(operation.parent)
                    }
                } else {
                    LaunchedEffect(refocus) {
                        if (refocus == n.path) {
                            focus.requestFocus()
                            refocus = null
                        }
                    }
                    FileRow(
                        app,
                        w,
                        n,
                        focus,
                        n.path in open,
                        n.path in touched,
                        n.path == shown,
                        ::request,
                    ) {
                        if (!n.folder) {
                            w.editor.fromTree(n.path)
                        } else if (n.path in open) open.remove(n.path) else read(n.path)
                    }
                }
            }
        }
        Scroller(list)
    }
}

@Composable
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
private fun FileRow(
    app: App,
    w: Workspace,
    n: TreeNode,
    focus: FocusRequester,
    open: Boolean,
    touched: Boolean,
    shown: Boolean,
    request: (ProjectEntry) -> Unit,
    onClick: () -> Unit,
) {
    val p = c
    val source = remember { MutableInteractionSource() }
    val over by source.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    fun rename() = request(ProjectEntry(n.path.parent, n.folder, n.path))
    Row(
        Modifier.fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .then(if (focused) Modifier.border(2.dp, p.accent, round(6)) else Modifier)
            .focusRequester(focus)
            .onPreviewKeyEvent {
                if (it.key == Key.F2 && it.type == KeyEventType.KeyDown) {
                    rename()
                    true
                } else false
            }
            .pointerInput(n.path) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (
                            event.type == PointerEventType.Release &&
                                event.button == PointerButton.Secondary
                        )
                            menu = true
                    }
                }
            }
            .height(26.dp)
            .then(if (n.folder) Modifier else Modifier.projectFileSource(app, w, n.path))
            .hoverable(source)
            .press(
                round(6),
                if (shown) p.soft else Color.Transparent,
                if (shown) p.soft else p.raise,
                onClick = {
                    focus.requestFocus()
                    onClick()
                },
            )
            .padding(start = (6 + n.depth * 14).dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(16.dp)) {
            if (n.folder) (if (open) Icons.down else Icons.right).Draw(p.mute, 10.dp)
        }
        Label(
            n.path.fileName.toString(),
            Modifier.weight(1f),
            color = if (touched) p.accent else p.ink,
            lines = 1,
        )
        if (over || menu)
            Box {
                IconButton(Icons.more, tr("Actions", "Действия"), size = 22, glyph = 14) {
                    menu = true
                }
                Menu(
                    menu,
                    { menu = false },
                    creation(if (n.folder) n.path else n.path.parent, request) +
                        Choice(tr("Rename", "Переименовать"), "F2") { rename() },
                    toRight = true,
                )
            }
        if (over)
            IconButton(
                Icons.attach,
                tr("Add to the chat", "Добавить в чат"),
                size = 22,
                glyph = 12,
            ) {
                w.draft.attach(listOf(n.path))
            }
    }
}

private fun creation(dir: Path, request: (ProjectEntry) -> Unit) =
    listOf(
        Choice(tr("New file", "Новый файл")) { request(ProjectEntry(dir, false)) },
        Choice(tr("New folder", "Новая папка")) { request(ProjectEntry(dir, true)) },
    )

@Composable
private fun NameField(w: Workspace, entry: ProjectEntry, cancel: () -> Unit, done: (Path) -> Unit) {
    val focus = remember { FocusRequester() }
    val original = entry.original?.fileName?.toString().orEmpty()
    val end = original.lastIndexOf('.').takeIf { !entry.folder && it > 0 } ?: original.length
    var value by remember(entry) { mutableStateOf(TextFieldValue(original, TextRange(0, end))) }
    val name = value.text
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val rename = entry.original != null
    fun submit() {
        if (saving || name.isBlank()) return
        saving = true
        w.editor.changeEntry(
            entry,
            name,
            {
                saving = false
                error = it
            },
            done,
        )
    }
    Column(
        Modifier.fillMaxWidth().padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val title =
            if (rename) tr("Rename", "Переименовать")
            else if (entry.folder) tr("New folder", "Новая папка") else tr("New file", "Новый файл")
        Label(title, lines = 1)
        Note(w.files.relative(entry.parent).ifEmpty { w.displayName })
        BasicTextField(
            value,
            {
                if (!saving) {
                    value = it
                    error = null
                }
            },
            Modifier.fillMaxWidth()
                .focusRequester(focus)
                .onPreviewKeyEvent {
                    if (it.type != KeyEventType.KeyDown || saving) false
                    else
                        when (it.key) {
                            Key.Enter,
                            Key.NumPadEnter -> {
                                submit()
                                true
                            }
                            Key.Escape -> {
                                cancel()
                                true
                            }
                            else -> false
                        }
                }
                .background(c.raise, round(8))
                .border(1.dp, c.accent, round(8))
                .padding(8.dp),
            singleLine = true,
            textStyle = sans(c.ink),
            cursorBrush = SolidColor(c.accent),
        )
        if (end < original.length)
            Note(tr("Extension", "Расширение") + " · " + original.substring(end))
        error?.let { Note(it, color = c.bad) }
        WrapRow {
            Action(
                if (rename) tr("Rename", "Переименовать") else tr("Create", "Создать"),
                Look.MAIN,
                small = true,
                enabled = !saving && name.isNotBlank(),
            ) {
                submit()
            }
            Action(
                tr("Cancel", "Отмена"),
                Look.QUIET,
                small = true,
                enabled = !saving,
                onClick = cancel,
            )
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
}
