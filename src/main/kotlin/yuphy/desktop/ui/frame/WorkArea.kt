// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.frame

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.count
import yuphy.desktop.common.tr
import yuphy.desktop.domain.settings.Settings
import yuphy.desktop.ui.agents.TeamPanel
import yuphy.desktop.ui.bb.UsageNote
import yuphy.desktop.ui.chat.ChatPanel
import yuphy.desktop.ui.editor.ConsoleDraft
import yuphy.desktop.ui.editor.ConsolePanel
import yuphy.desktop.ui.editor.EditorPanel
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Dot
import yuphy.desktop.ui.kit.Edge
import yuphy.desktop.ui.kit.IconButton
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.Note
import yuphy.desktop.ui.kit.Splitter
import yuphy.desktop.ui.kit.enterPanel
import yuphy.desktop.ui.kit.revealPanel
import yuphy.desktop.ui.pulls.LocalPullView
import yuphy.desktop.ui.pulls.PullView
import yuphy.desktop.ui.side.SidePanel
import yuphy.desktop.ui.state.ATTRIBUTION
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.state.Bottom
import yuphy.desktop.ui.state.Page
import yuphy.desktop.ui.state.Side
import yuphy.desktop.ui.theme.Icons
import yuphy.desktop.ui.theme.c

@Composable
internal fun WorkArea(app: App, w: Workspace) {
    app.live()
    val sizes = remember { PanelSizes(app.settings) }
    val views = remember(app) { mutableMapOf<Tab.Pulls, PullView>() }
    val tab = w.editor.tabs.filterIsInstance<Tab.Pulls>().firstOrNull()
    val view = tab?.let { views.getOrPut(it) { PullView(app, w) } }
    SideEffect {
        views.keys.retainAll(
            app.projects.flatMap { it.editor.tabs.filterIsInstance<Tab.Pulls>() }.toSet()
        )
    }
    CompositionLocalProvider(LocalPullView provides view) {
        Row(Modifier.fillMaxSize().padding(end = 6.dp)) {
            Rail(app, w)
            BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
                val height = maxHeight
                Column(Modifier.fillMaxSize()) {
                    WorkRow(app, w, sizes, Modifier.weight(1f).fillMaxWidth())
                    if (!w.talk) BottomPanel(app, w, sizes, height)
                }
            }
        }
    }
}

@Composable
private fun WorkRow(app: App, w: Workspace, sizes: PanelSizes, modifier: Modifier) {
    BoxWithConstraints(modifier) {
        app.live()
        val panel = if (w.talk) Side.CHATS else app.panels.lastLeft
        val showEditor = w.editor.visible
        if (showEditor && w.editor.current is Tab.Pulls) {
            EditorPanel(app, w, Modifier.fillMaxSize())
            return@BoxWithConstraints
        }
        val leftLimit = leftLimit(maxWidth, showEditor)
        val side = sizes.left.coerceIn(LEFT_MIN, leftLimit)
        Row(Modifier.fillMaxSize()) {
            Row(Modifier.revealPanel(app.side != null, Edge.LEFT).fillMaxHeight()) {
                SidePanel(app, w, panel, Modifier.width(side).fillMaxHeight())
                Splitter(
                    true,
                    {
                        sizes.left =
                            (sizes.left.coerceAtMost(leftLimit) + it).coerceIn(LEFT_MIN, leftLimit)
                    },
                    { sizes.save(app) },
                )
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
                val safeToFold =
                    !w.answers.busy &&
                        w.answers.editing == null &&
                        w.draft.text.isEmpty() &&
                        w.draft.files.isEmpty() &&
                        w.scope.taskId == null &&
                        w.chat?.let { !w.answers.needsUser(it) } != false
                val collapsed =
                    !w.talk &&
                        showEditor &&
                        (app.chatVisibility[w]?.not()
                            ?: (safeToFold &&
                                (maxWidth < CHAT_MIN + RIGHT_MIN + SPLITTER ||
                                    (!w.selection.configured && w.chat?.messages.isNullOrEmpty()))))
                val limit = rightLimit(maxWidth)
                val width = sizes.right.coerceIn(RIGHT_MIN, limit)
                Row(Modifier.fillMaxSize()) {
                    ChatPanel(
                        app,
                        w,
                        if (collapsed) Modifier.width(0.dp).revealPanel(false, Edge.LEFT)
                        else Modifier.weight(1f).fillMaxHeight(),
                    ) {
                        FileStart(app, w)
                    }
                    Row(Modifier.revealPanel(showEditor, Edge.RIGHT).fillMaxHeight()) {
                        if (!collapsed)
                            Splitter(
                                true,
                                {
                                    sizes.right =
                                        (sizes.right.coerceAtMost(limit) - it).coerceIn(
                                            RIGHT_MIN,
                                            limit,
                                        )
                                },
                                { sizes.save(app) },
                            )
                        EditorPanel(
                            app,
                            w,
                            (if (collapsed) Modifier.fillMaxWidth() else Modifier.width(width))
                                .fillMaxHeight(),
                            collapsed,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BottomPanel(app: App, w: Workspace, sizes: PanelSizes, height: Dp) {
    val command = remember(w) { ConsoleDraft() }
    val tool = app.panels.lastBottom
    val limit = bottomLimit(height)
    val desired = if (tool == Bottom.AGENTS) sizes.agents else sizes.terminal
    val size = desired.coerceIn(BOTTOM_MIN, limit)
    Column(Modifier.revealPanel(app.bottom != null, Edge.BOTTOM).fillMaxWidth()) {
        Splitter(
            false,
            {
                val current = if (tool == Bottom.AGENTS) sizes.agents else sizes.terminal
                val next = (current.coerceAtMost(limit) - it).coerceIn(BOTTOM_MIN, limit)
                if (tool == Bottom.AGENTS) sizes.agents = next else sizes.terminal = next
            },
            { if (tool == Bottom.TERMINAL) sizes.save(app) },
        )
        val area = Modifier.height(size).fillMaxWidth().enterPanel(tool)
        when (tool) {
            Bottom.TERMINAL -> ConsolePanel(app, w, command, area)
            Bottom.AGENTS -> TeamPanel(app, w, area)
        }
    }
}

internal val LEFT_MIN = 190.dp
internal val RIGHT_MIN = 280.dp
internal val BOTTOM_MIN = 110.dp
private val CHAT_MIN = 376.dp
private val SPLITTER = 6.dp

internal fun leftLimit(room: Dp, editor: Boolean) =
    (room - CHAT_MIN - SPLITTER - (if (editor) RIGHT_MIN + SPLITTER else 0.dp)).coerceIn(
        LEFT_MIN,
        480.dp,
    )

internal fun rightLimit(room: Dp) = maxOf(RIGHT_MIN, room - CHAT_MIN - SPLITTER)

internal fun bottomLimit(room: Dp) = (room - 350.dp - SPLITTER).coerceIn(BOTTOM_MIN, 620.dp)

private class PanelSizes(s: Settings) {
    var left by mutableStateOf(s.sideWidth.dp)
    var right by mutableStateOf(s.codeWidth.dp)
    var terminal by mutableStateOf(s.consoleHeight.dp)
    var agents by mutableStateOf(280.dp)

    fun save(app: App) {
        app.update {
            it.copy(
                sideWidth = left.value.toInt(),
                codeWidth = right.value.toInt(),
                consoleHeight = terminal.value.toInt(),
            )
        }
    }
}

@Composable
private fun Rail(app: App, w: Workspace) {
    app.live()
    Column(
        Modifier.width(46.dp).fillMaxHeight().padding(top = 4.dp, bottom = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for ((side, icon, name) in
            listOf(
                Triple(Side.CHATS, Icons.chats, tr("Chats", "Чаты")),
                Triple(Side.FILES, Icons.folder, tr("Project", "Проект")),
                Triple(Side.COMMIT, Icons.commit, tr("Commit", "Коммит")),
            )) if (!w.talk)
            Box {
                IconButton(icon, name, active = app.side == side, size = 34, glyph = 18) {
                    if (app.side == side) app.toggleLeftPanel() else app.side = side
                }
                if (side == Side.CHATS && w.conversations.all.any { w.answers.needsUser(it) })
                    Dot(c.warn, 7, Modifier.align(Alignment.TopEnd))
            }
        if (!w.talk)
            IconButton(
                Icons.flow,
                "Git Flow",
                active = w.editor.visible && w.editor.current is Tab.GitFlow,
                size = 34,
                glyph = 18,
            ) {
                w.editor.current.let { t ->
                    if (t is Tab.GitFlow && w.editor.visible) app.toggleRightPanel(w)
                    else w.showGitFlow()
                }
            }
        if (!w.talk && w.scope.gitEnabled)
            IconButton(
                Icons.pulls,
                "Pull Requests",
                active = w.editor.visible && w.editor.current is Tab.Pulls,
                size = 34,
                glyph = 18,
            ) {
                if (w.editor.visible && w.editor.current is Tab.Pulls) app.toggleRightPanel(w)
                else w.showPulls()
            }
        if (w.talk)
            IconButton(
                Icons.chats,
                tr("Chats", "Чаты"),
                active = app.side != null,
                size = 34,
                glyph = 18,
            ) {
                app.toggleLeftPanel()
            }
        Spacer(Modifier.weight(1f))
        if (!w.talk) {
            Box {
                IconButton(
                    Icons.robot,
                    tr("Agents", "Агенты") + "  " + keyName("G"),
                    active = app.bottom == Bottom.AGENTS,
                    size = 34,
                    glyph = 18,
                ) {
                    app.toggleBottom(Bottom.AGENTS)
                }
                if (w.answers.helpers > 0) Dot(c.accent, 7, Modifier.align(Alignment.TopEnd))
            }
            IconButton(
                Icons.terminal,
                tr("Terminal", "Терминал") + "  " + keyName("J"),
                active = app.bottom == Bottom.TERMINAL,
                size = 34,
                glyph = 18,
            ) {
                app.toggleBottom(Bottom.TERMINAL)
            }
        }
        SettingsButton(app)
    }
}

@Composable
internal fun SettingsButton(app: App, modifier: Modifier = Modifier) {
    IconButton(
        Icons.settings,
        tr("Settings", "Настройки") + "  " + keyName(","),
        modifier,
        active = app.settingsPage != null,
        size = 34,
        glyph = 20,
    ) {
        app.settingsPage = Page.GENERAL
    }
}

@Composable
internal fun StatusBar(app: App, w: Workspace?) {
    app.live()
    Row(
        Modifier.fillMaxWidth().height(30.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        if (w != null) {
            val chat = w.chat
            w.selection.bb?.let { UsageNote(app, w, it) }
            w.contextShare()?.let {
                Note(tr("Context $it%", "Контекст $it%"), color = if (it > 80) c.warn else c.mute)
            }
            val left = chat?.pendingChanges ?: emptyList()
            if (left.isNotEmpty() && chat != null && !w.answers.busy(chat))
                Note(
                    count(
                        left.size,
                        "change to look at",
                        "changes to look at",
                        "изменение посмотреть",
                        "изменения посмотреть",
                        "изменений посмотреть",
                    ),
                    Modifier.clickable(remember { MutableInteractionSource() }, null) {
                        w.changes.compare(chat, left[0])
                    },
                    c.accent,
                )
            val working = w.conversations.all.count { w.answers.busy(it) }
            if (working > 0)
                Note(
                    count(
                        working,
                        "agent is working",
                        "agents are working",
                        "агент работает",
                        "агента работают",
                        "агентов работают",
                    )
                )
        }
        Spacer(Modifier.weight(1f))
        Action(tr("Feedback", "Обратная связь"), Look.SOFT, small = true) {
            app.feedbackShown = true
        }
        Note(ATTRIBUTION)
    }
}
