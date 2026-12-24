// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.git

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import yuphy.desktop.application.git.GitFlow
import yuphy.desktop.application.git.GitFlowReader
import yuphy.desktop.common.MAC
import yuphy.desktop.common.tr
import yuphy.desktop.domain.git.GitFlowState
import yuphy.desktop.domain.git.GraphRow
import yuphy.desktop.domain.git.RefLabel
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.theme.Icons
import yuphy.desktop.ui.theme.c

internal fun RefLabel.reference() =
    when (type) {
        RefLabel.Type.TAG -> "refs/tags/$name"
        RefLabel.Type.SERVER -> "refs/remotes/$name"
        RefLabel.Type.HERE -> if (name == "HEAD") name else "refs/heads/$name"
        RefLabel.Type.LOCAL -> "refs/heads/$name"
    }

internal class HistoryTarget(val ref: String) {
    val name = if (ref.startsWith("refs/")) ref.substringAfter('/').substringAfter('/') else ref
    val tag = ref.startsWith("refs/tags/")
    val remote = ref.startsWith("refs/remotes/")
    val branch = remote || ref.startsWith("refs/heads/")
}

internal fun destinations(references: List<String>, input: String): List<HistoryTarget> {
    val query = input.trim()
    val targets = (listOf("HEAD") + references).map { HistoryTarget(it) }
    if (query.isEmpty()) return targets
    val (exact, rest) =
        targets
            .filter { it.name.contains(query, true) || it.ref == query }
            .partition { it.name == query || it.ref == query }
    val hash =
        if (GitFlowReader.HASH.matches(query)) listOf(HistoryTarget(query.lowercase()))
        else emptyList()
    return exact + hash + rest
}

internal fun HistoryState.key(event: KeyEvent, flow: GitFlow, rows: List<GraphRow>): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    when {
        event.isAltPressed && event.key == Key.DirectionLeft -> travel(flow, -1)
        event.isAltPressed && event.key == Key.DirectionRight -> travel(flow, 1)
        (if (MAC) event.isMetaPressed else event.isCtrlPressed) &&
            !event.isShiftPressed &&
            event.key == Key.L -> jumping = true
        event.key == Key.DirectionDown || event.key == Key.DirectionUp -> {
            val at = rows.indexOfFirst { it.commit.hash == open }
            val next = if (at < 0) 0 else if (event.key == Key.DirectionDown) at + 1 else at - 1
            rows.getOrNull(next)?.let { select(flow, it, toggle = false) }
        }
        else -> return false
    }
    return true
}

@Composable
internal fun HistoryNavigation(
    flow: GitFlow,
    state: GitFlowState,
    log: HistoryState,
    wide: Boolean,
    arrows: Boolean,
) {
    if (arrows) {
        IconButton(
            Icons.left,
            tr("Back · Alt+←", "Назад · Alt+←"),
            size = 24,
            enabled = log.trail.target(-1) != null && !log.locating,
        ) {
            log.travel(flow, -1)
        }
        IconButton(
            Icons.right,
            tr("Forward · Alt+→", "Вперёд · Alt+→"),
            size = 24,
            enabled = log.trail.target(1) != null && !log.locating,
        ) {
            log.travel(flow, 1)
        }
    }
    Box {
        val tip =
            tr("Go to a branch, tag or commit", "К ветке, метке или коммиту") +
                if (MAC) " · ⌘L" else " · Ctrl+L"
        if (wide)
            Tip(tip) {
                Row(
                    Modifier.height(25.dp)
                        .press(round(6), c.raise, c.soft) { log.jumping = true }
                        .padding(horizontal = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icons.branch.Draw(c.ink, 14.dp)
                    Label(tr("Go to", "Перейти"), size = 12.sp)
                    Icons.down.Draw(c.mute, 11.dp)
                }
            }
        else IconButton(Icons.branch, tip, active = log.jumping, size = 25) { log.jumping = true }
        if (log.jumping) JumpMenu(flow, state, log)
    }
}

@Composable
private fun JumpMenu(flow: GitFlow, state: GitFlowState, log: HistoryState) {
    val gap = with(LocalDensity.current) { 4.dp.roundToPx() }
    Popup(Beside(gap, false, true), { log.jumping = false }, PopupProperties(focusable = true)) {
        Sheet(Modifier.width(344.dp).enterPanel(Unit)) {
            val focus = remember { FocusRequester() }
            val list = rememberLazyListState()
            var input by remember { mutableStateOf("") }
            val found = remember(state, input) { destinations(state.references, input) }
            var index by remember(found) { mutableIntStateOf(0) }
            fun go(item: HistoryTarget) = log.jump(flow, item.ref, item.name)
            LaunchedEffect(Unit) { focus.requestFocus() }
            LaunchedEffect(index, found) {
                if (
                    found.isNotEmpty() &&
                        list.layoutInfo.visibleItemsInfo.none { it.index == index }
                )
                    list.scrollToItem(index)
            }
            Field(
                input,
                { input = it },
                Modifier.fillMaxWidth().focusRequester(focus).onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (event.key) {
                        Key.DirectionDown -> index = minOf(index + 1, maxOf(0, found.lastIndex))
                        Key.DirectionUp -> index = maxOf(index - 1, 0)
                        Key.Enter,
                        Key.NumPadEnter -> found.getOrNull(index)?.let(::go)
                        Key.Escape -> log.jumping = false
                        else -> return@onPreviewKeyEvent false
                    }
                    true
                },
                tr("Branch, tag or commit hash", "Ветка, метка или хеш коммита"),
            )
            Spacer(Modifier.height(4.dp))
            if (found.isEmpty())
                Note(
                    tr(
                        "No match. Use at least four hash digits.",
                        "Нет совпадений. Введите от четырёх символов хеша.",
                    ),
                    Modifier.padding(8.dp),
                )
            else
                LazyColumn(Modifier.heightIn(max = 248.dp), list) {
                    items(found.size) { i ->
                        val item = found[i]
                        Destination(item, state.branch, i == index) { go(item) }
                    }
                }
        }
    }
}

@Composable
private fun Destination(item: HistoryTarget, current: String, selected: Boolean, go: () -> Unit) {
    val icon =
        when {
            item.tag -> Icons.tag
            item.remote -> Icons.server
            item.branch -> Icons.branch
            else -> Icons.commit
        }
    val hint =
        when {
            item.tag -> tr("Tag", "Метка")
            item.remote -> tr("Remote", "На сервере")
            item.ref == "HEAD" -> current
            item.branch && item.name == current -> tr("Current", "Текущая")
            item.branch -> tr("Local", "Локальная")
            else -> tr("Commit", "Коммит")
        }
    Row(
        Modifier.fillMaxWidth()
            .height(31.dp)
            .press(round(5), if (selected) c.soft else c.panel, c.raise, onClick = go)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        icon.Draw(if (selected) c.accent else c.mute, 15.dp)
        Label(item.name, Modifier.weight(1f), lines = 1)
        Label(hint, Modifier.widthIn(max = 106.dp), color = c.mute, size = 11.sp, lines = 1)
    }
}

@Composable
internal fun HistoryContext(log: HistoryState) {
    if (!log.locating && log.problem == null && log.page == null) return
    Row(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 7.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val problem = log.problem
        if (problem != null) {
            Label(problem, Modifier.weight(1f), color = c.warn, size = 12.sp)
            IconButton(Icons.close, tr("Dismiss", "Закрыть"), size = 23) { log.problem = null }
        } else if (log.locating) Note(tr("Finding the commit…", "Ищу коммит…"))
        else {
            Icons.flow.Draw(c.accent, 14.dp)
            Label(
                tr("History from ", "История от ") + log.source,
                Modifier.weight(1f).padding(horizontal = 6.dp),
                lines = 1,
                size = 12.sp,
            )
            Action(tr("All branches", "Все ветки"), Look.SOFT, small = true) { log.allBranches() }
        }
    }
}
