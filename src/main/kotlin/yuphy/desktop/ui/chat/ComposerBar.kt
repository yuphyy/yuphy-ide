// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.chat

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import yuphy.desktop.application.chat.ModelChoice
import yuphy.desktop.application.editor.aroundPicker
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.tr
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Choice
import yuphy.desktop.ui.kit.Dropdown
import yuphy.desktop.ui.kit.IconButton
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.state.Page
import yuphy.desktop.ui.system.FileDialogs
import yuphy.desktop.ui.theme.Icons

/** Models of the user first, then every server of bb with its agents. */
fun choices(models: List<ModelChoice>, use: (ModelChoice) -> Unit): List<Choice> {
    val out = ArrayList<Choice>()
    val servers = models.map { it.group }.filter { it.isNotEmpty() }.groupingBy { it }.eachCount()
    var last = ""
    for (m in models) {
        // a server that offers nothing more than itself needs no title
        if (m.group != last && m.group.isNotEmpty() && (servers[m.group] ?: 0) > 1)
            out.add(Choice(m.group, head = true) {})
        last = m.group
        val whole = m.group.isNotEmpty() && m.model.isEmpty() && (servers[m.group] ?: 0) > 1
        val hint =
            when {
                m.group.isNotEmpty() && servers.size > 1 -> m.group
                whole || m.hint == m.label -> ""
                else -> m.hint
            }
        out.add(
            Choice(
                if (whole) tr("As set in bb", "Как настроено в bb") else m.label,
                listOf(if (m.main && models.size > 1) tr("main", "основная") else "", hint)
                    .filter { it.isNotEmpty() }
                    .joinToString(" · "),
                m.chosen,
            ) {
                use(m)
            }
        )
    }
    return out
}

/** What goes under the text: who answers, what it may do, and the button that sends. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ComposerBar(
    app: App,
    w: Workspace,
    ready: Boolean,
    canSteer: Boolean,
    submit: () -> Unit,
    queue: () -> Unit,
    steer: () -> Unit,
) {
    app.live()
    val server = w.selection.bb
    Row(verticalAlignment = Alignment.CenterVertically) {
        // in a narrow chat the choices go to the second line
        FlowRow(Modifier.weight(1f), itemVerticalAlignment = Alignment.CenterVertically) {
            app.live()
            AttachButton(app, w)
            if (w.selection.configured) {
                ModelMenu(app, w)
                ThinkingMenu(app, w)
            }
            AccessMenu(app, w)
            if (w.scope.taskId != null)
                Action(tr("Shared context", "Общий контекст"), Look.QUIET, small = true) {
                    app.sharing.show(w)
                }
            if (w.selection.teams.isNotEmpty() && server?.mirror != false) TeamMenu(app, w)
            val servers = w.mcpServers ?: 0
            if (w.scope.taskId != null)
                Action(tr("Local MCP", "Локальный MCP"), Look.QUIET, small = true) {
                    w.taskPages.show()
                }
            else if (servers > 0 && server == null)
                Action("$servers MCP", Look.QUIET, small = true) { app.settingsPage = Page.MCP }
        }
        if (!w.answers.busy && ready) {
            Action(tr("Queue", "В очередь"), Look.QUIET, onClick = queue)
            Spacer(Modifier.width(4.dp))
        }
        if (w.answers.busy) {
            if (canSteer) {
                Action(tr("Steer", "Уточнить"), Look.SOFT, onClick = steer)
                Spacer(Modifier.width(6.dp))
            }
            Action(tr("Stop", "Остановить"), Look.OUTLINE) { w.answers.stop() }
            Spacer(Modifier.width(6.dp))
        }
        if (!w.answers.busy || ready)
            Action(
                if (w.answers.busy) tr("Queue", "В очередь") else tr("Send", "Отправить"),
                Look.MAIN,
                enabled = ready,
                onClick = submit,
            )
    }
}

@Composable
private fun AttachButton(app: App, w: Workspace) =
    IconButton(Icons.attach, tr("Attach files", "Прикрепить файлы"), size = 28) {
        w.editor.aroundPicker(
            {
                if (app.workspace === w) {
                    val files =
                        FileDialogs(app.window).files(tr("Attach files", "Прикрепить файлы"))
                    if (files.isNotEmpty() && app.workspace === w) w.draft.attach(files)
                }
            },
            w::filesChanged,
        )
        app.focusComposer()
    }

@Composable
private fun ModelMenu(app: App, w: Workspace) {
    app.live()
    val models = w.selection.models()
    Dropdown(
        (models.firstOrNull { it.chosen } ?: models.firstOrNull())?.label ?: "",
        { choices(models) { w.selection.use(it) } + modelCommands(app, w, models) },
        above = true,
        header = tr("Who answers", "Кто отвечает"),
    )
}

/** What stands under the models in their menu. */
private fun modelCommands(app: App, w: Workspace, models: List<ModelChoice>): List<Choice> =
    buildList {
        if (!w.selection.isMain && models.size > 1) {
            val name = models.firstOrNull { it.chosen }?.label ?: ""
            add(
                Choice(
                    tr("Make it the main one", "Сделать основной"),
                    tr("New chats will begin with ", "Новые чаты будут начинаться с ") + name,
                ) {
                    app.makeMain(w.selection.now)
                }
            )
        }
        add(
            Choice(tr("Add or change models…", "Добавить или изменить модели…")) {
                app.settingsPage = Page.MODEL
            }
        )
        val cli = w.selection.connection
        if (w.selection.bb == null && cli.codex) {
            val lookup = app.codexModels
            add(
                Choice(
                    if (lookup.busy)
                        tr("Stop loading Codex models", "Остановить загрузку моделей Codex")
                    else tr("Refresh Codex CLI models", "Обновить модели Codex CLI"),
                    tr("No prompt sent", "Без запроса к модели"),
                ) {
                    if (lookup.busy) lookup.stop() else lookup.refresh(cli)
                }
            )
        }
        val servers = app.settings.bb
        add(
            Choice(
                if (servers.isEmpty()) tr("Connect a bb server…", "Подключить сервер bb…")
                else tr("Set up bb…", "Настроить bb…")
            ) {
                app.settingsPage = Page.BB
            }
        )
        if (servers.any { it.ready }) {
            val reading = servers.any { app.bbModels.busy(it) }
            val problem =
                servers.firstNotNullOfOrNull { app.bbModels.problem(it) }?.lineSequence()?.first()
                    ?: ""
            add(
                Choice(
                    if (reading) tr("Reading the models of bb…", "Читаю модели bb…")
                    else tr("Read the models of bb again", "Обновить модели bb"),
                    problem,
                ) {
                    app.refreshModels(true)
                }
            )
        }
    }

@Composable
private fun ThinkingMenu(app: App, w: Workspace) {
    app.live()
    val levels = w.selection.efforts()
    val codex = w.selection.bb == null && w.selection.connection.codex
    if (levels.isEmpty() || levels.size < 2 && !(codex && w.selection.effort.isNotBlank())) return
    val now =
        levels.firstOrNull { it.value() == w.selection.effort } ?: if (codex) null else levels[0]
    Dropdown(
        now?.label() ?: tr("Choose level", "Выберите уровень"),
        {
            levels.map { e ->
                Choice(e.label(), "", e === now) { w.selection.choose(effort = e.value()) }
            }
        },
        above = true,
        header = tr("Thinking", "Размышление"),
    )
}

@Composable
private fun TeamMenu(app: App, w: Workspace) {
    app.live()
    val teams = w.selection.teams
    val current = teams.firstOrNull { it.id == w.selection.teamId }
    val alone = w.selection.alone || current == null || w.selection.team.isEmpty()
    Dropdown(
        if (alone) tr("Alone", "Без команды") else requireNotNull(current).title,
        {
            teams.map { group ->
                val names = group.members.filter { it.on }.joinToString { it.name }
                Choice(
                    group.title,
                    names.ifEmpty {
                        tr(
                            "No active agents. Set up this team.",
                            "Нет активных агентов. Настройте команду.",
                        )
                    },
                    !alone && current.id == group.id,
                ) {
                    w.selection.useTeam(group.id)
                    if (names.isEmpty()) app.settingsPage = Page.TEAM
                }
            } +
                listOf(
                    Choice(
                        tr("Alone", "Без команды"),
                        tr(
                            "One agent does everything, it takes fewer tokens",
                            "Всё делает один агент, токенов уходит меньше",
                        ),
                        alone,
                    ) {
                        w.selection.workAlone(true)
                    },
                    Choice(tr("Manage teams…", "Настроить команды…")) {
                        app.settingsPage = Page.TEAM
                    },
                )
        },
        above = true,
        header = tr("Who works", "Кто работает"),
    )
}
