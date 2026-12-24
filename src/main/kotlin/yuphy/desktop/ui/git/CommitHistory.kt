// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.git

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import yuphy.desktop.application.git.CommitOverlaps
import yuphy.desktop.application.git.WorkFiles
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.count
import yuphy.desktop.common.tr
import yuphy.desktop.domain.git.BranchRole
import yuphy.desktop.domain.git.GitFlowState
import yuphy.desktop.domain.git.GraphRow
import yuphy.desktop.domain.git.HistoryPage
import yuphy.desktop.domain.git.RefLabel
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.Icons
import yuphy.desktop.ui.theme.c

internal fun GraphRow.matches(words: String): Boolean {
    val text = words.trim()
    return text.isEmpty() ||
        commit.subject.contains(text, true) ||
        commit.author.contains(text, true) ||
        commit.hash.startsWith(text, true) ||
        marks.any { it.name.contains(text, true) }
}

private class Matches(val files: Map<String, Set<String>> = emptyMap(), val problem: String? = null)

@Composable
private fun findMatches(w: Workspace, state: HistoryPage, paths: Set<String>): Matches? {
    val hashes = remember(state) { state.rows.map { it.commit.hash } }
    return key(hashes, paths) {
        val result by
            produceState<Matches?>(null) {
                delay(160)
                val reader = CommitOverlaps(w.scope)
                reader.find(hashes, paths, { value = Matches(problem = it) }) {
                    value = Matches(it)
                }
                awaitDispose { reader.cancel() }
            }
        result
    }
}

@Composable
internal fun ColumnScope.CommitHistory(app: App, w: Workspace, s: GitFlowState, log: HistoryState) {
    app.live()
    val page = log.page ?: s.history
    val anchor = log.anchor
    val work =
        when {
            !log.overlaps -> null
            anchor != null ->
                remember(anchor) { WorkFiles(WorkFiles.names(anchor.files), emptyMap()) }
            else -> WorkFiles.current(w.commits.tree, w.base, w.conversations.all)
        }
    val matches =
        if (work == null || work.paths.isEmpty()) Matches() else findMatches(w, page, work.paths)
    val rows =
        remember(page, log.query, work != null, anchor, matches?.files) {
            page.rows.filter { row ->
                val hash = row.commit.hash
                row.matches(log.query) &&
                    (work == null ||
                        hash != anchor?.hash && matches?.files?.containsKey(hash) == true)
            }
        }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        HistoryToolbar(
            w,
            s,
            log,
            rows.size.takeIf { matches != null && matches.problem == null },
            maxWidth,
        )
    }
    HistoryContext(log)
    if (log.searching) HistorySearch(log)
    if (work != null) MatchSummary(log, work)
    Divider()
    val filtered = work != null || log.query.isNotBlank()
    val message =
        when {
            matches == null -> tr("Looking for common files…", "Ищу общие файлы…")
            matches.problem != null -> matches.problem
            work != null && work.paths.isEmpty() ->
                tr(
                    "No current changes or pending edits. Open a commit in History and choose “Same files” to compare it with other commits.",
                    "Нет текущих изменений и правок на проверке. Откройте коммит в истории и нажмите «Те же файлы», чтобы сравнить его с другими.",
                )
            rows.isNotEmpty() -> null
            log.query.isNotBlank() ->
                tr("No results in the loaded history.", "В загруженной истории совпадений нет.")
            else ->
                tr(
                    "None of the loaded commits changed these files.",
                    "В загруженных коммитах эти файлы не менялись.",
                )
        }
    HistoryTable(app, w, s, log, page, rows, filtered, message, matches, work)
}

@Composable
private fun ColumnScope.HistoryTable(
    app: App,
    w: Workspace,
    state: GitFlowState,
    log: HistoryState,
    page: HistoryPage,
    rows: List<GraphRow>,
    filtered: Boolean,
    message: String?,
    matches: Matches?,
    work: WorkFiles?,
) {
    val keyboard = remember { FocusRequester() }
    val animate = LocalAnimations.current
    LaunchedEffect(log.reveal) {
        val index = rows.indexOfFirst { it.commit.hash == log.open }
        if (index < 0) return@LaunchedEffect
        keyboard.requestFocus()
        if (animate) log.list.animateScrollToItem(index) else log.list.scrollToItem(index)
    }
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val columns =
            remember(maxWidth, page.lanes, filtered) {
                HistoryColumns(maxWidth, page.lanes, filtered)
            }
        val showLegend = !filtered && maxHeight >= 150.dp
        Column {
            if (showLegend) Legend(state, page)
            HistoryHeader(columns)
            Box(Modifier.weight(1f)) {
                LazyColumn(
                    Modifier.fillMaxSize()
                        .focusRequester(keyboard)
                        .onPreviewKeyEvent { log.key(it, w.gitFlow, rows) }
                        .focusable(),
                    log.list,
                    PaddingValues(bottom = 8.dp),
                ) {
                    if (message != null) item("notice") { Note(message, Modifier.padding(14.dp)) }
                    items(rows.size, { rows[it].commit.hash }) { i ->
                        val row = rows[i]
                        val hash = row.commit.hash
                        val shared = matches?.files?.get(hash).orEmpty()
                        val selected = log.open == hash
                        Column {
                            CommitRow(
                                row,
                                columns,
                                selected,
                                shared,
                                { mark ->
                                    log.jump(
                                        w.gitFlow,
                                        mark.reference(),
                                        mark.name,
                                        ancestry = true,
                                    )
                                },
                            ) {
                                log.select(w.gitFlow, row)
                            }
                            if (selected) HistoryDetails(app, w, row, columns, log, shared, work)
                        }
                    }
                    if (page.more && matches != null && work?.paths?.isEmpty() != true)
                        item("more") {
                            Box(Modifier.padding(10.dp)) {
                                Action(
                                    tr("Load older commits", "Загрузить более ранние коммиты"),
                                    small = true,
                                    enabled = !log.locating,
                                ) {
                                    log.more(w.gitFlow)
                                }
                            }
                        }
                }
                Scroller(log.list)
            }
        }
    }
}

@Composable
private fun HistoryToolbar(
    w: Workspace,
    state: GitFlowState,
    log: HistoryState,
    total: Int?,
    width: Dp,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 9.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        val hint =
            tr(
                "Find commits that changed the same files as your work or pending agent edits.",
                "Найти коммиты с теми же файлами, что в текущих изменениях или правках агентов на проверке.",
            )
        Tip(hint) {
            Switch(
                listOf(false to tr("History", "История"), true to tr("Overlaps", "Пересечения")),
                log.overlaps,
            ) {
                if (it != log.overlaps) log.showMatches(it)
            }
        }
        Label(
            total?.toString().orEmpty(),
            Modifier.weight(1f).padding(start = 5.dp),
            color = c.mute,
            size = 11.sp,
            lines = 1,
        )
        HistoryNavigation(w.gitFlow, state, log, wide = width >= 450.dp, arrows = width >= 365.dp)
        IconButton(
            Icons.search,
            tr("Search loaded commits", "Поиск по загруженным коммитам"),
            active = log.searching,
            size = 26,
            glyph = 15,
        ) {
            log.searching = !log.searching
            log.query = ""
            log.list.requestScrollToItem(0)
        }
        IconButton(
            if (log.expanded) Icons.shrink else Icons.expand,
            if (log.expanded) tr("Show branch controls", "Показать действия с веткой")
            else tr("Expand history", "Развернуть историю"),
            size = 26,
            glyph = 15,
        ) {
            log.expanded = !log.expanded
        }
    }
}

@Composable
private fun HistorySearch(log: HistoryState) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Row(
        Modifier.fillMaxWidth().padding(start = 9.dp, end = 9.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Field(
            log.query,
            {
                log.query = it
                log.list.requestScrollToItem(0)
            },
            Modifier.weight(1f).focusRequester(focus),
            tr("Subject, author, branch, tag or hash", "Заголовок, автор, ветка, метка или хеш"),
        )
        IconButton(Icons.close, tr("Close search", "Закрыть поиск"), glyph = 12) {
            log.query = ""
            log.searching = false
            log.list.requestScrollToItem(0)
        }
    }
}

@Composable
private fun MatchSummary(log: HistoryState, work: WorkFiles) {
    val hash = log.anchor?.hash?.take(8)
    val source = hash ?: tr("Current work", "Текущие правки")
    val n = count(work.paths.size, "file", "files", "файл", "файла", "файлов")
    val title = "$source · $n"
    Row(
        Modifier.fillMaxWidth().padding(start = 13.dp, end = 8.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icons.overlap.Draw(c.accent, 16.dp)
        Tip(
            tr(
                "Same paths only. A match does not imply a conflict.",
                "Сравниваются только пути. Совпадение ещё не означает конфликт.",
            ),
            Modifier.weight(1f),
        ) {
            Label(title, color = c.mute, size = 12.sp, lines = 1)
        }
        if (hash != null)
            Action(tr("Current work", "К своим правкам"), Look.QUIET, small = true) {
                log.showMatches(true)
            }
    }
}

internal fun legendRoles(rows: List<GraphRow>): Set<BranchRole> = buildSet {
    for (row in rows) {
        add(row.role)
        for (mark in row.marks) if (mark.type != RefLabel.Type.TAG) add(mark.kind)
        for (segment in row.segments) add(segment.role)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Legend(s: GitFlowState, page: HistoryPage) {
    val shown = remember(page) { legendRoles(page.rows) }
    FlowRow(
        Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for ((x, name) in
            listOf(
                BranchRole.MAIN to s.scheme.main,
                BranchRole.DEVELOP to s.scheme.develop,
                BranchRole.FEATURE to tr("features", "функции"),
                BranchRole.RELEASE to tr("releases", "релизы"),
                BranchRole.HOTFIX to tr("hotfixes", "хотфиксы"),
                BranchRole.OTHER to tr("others", "другие"),
            )) if (x in shown)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Dot(c.branches[x], 8)
                Spacer(Modifier.width(6.dp))
                Label(name, color = c.mute, size = 12.sp, lines = 1)
            }
    }
}
