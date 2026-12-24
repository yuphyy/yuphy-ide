// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.side

import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import java.nio.file.Path
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.application.editor.TreeEntry
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.tr
import yuphy.desktop.ui.kit.IconButton
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.PanelHead
import yuphy.desktop.ui.kit.Scroller
import yuphy.desktop.ui.kit.press
import yuphy.desktop.ui.kit.round
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.Icons
import yuphy.desktop.ui.theme.c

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
    PanelHead(tr("Project", "Проект")) {
        IconButton(Icons.refresh, tr("Refresh", "Обновить"), size = 28) {
            w.filesChanged()
            w.scope.changed()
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
    val list = rememberLazyListState()
    Box(Modifier.weight(1f)) {
        LazyColumn(
            Modifier.fillMaxSize(),
            list,
            PaddingValues(start = 6.dp, end = 6.dp, bottom = 8.dp),
        ) {
            items(rows.size, { rows[it].path.toString() }) { i ->
                val n = rows[i]
                FileRow(app, w, n, n.path in open, n.path in touched, n.path == shown) {
                    if (!n.folder) w.editor.open(n.path)
                    else if (n.path in open) open.remove(n.path) else read(n.path)
                }
            }
        }
        Scroller(list)
    }
}

@Composable
private fun FileRow(
    app: App,
    w: Workspace,
    n: TreeNode,
    open: Boolean,
    touched: Boolean,
    shown: Boolean,
    onClick: () -> Unit,
) {
    val p = c
    val source = remember { MutableInteractionSource() }
    val over by source.collectIsHoveredAsState()
    Row(
        Modifier.fillMaxWidth()
            .height(26.dp)
            .then(if (n.folder) Modifier else Modifier.projectFileSource(app, w, n.path))
            .hoverable(source)
            .press(
                round(6),
                if (shown) p.soft else Color.Transparent,
                if (shown) p.soft else p.raise,
                onClick = onClick,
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
