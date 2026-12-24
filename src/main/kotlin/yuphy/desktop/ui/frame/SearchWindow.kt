// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.frame

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.application.editor.ProjectMatch
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.MAC
import yuphy.desktop.common.tr
import yuphy.desktop.ui.editor.revealMatch
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.state.SearchMode
import yuphy.desktop.ui.theme.Icons
import yuphy.desktop.ui.theme.c
import yuphy.desktop.ui.theme.mono

@Composable
internal fun SearchWindow(app: App, w: Workspace) {
    val mode = if (w.talk) SearchMode.QUICK else app.searchMode ?: return
    val state = remember(w) { SearchState(app, w) }
    val keyboard = remember { FocusRequester() }
    LaunchedEffect(state, mode) { keyboard.requestFocus() }
    DisposableEffect(state, mode) {
        state.find(state.text, mode)
        onDispose { state.stop() }
    }
    fun close() {
        app.searchShown = false
        app.focusComposer()
    }
    Overlay(::close) {
        Sheet(Modifier.padding(top = 70.dp).width(620.dp).silentClick()) {
            if (!w.talk)
                Row(
                    Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Switch(
                        listOf(
                            SearchMode.QUICK to tr("Quick search", "Быстрый поиск"),
                            SearchMode.CONTENT to tr("Find in files", "Текст в файлах"),
                        ),
                        mode,
                    ) {
                        app.searchMode = it
                    }
                    Spacer(Modifier.weight(1f))
                    Note(
                        if (mode == SearchMode.QUICK) keyName("P")
                        else if (MAC) "⌘⇧F" else keyName("Shift+F")
                    )
                    IconButton(
                        Icons.close,
                        tr("Close search (Esc)", "Закрыть поиск (Esc)"),
                        size = 28,
                        glyph = 10,
                        onClick = ::close,
                    )
                }
            Field(
                state.text,
                { state.find(it, mode) },
                Modifier.fillMaxWidth().focusRequester(keyboard).onPreviewKeyEvent(state::onKey),
                if (mode == SearchMode.CONTENT)
                    tr("Find text in this project", "Найти текст в проекте")
                else searchHint(app),
            )
            Spacer(Modifier.height(5.dp))
            if (mode == SearchMode.CONTENT) SearchStatus(state, keyboard)
            else if (state.hits.isEmpty() && state.text.isNotBlank())
                Note(tr("Nothing found.", "Ничего не нашлось."), Modifier.padding(10.dp))
            if (state.hits.isNotEmpty()) SearchResults(state)
        }
    }
}

@Composable
private fun SearchStatus(state: SearchState, keyboard: FocusRequester) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 10.dp).heightIn(min = 32.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Note(
            when {
                state.busy -> tr("Searching…", "Идёт поиск…")
                state.text.isBlank() ->
                    tr("Search runs on this computer.", "Поиск выполняется на этом компьютере.")
                else -> state.notice
            },
            Modifier.weight(1f),
        )
        if (state.busy || state.retry)
            Action(
                if (state.busy) tr("Stop", "Остановить") else tr("Search again", "Повторить"),
                Look.SOFT,
                small = true,
            ) {
                if (state.busy) state.stop() else state.find(state.text, SearchMode.CONTENT)
                keyboard.requestFocus()
            }
    }
}

@Composable
private fun SearchResults(state: SearchState) {
    val list = rememberLazyListState()
    LaunchedEffect(state.hits, state.index) { list.revealMatch(state.index) }
    Box(Modifier.heightIn(max = 440.dp)) {
        LazyColumn(state = list) {
            itemsIndexed(state.hits) { i, hit ->
                val modifier =
                    Modifier.fillMaxWidth()
                        .press(
                            round(7),
                            if (i == state.index) c.soft else Color.Transparent,
                            c.raise,
                        ) {
                            state.go(hit)
                        }
                        .padding(start = 10.dp, end = 15.dp, top = 6.dp, bottom = 6.dp)
                if (hit.match != null) MatchRow(hit.match, modifier)
                else
                    Row(modifier) {
                        Label(hit.title, lines = 1)
                        Spacer(Modifier.width(12.dp))
                        Label(
                            hit.note,
                            Modifier.weight(1f),
                            color = c.mute,
                            size = 12.sp,
                            lines = 1,
                        )
                    }
            }
        }
        Box(Modifier.matchParentSize()) { Scroller(list) }
    }
}

@Composable
private fun MatchRow(match: ProjectMatch, modifier: Modifier) {
    val colors = c
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label(match.path, Modifier.weight(1f, fill = false), size = 12.sp, color = colors.mute)
            Label(
                ":${match.line}",
                color = colors.accent,
                size = 12.sp,
                weight = FontWeight.SemiBold,
            )
        }
        BasicText(
            buildAnnotatedString {
                append(match.preview)
                addStyle(
                    SpanStyle(color = colors.on, background = colors.accent),
                    match.highlight.first,
                    match.highlight.last + 1,
                )
            },
            style = mono(colors.ink),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
