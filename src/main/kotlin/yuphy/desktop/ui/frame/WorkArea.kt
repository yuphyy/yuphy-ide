package yuphy.desktop.ui.frame

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.application.git.GitFlow
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.count
import yuphy.desktop.common.tr
import yuphy.desktop.ui.agents.TeamPanel
import yuphy.desktop.ui.bb.UsageNote
import yuphy.desktop.ui.chat.ChatPanel
import yuphy.desktop.ui.editor.ConsolePanel
import yuphy.desktop.ui.editor.EditorPanel
import yuphy.desktop.ui.kit.Dot
import yuphy.desktop.ui.kit.IconButton
import yuphy.desktop.ui.kit.Note
import yuphy.desktop.ui.kit.Splitter
import yuphy.desktop.ui.side.SidePanel
import yuphy.desktop.ui.state.AUTHOR
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.state.Bottom
import yuphy.desktop.ui.state.Page
import yuphy.desktop.ui.state.Side
import yuphy.desktop.ui.theme.Icons
import yuphy.desktop.ui.theme.c

@Composable
internal fun WorkArea(app: App, w: Workspace) {
    app.live()
    val s = app.settings
    // sizes while a border is being dragged; they are saved when it is let go
    var side by remember { mutableStateOf(s.sideWidth.dp) }
    var code by remember { mutableStateOf(s.codeWidth.dp) }
    var console by remember { mutableStateOf(s.consoleHeight.dp) }
    val keep = {
        app.update {
            it.copy(
                sideWidth = side.value.toInt(),
                codeWidth = code.value.toInt(),
                consoleHeight = console.value.toInt(),
            )
        }
    }
    Row(Modifier.fillMaxSize().padding(end = 6.dp)) {
        Rail(app, w)
        val panel = if (app.side != null && w.talk) Side.CHATS else app.side
        if (panel != null) {
            SidePanel(app, w, panel, Modifier.width(side).fillMaxHeight())
            Splitter(true, { side = (side + it).coerceIn(190.dp, 480.dp) }, { keep() })
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
            app.live()
            val room = maxWidth
            val tabs = w.editor.tabs.isNotEmpty()
            val bottom = if (w.talk) null else app.bottom
            val right = tabs || bottom != null
            val limit = maxOf(260.dp, room - 380.dp)
            val width = code.coerceIn(260.dp, limit)
            Row(Modifier.fillMaxSize()) {
                ChatPanel(app, w, Modifier.weight(1f).fillMaxHeight())
                if (right) {
                    Splitter(
                        true,
                        { code = (code.coerceAtMost(limit) - it).coerceIn(260.dp, limit) },
                        { keep() },
                    )
                    Column(Modifier.width(width).fillMaxHeight()) {
                        if (tabs) EditorPanel(app, w, Modifier.weight(1f).fillMaxWidth())
                        if (tabs && bottom != null)
                            Splitter(
                                false,
                                { console = (console - it).coerceIn(110.dp, 620.dp) },
                                { keep() },
                            )
                        val place =
                            if (tabs)
                                Modifier.height(
                                        if (bottom == Bottom.AGENTS) maxOf(console, 280.dp)
                                        else console
                                    )
                                    .fillMaxWidth()
                            else Modifier.weight(1f).fillMaxWidth()
                        when (bottom) {
                            Bottom.TERMINAL -> ConsolePanel(app, w, place)
                            Bottom.AGENTS -> TeamPanel(app, w, place)
                            null -> {}
                        }
                    }
                }
            }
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
                    app.side = if (app.side == side) null else side
                }
                if (side == Side.CHATS && w.conversations.all.any { w.answers.needsUser(it) })
                    Dot(c.warn, 7, Modifier.align(Alignment.TopEnd))
            }
        if (!w.talk)
            IconButton(
                Icons.flow,
                "Git Flow",
                active = w.editor.current is Tab.GitFlow,
                size = 34,
                glyph = 18,
            ) {
                w.editor.current.let { t ->
                    if (t is Tab.GitFlow) w.editor.close(t) else w.showGitFlow()
                }
            }
        if (w.talk)
            IconButton(
                Icons.chats,
                tr("Chats", "Чаты"),
                active = app.side != null,
                size = 34,
                glyph = 18,
            ) {
                app.side = if (app.side == null) Side.CHATS else null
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
        Note("powered by $AUTHOR")
    }
}
