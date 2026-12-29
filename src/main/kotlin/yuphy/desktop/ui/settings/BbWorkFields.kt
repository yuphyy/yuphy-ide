// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import yuphy.desktop.application.bb.ServerOptions
import yuphy.desktop.common.tr
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.ui.chat.modeName
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Choice
import yuphy.desktop.ui.kit.Dropdown
import yuphy.desktop.ui.kit.Field
import yuphy.desktop.ui.kit.Menu
import yuphy.desktop.ui.kit.Note
import yuphy.desktop.ui.kit.Tick
import yuphy.desktop.ui.theme.c

/** Who works on the server and with what. */
@Composable
internal fun BbWorkFields(server: BbServer, check: BbServerCheck, change: (BbServer) -> Unit) {
    val options = check.options
    val hint =
        if (options == null)
            tr(
                "The lists fill after the check of the connection.",
                "Списки появятся после проверки подключения.",
            )
        else ""
    AgentField(server, options, hint, change)
    if (server.agent.isNotEmpty()) ModelField(server, check, change)
    MachineField(server, options, change)
    Item(
        tr("What it works with", "С чем работает"),
        if (server.mirror && options.worksHere(server))
            tr(
                "The agent works right in the folder of the project you have open. What it may do is chosen under the text of a chat.",
                "Агент работает прямо в папке открытого у вас проекта. Что ему можно, выбирается под полем ввода.",
            )
        else if (server.mirror)
            tr(
                "Like any model: the agent gets a copy of the project you have open, and its changes, branches and commits come right to you. What it may do is chosen under the text of a chat.",
                "Как любая модель: агент получает копию открытого у вас проекта, а его правки, ветки и коммиты приходят прямо к вам. Что ему можно, выбирается под полем ввода.",
            )
        else
            tr(
                "The agent takes the code from the git server, works in a project of bb and in its own branch. You take the result with a button.",
                "Агент берёт код с сервера git, работает в проекте bb и в своей ветке. Готовое вы забираете кнопкой.",
            ),
    ) {
        Pick(
            listOf(
                "here" to tr("With what is open here", "С тем, что открыто здесь"),
                "bb" to tr("With a project of bb", "С проектом bb"),
            ),
            if (server.mirror) "here" else "bb",
        ) {
            change(server.copy(mirror = it == "here"))
        }
    }
    if (!server.mirror) OwnProjectFields(server, options, hint, change)
    else if (options != null && options.machines.none { it.here }) WithoutCopyHint()
}

/** The agent of the chosen computer sees the files here itself. */
private fun ServerOptions?.worksHere(server: BbServer) =
    this?.machines?.any { it.here && it.id == server.machine } == true

@Composable
private fun WithoutCopyHint() =
    Note(
        tr(
            "The agent can also work without a copy, right in the folder on this computer. Add the computer to bb: Settings → Machines → Add machine, and run the command from there here. Then check the connection again and choose this computer above. Claude Code or Codex must be installed and signed in here.",
            "Агент может работать и без копии, прямо в папке на этом компьютере. Добавьте компьютер в bb: Settings → Machines → Add machine, и запустите здесь команду оттуда. Потом снова проверьте подключение и выберите этот компьютер выше. Claude Code или Codex должен быть установлен здесь, и в него нужно войти.",
        )
    )

@Composable
private fun AgentField(
    server: BbServer,
    options: ServerOptions?,
    hint: String,
    change: (BbServer) -> Unit,
) {
    Item(tr("Agent", "Агент"), hint) {
        val auto = tr("As set in bb", "Как настроено в bb")
        Dropdown(
            if (server.agent.isEmpty()) auto else server.agentName.ifEmpty { server.agent },
            {
                listOf(
                    Choice(auto, "", server.agent.isEmpty()) {
                        change(server.copy(agent = "", agentName = "", model = ""))
                    }
                ) +
                    (options?.agents ?: emptyList()).map { (id, name) ->
                        Choice(name, "", id == server.agent) {
                            change(server.copy(agent = id, agentName = name, model = ""))
                        }
                    }
            },
            Modifier.fillMaxWidth(),
            framed = true,
        )
    }
}

@Composable
private fun ModelField(server: BbServer, check: BbServerCheck, change: (BbServer) -> Unit) {
    Item(tr("Model", "Модель")) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Field(
                server.model,
                { change(server.copy(model = it)) },
                Modifier.weight(1f),
                tr("as set in bb", "как настроено в bb"),
                code = true,
            )
            Box {
                Action(
                    tr("Choose from the list", "Выбрать из списка"),
                    enabled = !check.busy && server.ready,
                ) {
                    check.loadModels()
                }
                val list = check.models ?: emptyList()
                Menu(
                    list.isNotEmpty(),
                    { check.closeModels() },
                    list.map { (id, name) ->
                        Choice(
                            name.ifEmpty { id },
                            if (name == id) "" else id,
                            id == server.model,
                        ) {
                            change(server.copy(model = id))
                        }
                    },
                    toRight = true,
                )
            }
        }
    }
}

@Composable
internal fun MachineField(server: BbServer, options: ServerOptions?, change: (BbServer) -> Unit) {
    if (options?.machines.isNullOrEmpty() && server.machine.isEmpty()) return
    Item(
        tr("Computer", "Компьютер"),
        tr("Where the agent of bb works.", "На нём работает агент bb."),
    ) {
        val auto = tr("The one the server stands on", "Тот, на котором стоит сервер")
        Dropdown(
            if (server.machine.isEmpty()) auto
            else
                listOf(server.machineName, server.machine)
                    .filter(String::isNotBlank)
                    .joinToString(" · "),
            {
                listOf(
                    Choice(auto, "", server.machine.isEmpty()) {
                        change(server.copy(machine = "", machineName = ""))
                    }
                ) +
                    (options?.machines ?: emptyList()).map { x ->
                        Choice(
                            x.name,
                            listOfNotNull(
                                    x.id,
                                    tr("this one, no copy is needed", "этот, копия не нужна")
                                        .takeIf { x.here },
                                    tr("not connected", "не на связи").takeIf { !x.connected },
                                )
                                .joinToString(", "),
                            x.id == server.machine,
                        ) {
                            change(server.copy(machine = x.id, machineName = x.name))
                        }
                    }
            },
            Modifier.fillMaxWidth(),
            framed = true,
        )
    }
}

/** The agent works in a project of bb and not with what is open here. */
@Composable
private fun OwnProjectFields(
    server: BbServer,
    options: ServerOptions?,
    hint: String,
    change: (BbServer) -> Unit,
) {
    Item(tr("Project", "Проект"), hint) {
        val auto =
            tr(
                "The one that is open here, by its git address",
                "Тот, что открыт здесь, по адресу git",
            )
        Dropdown(
            if (server.project.isEmpty()) auto else server.projectName.ifEmpty { server.project },
            {
                listOf(
                    Choice(
                        auto,
                        tr(
                            "One setting for all your projects",
                            "Одна настройка на все ваши проекты",
                        ),
                        server.project.isEmpty(),
                    ) {
                        change(server.copy(project = "", projectName = ""))
                    }
                ) +
                    (options?.projects ?: emptyList()).map { x ->
                        Choice(x.name, x.git.ifEmpty { x.path }, x.id == server.project) {
                            change(server.copy(project = x.id, projectName = x.name))
                        }
                    }
            },
            Modifier.fillMaxWidth(),
            framed = true,
        )
    }
    Item(
        tr("What the agent may do", "Что можно агенту"),
        tr("Its questions come into the chat.", "Его вопросы приходят в чат."),
    ) {
        Dropdown(
            modeName(server.mode),
            {
                BbServer.MODES.map { x ->
                    Choice(modeName(x), chosen = x == server.mode) { change(server.copy(mode = x)) }
                }
            },
            Modifier.fillMaxWidth(),
            framed = true,
        )
    }
    Tick(
        server.separate,
        tr(
            "Every task gets its own copy of the code and its own branch",
            "Каждой задаче – своя копия кода и своя ветка",
        ),
    ) {
        change(server.copy(separate = it))
    }
    if (!server.separate)
        Note(
            tr(
                "The agent works right in the folder of the project on the server: tasks may get in each other's way.",
                "Агент работает прямо в папке проекта на сервере: задачи могут мешать друг другу.",
            ),
            color = c.warn,
        )
}
