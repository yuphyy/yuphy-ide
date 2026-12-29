// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.application.editor.recover
import yuphy.desktop.application.git.GitFlow
import yuphy.desktop.application.port.EditRestriction
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.MAC
import yuphy.desktop.common.tr
import yuphy.desktop.domain.text.DocumentRows
import yuphy.desktop.ui.git.GitFlowTab
import yuphy.desktop.ui.git.HistoryState
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Choice
import yuphy.desktop.ui.kit.Divider
import yuphy.desktop.ui.kit.IconButton
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.Menu
import yuphy.desktop.ui.kit.Tip
import yuphy.desktop.ui.kit.WrapRow
import yuphy.desktop.ui.kit.press
import yuphy.desktop.ui.kit.round
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.system.FileDialogs
import yuphy.desktop.ui.theme.Icons
import yuphy.desktop.ui.theme.c

/** Files and comparisons. */
@Composable
fun EditorPanel(app: App, w: Workspace, modifier: Modifier, folded: Boolean = false) =
    Column(modifier.background(c.panel, round(11)).clip(round(11))) {
        app.live()
        val tab = w.editor.current
        val reason =
            if (tab is Tab.OpenFile && !tab.missing && tab.draft == null)
                w.editor.content(tab)?.restriction
            else null
        var expanded by remember(tab, reason) { mutableStateOf(true) }

        val history = remember(w.editor.tabs.firstOrNull { it is Tab.GitFlow }) { HistoryState() }
        if (folded && tab == null) ShowChat(app, w)
        if (tab == null) {
            EmptyEditor(app, w)
            return@Column
        }
        val menu = remember(w, tab) { TabMenuState() }
        Row(
            Modifier.fillMaxWidth().height(40.dp).padding(start = 8.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (folded) ShowChat(app, w)
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
                for (t in w.editor.tabs.toList()) key(t.key) {
                    TabButton(app, w, t, t === tab, menu)
                }
            }
            if (!w.editor.content(tab)?.rows.isNullOrEmpty()) {
                val shortcut = if (MAC) "⌘F" else "Ctrl+F"
                IconButton(
                    Icons.search,
                    tr("Find in file ($shortcut)", "Найти в файле ($shortcut)"),
                    active = w.editor.findRequest > 0,
                    size = 28,
                ) {
                    w.editor.find()
                }
            }
            if (tab is Tab.Compare) {
                val e = tab.edited
                val chat = w.changes.reviewChat(tab)
                if (e != null && chat != null) {
                    val blocks = w.editor.content(tab)?.blocksAvailable == true
                    val available = !w.changes.changing(e)
                    Action(
                        if (blocks) tr("Revert all", "Откатить всё") else tr("Revert", "Откатить"),
                        Look.RAISED,
                        small = true,
                        enabled = available && !w.answers.busy(chat),
                    ) {
                        w.changes.revert(chat, listOf(e))
                    }
                    Spacer(Modifier.width(6.dp))
                    Action(
                        if (blocks) tr("Accept all", "Принять всё") else tr("Accept", "Принять"),
                        Look.SOFT,
                        small = true,
                        enabled = available,
                    ) {
                        w.changes.accept(chat, e)
                    }
                } else {
                    Action(tr("Open the file", "Открыть файл"), Look.RAISED, small = true) {
                        w.editor.open(tab.file)
                    }
                }
            } else if (tab is Tab.OpenFile && w.editor.content(tab)?.editSource != null) {
                EditButtons(app, w, tab)
            } else if (tab is Tab.OpenFile && DocumentRows.hasPreview(tab.title)) {
                Action(tr("Open externally", "Открыть отдельно"), Look.RAISED, small = true) {
                    app.services.system.open(tab.file)?.let(w.scope::flash)
                }
            }
            Box {
                IconButton(Icons.more, tr("Tab actions", "Действия со вкладкой"), size = 28) {
                    menu.open(tab, toolbar = true)
                }
                if (menu.toolbar && menu.target === tab) TabMenu(app, w, tab, menu)
            }
        }
        Divider()
        if (tab is Tab.OpenFile)
            Row(
                Modifier.fillMaxWidth()
                    .background(c.raise)
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Tip(tab.name, Modifier.weight(1f)) {
                    Label(compactPath(tab.name), color = c.mute, lines = 1)
                }
                if (reason != null) Icons.lock.Draw(c.warn, 14.dp)
                Label(
                    if (tab.draft == null) tr("Viewing", "Просмотр") else tr("Editing", "Правка"),
                    if (reason == null) Modifier
                    else
                        Modifier.press(round(6), c.soft, c.panel) { expanded = !expanded }
                            .padding(4.dp),
                    color = c.accent,
                    lines = 1,
                )
            }
        if (expanded && reason != null && tab is Tab.OpenFile)
            ViewingReason(reason, { w.editor.checkEditing(tab) }) {
                FileDialogs(app.window).saveCopy(tab.title)?.let { w.editor.copyViewed(tab, it) }
            }
        if (tab is Tab.OpenFile && tab.missing) {
            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                Label(tr("File moved or deleted", "Файл перемещён или удалён"), color = c.warn)
                WrapRow {
                    Action(tr("Locate file…", "Найти файл…"), Look.SOFT, small = true) {
                        FileDialogs(app.window)
                            .files(tr("Locate file", "Найти файл"))
                            .singleOrNull()
                            ?.let { w.editor.recover(tab, it, false) }
                    }
                    if (tab.draft != null || w.editor.content(tab)?.editSource != null)
                        Action(tr("Save as…", "Сохранить как…"), Look.SOFT, small = true) {
                            FileDialogs(app.window).saveCopy(tab.title)?.let {
                                w.editor.recover(tab, it, true)
                            }
                        }
                }
            }
        }
        if (tab is Tab.Pulls) yuphy.desktop.ui.pulls.PullTab(app, w)
        else if (tab is Tab.GitFlow) GitFlowTab(app, w, history)
        else
            key(tab.key) {
                val draft = (tab as? Tab.OpenFile)?.draft
                val content = w.editor.content(tab)
                if (tab is Tab.OpenFile && draft != null) DraftEditor(app, w, tab, draft)
                else if (
                    tab is Tab.OpenFile && DocumentRows.hasPreview(tab.title) && content != null
                )
                    DocumentView(app, w, tab, content, menu.height)
                else {
                    if (tab is Tab.Versions && tab.draftFile != null)
                        DraftComparison(w, tab.draftFile)
                    TabText(app, w, tab)
                }
            }
    }

@Composable
private fun ShowChat(app: App, w: Workspace) {
    Action(tr("Show chat", "Показать чат"), Look.SOFT, small = true) {
        app.chatVisibility[w] = true
        app.focusComposer()
    }
    if (w.conversations.all.any { w.answers.needsUser(it) })
        Label(tr("Reply needed", "Нужен ответ"), color = c.warn)
}

@Composable
private fun EmptyEditor(app: App, w: Workspace) {
    Column(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icons.folder.Draw(c.mute, 28.dp)
        Label(tr("No open files", "Нет открытых файлов"), color = c.mute)
        Action(tr("Find a file", "Найти файл"), Look.SOFT) { app.searchShown = true }
        if (!w.talk && w.commits.tree?.repository == true)
            Action("Git Flow", Look.QUIET) { w.showGitFlow() }
    }
}

private class TabMenuState {
    var target by mutableStateOf<Tab?>(null)
    var toolbar by mutableStateOf(false)
    var height by mutableStateOf(0.dp)

    fun open(tab: Tab, toolbar: Boolean) {
        target = tab
        this.toolbar = toolbar
    }

    fun dismiss() {
        target = null
        height = 0.dp
    }
}

@Composable
private fun TabMenu(app: App, w: Workspace, tab: Tab, menu: TabMenuState) {
    val density = LocalDensity.current
    DisposableEffect(menu) { onDispose { menu.dismiss() } }
    Menu(
        true,
        menu::dismiss,
        buildList {
            add(Choice(tr("Close tab", "Закрыть вкладку")) { app.closing.tab(w, tab) })
            if (w.editor.tabs.size > 1)
                add(
                    Choice(tr("Close other tabs", "Закрыть все, кроме этой")) {
                        app.closing.tabs(w, keep = tab)
                    }
                )
            add(Choice(tr("Close all tabs", "Закрыть все вкладки")) { app.closing.tabs(w) })
        },
        toRight = menu.toolbar,
        modifier = Modifier.onSizeChanged { menu.height = with(density) { it.height.toDp() } },
    )
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun TabButton(app: App, w: Workspace, t: Tab, active: Boolean, menu: TabMenuState) {
    app.live()
    val p = c
    val reveal = remember { BringIntoViewRequester() }
    LaunchedEffect(active, t) { if (active) reveal.bringIntoView() }
    Tip(
        when (t) {
            is Tab.OpenFile -> t.name
            is Tab.Compare -> t.name
            is Tab.Versions -> t.name
            is Tab.Pulls -> "Pull Requests"
            is Tab.GitFlow -> tr("Branches as a picture", "Ветки на схеме")
        },
        Modifier.bringIntoViewRequester(reveal).pointerInput(menu, t) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent()
                    if (
                        event.type == PointerEventType.Release &&
                            event.button == PointerButton.Secondary
                    )
                        menu.open(t, toolbar = false)
                }
            }
        },
    ) {
        Row(
            Modifier.height(40.dp)
                .press(round(6), Color.Transparent, p.raise) { w.editor.activate(t) }
                .padding(start = 10.dp, end = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.width(IntrinsicSize.Max),
            ) {
                Spacer(Modifier.height(4.dp))
                Label(
                    (when {
                        t is Tab.OpenFile && t.draft?.dirty == true -> "● "
                        t is Tab.Compare || t is Tab.Versions -> "± "
                        else -> ""
                    }) +
                        (if (t is Tab.OpenFile && w.editor.tabs.count { it.title == t.title } > 1)
                            compactPath(t.name, 36)
                        else t.title),
                    color = if (active) p.ink else p.mute,
                    lines = 1,
                )
                Box(
                    Modifier.fillMaxWidth()
                        .height(2.dp)
                        .background(if (active) p.accent else Color.Transparent)
                )
            }
            IconButton(Icons.close, tr("Close", "Закрыть"), size = 22, glyph = 9) {
                app.closing.tab(w, t)
            }
            if (!menu.toolbar && menu.target === t) TabMenu(app, w, t, menu)
        }
    }
}

internal fun compactPath(name: String, limit: Int = 64) =
    if (name.length <= limit) name
    else name.take(limit / 3) + "…" + name.takeLast(limit - limit / 3 - 1)

@Composable
private fun ViewingReason(reason: EditRestriction, retry: () -> Unit, copy: () -> Unit) {
    val explanation =
        when (reason) {
            EditRestriction.CHAT ->
                tr("Open a project to edit files.", "Для редактирования откройте проект.")
            EditRestriction.OUTSIDE ->
                tr(
                    "Open the original file inside this project.",
                    "Откройте исходный файл внутри проекта.",
                )
            EditRestriction.PROTECTED -> tr("Protected file", "Защищённый файл")
            EditRestriction.READ_ONLY ->
                tr("The file is marked read-only.", "У файла установлен атрибут «Только чтение».")
            EditRestriction.ACCESS ->
                tr(
                    "Write access unavailable. Check permissions and whether another app has locked the file.",
                    "Запись недоступна. Проверьте права и блокировку файла другой программой.",
                )
            EditRestriction.FORMAT ->
                tr(
                    "Editing requires UTF-8 text without control characters.",
                    "Для правки нужен текст UTF-8 без управляющих символов.",
                )
            EditRestriction.LINE_ENDINGS ->
                tr(
                    "Mixed line endings. Saving could change other lines.",
                    "Смешанные окончания строк. Сохранение может изменить другие строки.",
                )
        }
    Row(
        Modifier.fillMaxWidth().background(c.raise).padding(horizontal = 12.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Label(explanation, color = c.warn)
            if (reason == EditRestriction.ACCESS || reason == EditRestriction.READ_ONLY)
                WrapRow {
                    Action(
                        tr("Check again", "Проверить снова"),
                        Look.SOFT,
                        small = true,
                        onClick = retry,
                    )
                    Action(
                        tr("Save a copy in project…", "Сохранить копию в проекте…"),
                        small = true,
                        onClick = copy,
                    )
                }
        }
    }
}
