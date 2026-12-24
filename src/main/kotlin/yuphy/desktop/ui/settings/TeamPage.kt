// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.common.tr
import yuphy.desktop.domain.settings.Connection
import yuphy.desktop.domain.settings.Settings
import yuphy.desktop.domain.settings.TeamMember
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Choice
import yuphy.desktop.ui.kit.Divider
import yuphy.desktop.ui.kit.Dropdown
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Note
import yuphy.desktop.ui.kit.Tick
import yuphy.desktop.ui.kit.WrapRow
import yuphy.desktop.ui.kit.press
import yuphy.desktop.ui.kit.round
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.c
import yuphy.engine.api.Role
import yuphy.engine.file.SkippedFolders

internal fun kindName(kind: String) =
    when (kind) {
        Role.WORK -> tr("Writes code", "Пишет код")
        Role.REVIEW -> tr("Checks", "Проверяет")
        else -> tr("Searches", "Ищет")
    }

/** Agents the model of a chat may give tasks to. */
@Composable
internal fun TeamPage(app: App, s: Settings, change: (Settings) -> Unit) {
    val now by rememberUpdatedState(s)
    var shown by remember { mutableStateOf(s.members.firstOrNull()?.id ?: "") }
    val m = s.members.firstOrNull { it.id == shown } ?: s.members.firstOrNull()
    fun add(x: TeamMember) {
        change(now.copy(members = now.members + x))
        shown = x.id
    }
    fun set(x: TeamMember) =
        change(now.copy(members = now.members.map { if (it.id == x.id) x else it }))

    Tick(s.team, tr("Work as a team in “Code”", "Работать командой в режиме «Код»")) { on ->
        change(
            if (on && s.members.isEmpty())
                s.copy(
                    team = true,
                    members = listOf(TeamMember.preset(Role.WORK), TeamMember.preset(Role.REVIEW)),
                )
            else s.copy(team = on)
        )
    }
    Note(
        tr(
            "The model of the chat leads, also when it is an agent of bb: it talks to you, sets the tasks and gives the work to the agents below. Itself it only answers questions and corrects a line or two. The work goes from one to another through ${SkippedFolders.TASKS}/<task>/CONTEXT.md in the folder of the project; git does not see these files.",
            "Модель чата главная, даже если это агент bb: она говорит с вами, ставит задачи и раздаёт работу агентам ниже. Сама только отвечает на вопросы и правит строчку-другую. Работу они передают друг другу через ${SkippedFolders.TASKS}/<задача>/CONTEXT.md в папке проекта, git эти файлы не видит.",
        )
    )
    if (s.members.isNotEmpty()) MemberList(app, s, m?.id ?: "") { shown = it }
    AddMember { add(it.copy(name = freeName(now, it.name))) }
    if (s.members.any { it.on && it.kind == Role.REVIEW })
        Item(
            tr("How many times the work may be returned", "Сколько раз можно вернуть на доработку"),
            tr("After that the model of the chat decides what to do.", "Дальше решает модель чата."),
        ) {
            Pick(listOf("0", "1", "2", "3").map { it to it }, s.returns.coerceIn(0, 3).toString()) {
                change(s.copy(returns = it.toInt()))
            }
        }
    else if (s.members.isNotEmpty())
        Note(
            tr(
                "There is no reviewer: the model of the chat looks at the work itself.",
                "Ревьюера нет: работу посмотрит сама модель чата.",
            )
        )
    if (m != null) {
        Divider()
        key(m.id) { MemberForm(app, s, m, ::set) }
        WrapRow {
            Action(tr("Copy", "Копировать")) {
                add(m.copy(id = Connection.newId(), name = freeName(now, m.name)))
            }
            Action(tr("Remove", "Удалить")) {
                change(s.copy(members = s.members.filter { it.id != m.id }))
            }
        }
    }
}

@Composable
private fun MemberList(app: App, s: Settings, shown: String, show: (String) -> Unit) =
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        for (x in s.members) Row(
            Modifier.fillMaxWidth()
                .press(
                    round(8),
                    if (x.id == shown) c.soft else Color.Transparent,
                    if (x.id == shown) c.soft else c.raise,
                ) {
                    show(x.id)
                }
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Label(
                    x.name.ifBlank { tr("No name", "Без имени") },
                    color = if (x.id == shown) c.accent else c.ink,
                    weight = FontWeight.Medium,
                    lines = 1,
                )
                Label(
                    kindName(x.kind) + " · " + memberModel(app, s, x),
                    color = c.mute,
                    size = 12.sp,
                    lines = 1,
                )
            }
            if (!x.on) Note(tr("off", "выключен"), Modifier.padding(start = 10.dp))
        }
    }

@Composable
private fun AddMember(add: (TeamMember) -> Unit) =
    Dropdown(
        tr("Add an agent", "Добавить агента"),
        {
            listOf(
                Choice(
                    tr("Developer", "Исполнитель"),
                    tr("Changes files and runs commands", "Меняет файлы и запускает команды"),
                ) {
                    add(TeamMember.preset(Role.WORK))
                },
                Choice(
                    tr("Reviewer", "Ревьюер"),
                    tr(
                        "Accepts the work or returns it for corrections",
                        "Принимает работу или возвращает на доработку",
                    ),
                ) {
                    add(TeamMember.preset(Role.REVIEW))
                },
                Choice(
                    tr("Scout", "Разведчик"),
                    tr(
                        "Searches the project and answers, changes nothing",
                        "Ищет в проекте и отвечает, ничего не меняет",
                    ),
                ) {
                    add(TeamMember.preset(Role.HELP))
                },
            )
        },
        Modifier.width(240.dp),
        framed = true,
    )

/** "Developer", "Developer 2" */
private fun freeName(s: Settings, name: String): String {
    val base = name.trim().replace(Regex(" \\d+$"), "")
    return generateSequence(1) { it + 1 }
        .map { if (it == 1) base else "$base $it" }
        .first { x -> s.members.none { it.name.trim().equals(x, true) } }
}

internal fun memberModel(app: App, s: Settings, m: TeamMember): String =
    nameOfModel(app, s, m.connection, m.model) ?: tr("the model of the chat", "модель чата")
