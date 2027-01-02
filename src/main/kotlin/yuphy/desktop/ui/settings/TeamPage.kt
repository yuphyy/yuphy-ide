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
import yuphy.desktop.domain.settings.AgentTeam
import yuphy.desktop.domain.settings.Connection
import yuphy.desktop.domain.settings.Settings
import yuphy.desktop.domain.settings.TeamMember
import yuphy.desktop.domain.settings.forNewSlot
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Choice
import yuphy.desktop.ui.kit.Divider
import yuphy.desktop.ui.kit.Dropdown
import yuphy.desktop.ui.kit.Field
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.Note
import yuphy.desktop.ui.kit.Tick
import yuphy.desktop.ui.kit.WrapRow
import yuphy.desktop.ui.kit.press
import yuphy.desktop.ui.kit.round
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.c
import yuphy.engine.api.Role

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
    var selected by remember {
        mutableStateOf(app.teamIssue?.teamId ?: app.workspace?.selection?.teamId.orEmpty())
    }
    val teams = s.teams()
    val group = teams.firstOrNull { it.id == selected } ?: teams.first()
    Tick(s.team, tr("Work as a team in “Code”", "Работать командой в режиме «Код»")) { on ->
        change(
            if (on && s.members.isEmpty() && s.extraTeams.isEmpty())
                s.copy(team = true, members = AgentTeam.starter())
            else s.copy(team = on)
        )
    }
    Note(
        tr(
            "Choose a team below the message field. The chat model leads it. New chats start with the main team.",
            "Выбирайте команду под полем сообщения. Руководит модель чата. В новом чате выбрана основная команда.",
        )
    )
    yuphy.desktop.ui.agents.ProfilePane(app, app.workspace?.takeUnless { it.talk }?.base, null)
    fun addTeam(copy: Boolean) {
        val base = if (copy) group.title else tr("Team", "Команда")
        val title =
            generateSequence(2) { it + 1 }
                .map { "$base $it" }
                .first { name -> teams.none { it.title.equals(name, true) } }
        val next =
            if (copy) group.duplicate(title)
            else AgentTeam(Connection.newId(), title, AgentTeam.starter())
        change(now.withTeam(next))
        selected = next.id
    }
    WrapRow {
        Dropdown(
            group.title,
            {
                teams.map { t ->
                    Choice(
                        t.title,
                        t.members.filter { it.on }.joinToString { it.name },
                        t.id == group.id,
                    ) {
                        selected = t.id
                    }
                }
            },
            Modifier.width(224.dp),
            framed = true,
        )
        Action(tr("New team", "Новая команда"), Look.SOFT) { addTeam(false) }
        Action(tr("Copy team", "Копировать команду"), Look.OUTLINE) { addTeam(true) }
    }
    key(group.id) {
        TeamName(group, { change(now.withTeam(it)) }) {
            change(now.copy(extraTeams = now.extraTeams.filterNot { it.id == group.id }))
            selected = ""
        }
        Divider()
        TeamMembers(app, s, group) { change(now.withTeam(it)) }
    }
}

@Composable
private fun TeamName(group: AgentTeam, change: (AgentTeam) -> Unit, remove: () -> Unit) {
    var deleting by remember { mutableStateOf(false) }
    Item(
        if (group.id.isEmpty()) tr("Main team name", "Название основной команды")
        else tr("Team name", "Название команды")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Field(
                group.name,
                { change(group.copy(name = it.take(60))) },
                Modifier.weight(1f),
                group.title,
            )
            if (group.id.isNotEmpty() && !deleting)
                Action(tr("Remove team", "Удалить команду"), Look.QUIET) { deleting = true }
        }
        if (deleting) {
            Note(
                tr(
                    "Remove “${group.title}”? Its chats will continue without a team. Their history stays.",
                    "Удалить «${group.title}»? Её чаты продолжатся без команды. История сохранится.",
                )
            )
            WrapRow {
                Action(tr("Cancel", "Отмена")) { deleting = false }
                Action(tr("Remove team", "Удалить команду"), Look.SOFT) { remove() }
            }
        }
    }
}

@Composable
private fun TeamMembers(app: App, s: Settings, group: AgentTeam, change: (AgentTeam) -> Unit) {
    val now by rememberUpdatedState(group)
    var shown by remember {
        mutableStateOf(
            app.teamIssue?.takeIf { it.teamId == group.id }?.memberId
                ?: group.members.firstOrNull()?.id.orEmpty()
        )
    }
    val m = group.members.firstOrNull { it.id == shown } ?: group.members.firstOrNull()
    fun add(x: TeamMember) {
        val fresh = x.forNewSlot(now.members)
        change(now.copy(members = now.members + fresh))
        shown = fresh.id
    }
    fun set(x: TeamMember) = change(now.withMember(x))
    if (group.members.isNotEmpty()) MemberList(app, s, group, m?.id ?: "") { shown = it }
    if (m != null) key(m.id) { AvatarEditor(m, group, ::set) }
    AddMember { add(it.copy(name = freeName(now, it.name))) }
    if (group.members.any { it.on && it.kind == Role.REVIEW })
        Item(
            tr("How many times the work may be returned", "Сколько раз можно вернуть на доработку"),
            tr("After that the model of the chat decides what to do.", "Дальше решает модель чата."),
        ) {
            Pick(
                listOf("0", "1", "2", "3").map { it to it },
                group.returns.coerceIn(0, 3).toString(),
            ) {
                change(group.copy(returns = it.toInt()))
            }
        }
    else if (group.members.isNotEmpty())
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
                change(group.copy(members = group.members.filter { it.id != m.id }))
            }
        }
    }
}

@Composable
private fun MemberList(
    app: App,
    s: Settings,
    group: AgentTeam,
    shown: String,
    show: (String) -> Unit,
) =
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        for (x in group.members) Row(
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
            Portrait(x, Modifier.size(34.dp))
            Spacer(Modifier.width(10.dp))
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
private fun freeName(group: AgentTeam, name: String): String {
    val base = name.trim().replace(Regex(" \\d+$"), "")
    return generateSequence(1) { it + 1 }
        .map { if (it == 1) base else "$base $it" }
        .first { x -> group.members.none { it.name.trim().equals(x, true) } }
}

internal fun memberModel(app: App, s: Settings, m: TeamMember): String =
    if (m.connection.isEmpty()) tr("the model of the chat", "модель чата")
    else
        nameOfModel(app, s, m.connection, m.model)
            ?: tr("Connection unavailable", "Подключение недоступно")
