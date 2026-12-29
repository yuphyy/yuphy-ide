// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.frame

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.application.editor.ProjectEntry
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.tr
import yuphy.desktop.ui.agents.*
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.Note
import yuphy.desktop.ui.kit.WrapRow
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.state.Bottom
import yuphy.desktop.ui.state.Page
import yuphy.desktop.ui.state.Side

@Composable
internal fun FileStart(app: App, w: Workspace) {
    var empty by remember(w, w.files.treeVersion) { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(w, w.files.treeVersion) { w.files.children(w.base) { empty = it.isEmpty() } }
    fun start(folder: Boolean) {
        app.side = Side.FILES
        app.createEntry = ProjectEntry(w.base, folder)
    }
    Box(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.widthIn(max = 540.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AgentBadge(w.displayName, Suit.SCOUT.classic, Pose.REST)
                Column {
                    Label(
                        when (empty) {
                            null -> tr("Reading files…", "Читаем файлы…")
                            true -> tr("Start with your first file", "Начните с первого файла")
                            false -> tr("Continue working", "Продолжить работу")
                        },
                        size = 20.sp,
                        weight = FontWeight.SemiBold,
                    )
                }
            }
            if (empty != null)
                WrapRow {
                    if (empty == false)
                        Action(tr("Show all files", "Показать все файлы"), Look.MAIN) {
                            app.side = Side.FILES
                            app.panelRequest++
                        }
                    Action(
                        tr("Create file", "Создать файл"),
                        if (empty == true) Look.MAIN else Look.SOFT,
                    ) {
                        start(false)
                    }
                    Action(tr("New folder", "Новая папка"), Look.SOFT) { start(true) }
                }
            Action(
                if (app.bottom == Bottom.TERMINAL) tr("Focus terminal", "Перейти в терминал")
                else tr("Open terminal", "Открыть терминал") + "  " + keyName("J"),
                Look.QUIET,
            ) {
                app.focusTerminal(w)
            }
            if (!w.selection.configured) {
                yuphy.desktop.ui.kit.Divider()
                Note(tr("Connect a model for AI chat.", "Для чата с ИИ подключите модель."))
                WrapRow {
                    Action(tr("Set up", "Настроить"), Look.SOFT, small = true) {
                        app.settingsPage = Page.MODEL
                    }
                    Action(tr("Connect bb", "Подключить bb"), Look.QUIET, small = true) {
                        app.settingsPage = Page.BB
                    }
                }
            }
        }
    }
}
