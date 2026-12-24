// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.git

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.application.git.GitFlow
import yuphy.desktop.application.git.WorkFiles
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.tr
import yuphy.desktop.domain.git.Change
import yuphy.desktop.domain.git.GraphRow
import yuphy.desktop.domain.git.GraphSegment
import yuphy.desktop.domain.git.RefLabel
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.system.SystemClipboard
import yuphy.desktop.ui.theme.Icons
import yuphy.desktop.ui.theme.c

private const val SHOWN_FILES = 14

@Composable
internal fun HistoryDetails(
    app: App,
    w: Workspace,
    row: GraphRow,
    columns: HistoryColumns,
    log: HistoryState,
    shared: Set<String>,
    work: WorkFiles?,
) {
    app.live()
    val p = c
    val details = log.details?.takeIf { it.hash == row.commit.hash }
    Row(
        Modifier.fillMaxWidth().background(p.soft.copy(alpha = 0.38f)).drawBehind {
            if (!columns.filtered)
                clipRect(right = columns.graph.toPx()) {
                    for (line in row.segments) if (line.way != GraphSegment.Way.TOP) {
                        val x = 12.dp.toPx() + columns.spacing.toPx() * line.to
                        drawLine(
                            p.branches[line.role],
                            Offset(x, 0f),
                            Offset(x, size.height),
                            2.25.dp.toPx(),
                        )
                    }
                }
        }
    ) {
        Spacer(Modifier.width(columns.graph))
        Column(
            Modifier.weight(1f)
                .enterPanel(row.commit.hash)
                .padding(end = 14.dp, top = 10.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SelectionContainer { Label(details?.message(row.commit.subject) ?: row.commit.subject) }
            SelectionContainer {
                Note(
                    "${row.commit.author} · ${day(row.commit.time*1000,true)} · ${row.commit.hash.take(8)}"
                )
            }
            val refs = visibleRefs(row)
            if (refs.isNotEmpty())
                WrapRow {
                    for (mark in refs) RefBadge(row, mark) {
                        log.jump(w.gitFlow, mark.reference(), mark.name, ancestry = true)
                    }
                }
            Relatives(w.gitFlow, log, row)
            if (details != null) {
                if (shared.isNotEmpty()) SharedPaths(w, shared, work)
                ChangedFiles(w, details, shared)
            } else {
                val problem = log.error
                if (problem != null) Label(problem, color = p.bad)
                else Note(tr("Reading the commit…", "Читаю коммит…"))
            }
            WrapRow {
                if (
                    columns.filtered ||
                        log.page != null &&
                            w.gitFlow.state?.rows?.any { it.commit.hash == row.commit.hash } == true
                ) {
                    Action(tr("Show in graph", "Показать на графе"), Look.SOFT, small = true) {
                        log.jump(w.gitFlow, row.commit.hash, row.commit.hash.take(8))
                    }
                }
                if (details != null && details.files.isNotEmpty())
                    Tip(
                        tr(
                            "Find other commits that touched these files",
                            "Найти другие коммиты с этими файлами",
                        )
                    ) {
                        Action(tr("Same files", "Те же файлы"), Look.SOFT, small = true) {
                            log.showMatches(true, details)
                        }
                    }
                CopyButton(tr("Copy hash", "Скопировать хеш")) {
                    SystemClipboard.copy(row.commit.hash)
                }
                val list = w.branches.list.orEmpty()
                for (mark in
                    row.marks
                        .filter {
                            it.type == RefLabel.Type.LOCAL || it.type == RefLabel.Type.SERVER
                        }
                        .distinctBy {
                            if (it.type == RefLabel.Type.SERVER) it.name.substringAfter('/')
                            else it.name
                        }
                        .take(3)) {
                    val branch =
                        list.firstOrNull {
                            it.name == mark.name &&
                                (it.server.isNotEmpty() == (mark.type == RefLabel.Type.SERVER))
                        }
                    if (
                        branch != null &&
                            !branch.current &&
                            (branch.server.isEmpty() ||
                                list.none { it.server.isEmpty() && it.name == branch.short })
                    )
                        Action(
                            tr("Switch to ", "Переключиться на ") + branch.short,
                            small = true,
                            enabled = w.branches.doing == null,
                        ) {
                            log.expanded = false
                            w.branches.go(branch)
                        }
                }
            }
        }
    }
}

@Composable
private fun Relatives(flow: GitFlow, log: HistoryState, row: GraphRow) {
    val graph = log.page ?: flow.state?.history ?: return
    val children =
        remember(graph, row) { graph.rows.filter { row.commit.hash in it.commit.parents } }
    if (row.commit.parents.isEmpty() && children.isEmpty()) return
    WrapRow {
        if (row.commit.parents.isNotEmpty()) {
            Note(tr("Parents", "Родители"))
            for (hash in row.commit.parents) Action(hash.take(8), Look.RAISED, small = true) {
                log.jump(flow, hash, hash.take(8))
            }
        }
        if (children.isNotEmpty()) {
            Note(tr("Children", "Потомки"))
            for (child in children) Tip(child.commit.subject) {
                val hash = child.commit.hash
                Action(hash.take(8), Look.RAISED, small = true) {
                    log.jump(flow, hash, hash.take(8))
                }
            }
        }
    }
}

@Composable
private fun SharedPaths(w: Workspace, shared: Set<String>, work: WorkFiles?) {
    val chats = work?.chats.orEmpty()
    val ids = shared.flatMap { chats[it].orEmpty() }.toSet()
    val related = w.conversations.all.filter { it.id in ids }
    if (related.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Label(
            tr("Pending edits in chats", "Правки на проверке в чатах"),
            weight = FontWeight.Medium,
        )
        for (chat in related) {
            val paths = shared.filter { chat.id in chats[it].orEmpty() }
            val title = chat.title.ifEmpty { tr("Chat", "Чат") }
            Tip(title + "\n" + paths.joinToString("\n", limit = 10)) {
                Row(
                    Modifier.fillMaxWidth()
                        .press(round(6), c.panel, c.raise) { if (w.chat !== chat) w.openChat(chat) }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icons.chats.Draw(c.accent, 14.dp)
                    Label(title, Modifier.weight(1f), color = c.accent, lines = 1)
                    Label(
                        paths.first().substringAfterLast('/') +
                            if (paths.size > 1) " +${paths.size-1}" else "",
                        Modifier.weight(0.85f, false),
                        color = c.mute,
                        size = 12.sp,
                        lines = 1,
                    )
                    Icons.right.Draw(c.mute, 12.dp)
                }
            }
        }
    }
}

@Composable
private fun ChangedFiles(w: Workspace, details: GitFlow.CommitDetails, shared: Set<String>) {
    var all by remember(details) { mutableStateOf(false) }
    fun matches(change: Change) = change.path in shared || change.old in shared
    val files =
        remember(details, shared) {
            if (shared.isEmpty()) details.files
            else details.files.sortedByDescending { matches(it) }
        }
    if (files.isEmpty()) return Note(tr("No files changed.", "Файлы не менялись."))
    Column {
        for (file in if (all) files else files.take(SHOWN_FILES)) {
            val common = matches(file)
            val tip = listOfNotNull(file.old, file.path).joinToString(" → ")
            Tip(tip) {
                Row(
                    Modifier.fillMaxWidth()
                        .press(round(6), if (common) c.soft else Color.Transparent, c.raise) {
                            w.compare(details, file)
                        }
                        .padding(horizontal = 5.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (common) Icons.overlap.Draw(c.accent, 15.dp)
                    PathLabel(
                        file.path,
                        Modifier.weight(1f),
                        if (file.isDeleted) c.mute else if (file.isNew) c.ok else c.ink,
                    )
                    Label(file.mark, color = c.mute)
                }
            }
        }
        if (!all && files.size > SHOWN_FILES) {
            val rest = files.size - SHOWN_FILES
            Action(tr("Show $rest more", "Показать ещё $rest"), Look.QUIET, small = true) {
                all = true
            }
        }
    }
}
