// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.common.tr
import yuphy.desktop.domain.settings.Settings
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Divider
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.Scroller
import yuphy.desktop.ui.kit.enterPanel
import yuphy.desktop.ui.kit.press
import yuphy.desktop.ui.kit.round
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.state.Page
import yuphy.desktop.ui.theme.c

private fun pageTitle(p: Page) =
    when (p) {
        Page.GENERAL -> tr("General", "Общие")
        Page.MODEL -> tr("Models", "Модели")
        Page.BB -> tr("bb servers", "Серверы bb")
        Page.TEAM -> tr("Team", "Команда")
        Page.AGENT -> tr("Agent", "Агент")
        Page.SKILLS -> tr("Skills", "Навыки")
        Page.MCP -> tr("MCP servers", "MCP-серверы")
        Page.COMMITS -> tr("Commits", "Коммиты")
        Page.ABOUT -> tr("About", "О программе")
    }

@Composable
internal fun SettingsDialog(app: App, page: Page, draft: SettingsDraft) {
    DisposableEffect(draft) {
        app.cancelSettings = draft::cancel
        onDispose {
            app.cancelSettings = null
            app.teamIssue = null
        }
    }
    LaunchedEffect(draft.connection.id) { draft.loadKey(draft.connection) }
    val focus = LocalFocusManager.current
    LaunchedEffect(Unit) {
        focus.clearFocus() // or the keys would go to the composer behind the dialog
        draft.loadMcp()
    }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable(
            remember { MutableInteractionSource() },
            null,
        ) {},
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.padding(24.dp)
                .enterPanel(Unit)
                .widthIn(max = 900.dp)
                .heightIn(max = 680.dp)
                .fillMaxSize()
                .background(c.panel, round(13))
                .border(1.dp, c.line, round(13))
        ) {
            Row(Modifier.weight(1f)) {
                PageList(page) { app.settingsPage = it }
                Box(Modifier.width(1.dp).fillMaxHeight().background(c.line))
                val scroll = key(page) { rememberScrollState() }
                Box(Modifier.weight(1f).fillMaxHeight().enterPanel(page, horizontal = true)) {
                    Column(
                        Modifier.fillMaxSize()
                            .verticalScroll(scroll)
                            .padding(horizontal = 24.dp, vertical = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        PageContent(app, page, draft)
                    }
                    Scroller(scroll)
                }
            }
            Divider()
            Row(
                Modifier.fillMaxWidth().padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Label(
                    if (draft.discarding)
                        tr("Discard unsaved changes?", "Отменить несохранённые изменения?")
                    else draft.problem ?: "",
                    Modifier.weight(1f).padding(start = 10.dp),
                    color = c.bad,
                    lines = 2,
                )
                if (draft.discarding) {
                    Action(tr("Discard", "Отменить правки")) { app.settingsPage = null }
                    Action(tr("Keep editing", "Продолжить ввод"), Look.MAIN) { draft.cancel() }
                } else {
                    Action(tr("Cancel", "Отмена")) { draft.cancel() }
                    Action(tr("Save", "Сохранить"), Look.MAIN) { draft.save() }
                }
            }
        }
    }
}

@Composable
private fun PageList(now: Page, open: (Page) -> Unit) =
    Column(
        Modifier.width(190.dp).fillMaxHeight().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Label(
            tr("Settings", "Настройки"),
            Modifier.padding(start = 10.dp, top = 6.dp, bottom = 10.dp),
            size = 16.sp,
            weight = FontWeight.SemiBold,
        )
        for (page in Page.entries) {
            val chosen = page == now
            Box(
                Modifier.fillMaxWidth()
                    .press(
                        round(8),
                        if (chosen) c.soft else Color.Transparent,
                        if (chosen) c.soft else c.raise,
                    ) {
                        open(page)
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Label(pageTitle(page), color = if (chosen) c.accent else c.ink)
            }
        }
    }

@Composable
private fun PageContent(app: App, page: Page, draft: SettingsDraft) {
    val settings = draft.settings
    fun change(new: Settings) {
        draft.settings = new
    }
    when (page) {
        Page.GENERAL -> GeneralPage(app, draft)
        Page.MODEL -> {
            MainModel(app, settings, ::change)
            ConnectionList(settings, draft.connection.id, draft::show, draft::copyKey, ::change)
            val one = draft.connection
            key(one.id) {
                ConnectionForm(
                    app,
                    settings,
                    one,
                    draft::change,
                    draft.keyOf(one),
                    { draft.setKey(one, it) },
                    draft::reloadKey,
                )
            }
        }
        Page.BB -> BbPage(app, settings, ::change)
        Page.TEAM -> TeamPage(app, settings, ::change)
        Page.AGENT -> AgentPage(settings, ::change)
        Page.SKILLS -> SkillsPage(app, settings, ::change)
        Page.MCP -> McpPage(app, draft.mcp) { draft.mcp = it }
        Page.COMMITS -> CommitsPage(app, settings, ::change)
        Page.ABOUT -> AboutPage(app)
    }
}
