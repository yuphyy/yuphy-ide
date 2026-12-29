// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.frame

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.common.projectPath
import yuphy.desktop.common.tr
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.Note
import yuphy.desktop.ui.kit.WrapRow
import yuphy.desktop.ui.kit.press
import yuphy.desktop.ui.kit.round
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.state.Page
import yuphy.desktop.ui.theme.Icons
import yuphy.desktop.ui.theme.c
import yuphy.engine.common.Product
import yuphy.engine.llm.Provider

// ----------------------------------------------------------------- welcome --

@Composable
internal fun Welcome(app: App) {
    val p = c
    val ready =
        Provider.endpoint(app.settings.baseUrl) != null && app.settings.model.isNotBlank() ||
            app.settings.bb.any { it.ready }
    Box(
        Modifier.fillMaxSize().padding(horizontal = 6.dp).background(p.panel, round(11)),
        contentAlignment = Alignment.Center,
    ) {
        SettingsButton(app, Modifier.align(Alignment.BottomStart).padding(bottom = 4.dp))
        Column(
            Modifier.widthIn(max = 560.dp).verticalScroll(rememberScrollState()).padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icons.logo.Draw(p.accent, 44.dp)
            Label(Product.NAME, size = 26.sp, weight = FontWeight.SemiBold)
            Label(
                tr(
                    "An agent that reads, changes and runs your code with the model you choose. Your key stays on this computer.",
                    "Агент, который читает, меняет и запускает ваш код на той модели, которую выбрали вы. Ключ остаётся на этом компьютере.",
                ),
                color = p.mute,
                size = 14.sp,
            )
            Note(
                tr(
                    "Use Create project to name a new folder. In the system picker use F2 to rename a default folder.",
                    "В «Создать проект» можно сразу задать имя папки. В системном окне стандартное имя меняется через F2.",
                )
            )
            WrapRow {
                Action(
                    tr("Open a folder", "Открыть папку"),
                    if (ready) Look.MAIN else Look.OUTLINE,
                ) {
                    app.chooseProject()
                }
                Action(tr("Create project", "Создать проект"), Look.SOFT) {
                    app.newProjectShown = true
                }
                Action(tr("Clone Git", "Клонировать Git")) { app.cloneShown = true }
                Action(tr("Just chat", "Просто чат")) { app.showTalk(true) }
                Action(
                    if (ready) tr("Settings", "Настройки")
                    else tr("Connect a model", "Подключить модель"),
                    if (ready) Look.OUTLINE else Look.MAIN,
                ) {
                    app.settingsPage = if (ready) Page.GENERAL else Page.MODEL
                }
            }
            val recent = app.settings.recent.mapNotNull(::projectPath)
            if (recent.isNotEmpty()) {
                Label(
                    tr("Recent projects", "Недавние проекты"),
                    Modifier.padding(top = 10.dp),
                    weight = FontWeight.SemiBold,
                )
                Column {
                    for (r in recent) Column(
                        Modifier.fillMaxWidth()
                            .press(round(8), Color.Transparent, p.raise) { app.openProject(r) }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Label(r.fileName?.toString() ?: r.toString(), size = 14.sp, lines = 1)
                        Note(r.toString())
                    }
                }
            }
        }
    }
}
