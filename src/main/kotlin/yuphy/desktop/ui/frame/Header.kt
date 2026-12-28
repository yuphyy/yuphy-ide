// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.frame

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.MAC
import yuphy.desktop.common.projectPath
import yuphy.desktop.common.tr
import yuphy.desktop.ui.git.arrows
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Choice
import yuphy.desktop.ui.kit.IconButton
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.Menu
import yuphy.desktop.ui.kit.Tip
import yuphy.desktop.ui.kit.press
import yuphy.desktop.ui.kit.round
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.Appearance
import yuphy.desktop.ui.theme.Icons
import yuphy.desktop.ui.theme.c
import yuphy.engine.common.Product

@Composable
internal fun Header(app: App, w: Workspace?) {
    app.live()
    val p = c
    Row(
        Modifier.fillMaxWidth()
            .height(44.dp)
            .padding(start = if (MAC) 82.dp else 14.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icons.logo.Draw(p.accent, 20.dp)
        Spacer(Modifier.width(12.dp))
        ModeSwitch(app)
        Spacer(Modifier.width(8.dp))
        Row(Modifier.weight(1.5f), verticalAlignment = Alignment.CenterVertically) {
            var menu by remember { mutableStateOf(false) }
            if (!app.talking)
                Box(Modifier.weight(1f, fill = false)) {
                    Row(
                        Modifier.press(round(7), Color.Transparent, p.panel) { menu = true }
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Label(
                            if (w?.scope?.taskId != null) w.chat?.title.orEmpty()
                            else w?.project?.name() ?: Product.NAME,
                            Modifier.weight(1f, fill = false).widthIn(max = 220.dp),
                            weight = FontWeight.SemiBold,
                            lines = 1,
                        )
                        Spacer(Modifier.width(6.dp))
                        Icons.down.Draw(p.mute, 10.dp)
                    }
                    Menu(menu, { menu = false }, if (menu) projectChoices(app, w) else emptyList())
                }
            val g = w?.commits?.tree
            if (g != null && g.repository) {
                Spacer(Modifier.width(6.dp))
                Tip(
                    tr("Branches", "Ветки") + "  " + keyName("B") + "  " + g.branch,
                    Modifier.weight(1f, fill = false),
                ) {
                    Row(
                        Modifier.press(round(7), p.panel, p.raise) { app.showBranches(true) }
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icons.branch.Draw(if (g.going != null) p.warn else p.ink, 13.dp)
                        Spacer(Modifier.width(7.dp))
                        Label(
                            g.branch.ifEmpty { tr("no branch", "без ветки") },
                            Modifier.weight(1f, fill = false).widthIn(max = 220.dp),
                            lines = 1,
                        )
                        val sides = arrows(g.ahead, g.behind)
                        if (sides.isNotEmpty())
                            Label(
                                sides,
                                Modifier.padding(start = 7.dp),
                                color = p.accent,
                                size = 12.sp,
                                lines = 1,
                            )
                        Spacer(Modifier.width(6.dp))
                        Icons.down.Draw(p.mute, 10.dp)
                    }
                }
            }
        }
        if (w != null && !w.talk && w.scope.gitEnabled) {
            Action(tr("Tasks", "Задачи"), Look.SOFT, small = true) { app.tasks.show(w) }
            Spacer(Modifier.width(8.dp))
        }
        if (w != null)
            Row(
                Modifier.weight(1f)
                    .press(round(8), p.panel, p.raise) { app.searchShown = true }
                    .padding(horizontal = 14.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Label(searchHint(app), Modifier.weight(1f), color = p.mute, lines = 1)
                Label(keyName("P"), color = p.mute, size = 12.sp)
            }
        Row(
            Modifier.padding(start = 8.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (w != null) PanelButtons(app, w)
            Action(if (app.settings.language == "ru") "RU" else "EN", Look.QUIET, small = true) {
                app.update { it.copy(language = if (it.language == "ru") "en" else "ru") }
            }
            ThemeMenu(app)
        }
    }
}

@Composable
private fun PanelButtons(app: App, w: Workspace) {
    app.live()
    val left = app.side != null
    val right = w.editor.visible
    val bottom = app.bottom != null
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        IconButton(
            Icons.panelLeft,
            (if (left) tr("Hide left panel", "Скрыть левую панель")
            else tr("Show left panel", "Показать левую панель")) + "  " + keyName("Shift+L"),
            active = left,
            glyph = 18,
        ) {
            app.toggleLeftPanel()
        }
        if (!w.talk)
            IconButton(
                Icons.panelBottom,
                if (bottom) tr("Hide bottom panel", "Скрыть нижнюю панель")
                else tr("Show bottom panel", "Показать нижнюю панель"),
                active = bottom,
                glyph = 18,
            ) {
                app.toggleBottom(app.panels.lastBottom)
            }
        IconButton(
            Icons.panelRight,
            (if (right) tr("Hide right panel", "Скрыть правую панель")
            else tr("Show right panel", "Показать правую панель")) + "  " + keyName("Shift+R"),
            active = right,
            glyph = 18,
        ) {
            app.toggleRightPanel(w)
        }
    }
    Spacer(Modifier.padding(horizontal = 8.dp).size(1.dp, 18.dp).background(c.line))
}

@Composable
private fun ThemeMenu(app: App) {
    var open by remember { mutableStateOf(false) }
    val current = Appearance.of(app.settings.theme)
    Box {
        IconButton(Icons.theme, tr("Theme", "Тема") + " · " + current.title) { open = true }
        if (open)
            Menu(
                true,
                { open = false },
                Appearance.entries.map { theme ->
                    Choice(theme.title, chosen = theme == current) {
                        app.update { it.copy(theme = theme.id) }
                    }
                },
                toRight = true,
                header = tr("Theme", "Тема"),
            )
    }
}

internal fun searchHint(app: App) =
    if (app.talking) tr("Command or chat", "Команда или чат")
    else tr("File, command or chat", "Файл, команда или чат")

/** An ordinary chat or work with the code of a project. */
@Composable
private fun ModeSwitch(app: App) {
    val p = c
    Row(Modifier.background(p.panel, round(8)).padding(2.dp)) {
        for ((chat, name, hint) in
            listOf(
                Triple(
                    true,
                    tr("Chat", "Чат"),
                    tr(
                        "Questions, texts, ideas: no project",
                        "Вопросы, тексты, идеи: без проекта",
                    ) + "  " + keyName("1"),
                ),
                Triple(
                    false,
                    tr("Code", "Код"),
                    tr("Work with the files of a project", "Работа с файлами проекта") +
                        "  " +
                        keyName("2"),
                ),
            )) Tip(hint) {
            val on = app.talking == chat
            Box(
                Modifier.press(
                        round(6),
                        if (on) p.soft else Color.Transparent,
                        if (on) p.soft else p.raise,
                    ) {
                        app.showTalk(chat)
                    }
                    .padding(horizontal = 12.dp, vertical = 3.dp)
            ) {
                Label(
                    name,
                    color = if (on) p.accent else p.mute,
                    weight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    lines = 1,
                )
            }
        }
    }
}

private fun projectChoices(app: App, w: Workspace?): List<Choice> {
    val now = w?.base
    val opened =
        app.projects.map { o ->
            Choice(
                o.displayName + if (o.answers.anyBusy) tr("  · working", "  · работает") else "",
                o.base.toString(),
                o === w,
            ) {
                app.openProject(o.base)
            }
        }
    val recent =
        app.settings.recent
            .mapNotNull(::projectPath)
            .filter { r -> r != now && app.projects.none { it.base == r } }
            .take(8)
            .map { r ->
                Choice(r.fileName?.toString() ?: r.toString(), r.toString()) { app.openProject(r) }
            }
    val close =
        if (w == null) emptyList()
        else listOf(Choice(tr("Close the project", "Закрыть проект")) { app.closeProject(w) })
    return listOf(
        Choice(tr("Clone repository…", "Клонировать репозиторий…")) { app.cloneShown = true },
        Choice(tr("Create project…", "Создать проект…")) { app.newProjectShown = true },
        Choice(tr("Open a folder…", "Открыть папку…"), keyName("O")) { app.chooseProject() },
    ) + opened + recent + close
}
