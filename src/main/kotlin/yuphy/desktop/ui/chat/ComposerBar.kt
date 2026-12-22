package yuphy.desktop.ui.chat

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import yuphy.desktop.application.chat.ModelChoice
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
import yuphy.engine.api.Access

/** Models of the user first, then every server of bb with its agents. */
fun choices(models: List<ModelChoice>, use: (ModelChoice) -> Unit): List<Choice> {
    val out = ArrayList<Choice>()
    val servers = models.map { it.group }.filter { it.isNotEmpty() }.distinct()
    var last = ""
    for (m in models) {
        // a server that offers nothing more than itself needs no title
        if (m.group != last && m.group.isNotEmpty() && models.count { it.group == m.group } > 1)
            out.add(Choice(m.group, head = true) {})
        last = m.group
        val whole =
            m.group.isNotEmpty() && m.model.isEmpty() && models.count { it.group == m.group } > 1
        val hint = if (whole && servers.size == 1 || m.hint == m.label) "" else m.hint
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
internal fun ComposerBar(app: App, w: Workspace, ready: Boolean, submit: () -> Unit) {
    app.live()
    val server = w.selection.bb
    // bb has its own helpers and tools; with its own project it has its own rights as well
    val rights = server?.mirror != false
    Row(verticalAlignment = Alignment.CenterVertically) {
        // in a narrow chat the choices go to the second line
        FlowRow(Modifier.weight(1f), itemVerticalAlignment = Alignment.CenterVertically) {
            app.live()
            AttachButton(app, w)
            if (w.selection.configured) {
                ModelMenu(app, w)
                ThinkingMenu(w)
            }
            if (!w.talk && rights) AccessMenu(app, w)
            if (w.selection.team.isNotEmpty() && rights) TeamMenu(app, w)
            val servers = w.mcpServers ?: 0
            if (servers > 0 && server == null)
                Action("$servers MCP", Look.QUIET, small = true) { app.settingsPage = Page.MCP }
        }
        if (w.answers.busy) {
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
        val files = FileDialogs(app.window).files(tr("Attach files", "Прикрепить файлы"))
        if (files.isNotEmpty()) w.draft.attach(files)
        app.focusComposer()
    }

@Composable
private fun ModelMenu(app: App, w: Workspace) {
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
private fun ThinkingMenu(w: Workspace) {
    val levels = w.selection.efforts()
    if (levels.size < 2) return
    val now = levels.firstOrNull { it.value() == w.selection.effort } ?: levels[0]
    Dropdown(
        now.label(),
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
private fun AccessMenu(app: App, w: Workspace) {
    val top = app.settings.config().access()
    val now = Access.of(w.selection.access)?.atMost(top) ?: top
    Dropdown(
        accessShort(now),
        {
            Access.entries
                .filter { it <= top }
                .map { a ->
                    Choice(accessName(a), accessHint(a), a == now) {
                        w.selection.choose(access = a.id())
                    }
                }
        },
        above = true,
        header = tr("What the agent may do", "Что можно агенту"),
    )
}

@Composable
private fun TeamMenu(app: App, w: Workspace) {
    val team = w.selection.team
    Dropdown(
        if (w.selection.alone) tr("Alone", "Без команды") else tr("Team", "С командой"),
        {
            listOf(
                Choice(
                    tr("Team", "С командой"),
                    tr("Large tasks may be given to: ", "Крупные задачи может поручить: ") +
                        team.joinToString(),
                    !w.selection.alone,
                ) {
                    w.selection.workAlone(false)
                },
                Choice(
                    tr("Alone", "Без команды"),
                    tr(
                        "One agent does everything, it takes fewer tokens",
                        "Всё делает один агент, токенов уходит меньше",
                    ),
                    w.selection.alone,
                ) {
                    w.selection.workAlone(true)
                },
                Choice(tr("Set up the team…", "Настроить команду…")) {
                    app.settingsPage = Page.TEAM
                },
            )
        },
        above = true,
        header = tr("Who works", "Кто работает"),
    )
}
