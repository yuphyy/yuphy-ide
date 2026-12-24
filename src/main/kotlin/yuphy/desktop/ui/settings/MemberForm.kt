// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import java.io.IOException
import java.nio.file.Path
import yuphy.desktop.common.tr
import yuphy.desktop.domain.settings.Settings
import yuphy.desktop.domain.settings.TeamMember
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Choice
import yuphy.desktop.ui.kit.Dropdown
import yuphy.desktop.ui.kit.Field
import yuphy.desktop.ui.kit.Note
import yuphy.desktop.ui.kit.Tick
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.system.FileDialogs
import yuphy.engine.api.Role
import yuphy.engine.document.FileText

/** One agent of the team: what it does, with which model and by which instructions. */
@Composable
internal fun MemberForm(app: App, s: Settings, m: TeamMember, change: (TeamMember) -> Unit) {
    Item(tr("Name", "Имя")) {
        Field(m.name, { change(m.copy(name = it.take(40))) }, Modifier.fillMaxWidth())
    }
    Item(
        tr("What it does", "Что делает"),
        when (m.kind) {
            Role.WORK ->
                tr(
                    "Changes files and runs commands. Your permissions hold for it too.",
                    "Меняет файлы и запускает команды. Ваши разрешения действуют и на него.",
                )
            Role.REVIEW ->
                tr(
                    "Gets the task, the changes and the result of the commands, not the thoughts of the one who worked. The program calls it by itself.",
                    "Получает задачу, изменения и итоги команд, но не рассуждения исполнителя. Программа зовёт его сама.",
                )
            else ->
                tr(
                    "Reads and searches, changes nothing. Good for a cheap fast model.",
                    "Читает и ищет, ничего не меняет. Подойдёт дешёвая быстрая модель.",
                )
        },
    ) {
        Pick(listOf(Role.WORK, Role.REVIEW, Role.HELP).map { it to kindName(it) }, m.kind) {
            change(m.copy(kind = it))
        }
    }
    MemberModel(app, s, m, change)
    if (m.kind != Role.REVIEW)
        Item(
            tr("When to call it", "Когда звать"),
            tr(
                "The model of the chat chooses an agent by this description.",
                "По этому описанию модель чата выбирает, кому поручить.",
            ),
        ) {
            Field(m.purpose, { change(m.copy(purpose = it)) }, Modifier.fillMaxWidth(), lines = 2)
        }
    Instructions(app, m, change)
    Tick(m.on, tr("Takes part in the work", "Участвует в работе")) { change(m.copy(on = it)) }
}

@Composable
private fun MemberModel(app: App, s: Settings, m: TeamMember, change: (TeamMember) -> Unit) {
    val now by rememberUpdatedState(m)
    val of = s.connections().firstOrNull { it.id == m.connection }
    val far = s.bb.firstOrNull { it.id == m.connection }
    Item(
        tr("Model", "Модель"),
        if (far != null)
            tr(
                "An agent of bb gets a copy of the project, and its changes come back before the next one begins. It spends the limits of bb.",
                "Агент bb получает копию проекта, а его правки возвращаются до того, как начнёт следующий. Он тратит лимиты bb.",
            )
        else if (s.more.isEmpty() && s.bb.isEmpty())
            tr(
                "Add more models on the page “Models”.",
                "Другие модели добавляются на странице «Модели».",
            )
        else "",
    ) {
        Dropdown(
            memberModel(app, s, m),
            {
                listOf(
                    Choice(
                        tr("the model of the chat", "модель чата"),
                        tr("The one chosen under the text", "Та, что выбрана под полем ввода"),
                        of == null && far == null,
                    ) {
                        change(now.copy(connection = "", model = "", effort = ""))
                    }
                ) +
                    allModels(app, s, m.connection, m.model) { place, model ->
                        change(now.copy(connection = place, model = model, effort = ""))
                    }
            },
            Modifier.fillMaxWidth(),
            framed = true,
        )
    }
    ThinkingLevel(app, s, m.connection, m.model, m.effort) { change(now.copy(effort = it)) }
    if (far?.mirror == false)
        Note(
            tr(
                "This server is set to work with its own projects, but a member of the team always gets a copy of the one that is open here.",
                "Этот сервер настроен на свои проекты, но участник команды всегда получает копию того, что открыт здесь.",
            )
        )
}

@Composable
private fun Instructions(app: App, m: TeamMember, change: (TeamMember) -> Unit) {
    var said by remember { mutableStateOf<Verdict?>(null) }
    Item(
        tr("Instructions: its own AGENTS.md", "Указания: его собственный AGENTS.md"),
        tr(
            "AGENTS.md of the project goes to every agent. Here is only what concerns this one.",
            "AGENTS.md проекта получают все. Здесь только то, что касается этого агента.",
        ),
    ) {
        Field(
            m.instructions,
            { change(m.copy(instructions = it)) },
            Modifier.fillMaxWidth(),
            lines = 9,
        )
    }
    Action(tr("Take from a file…", "Взять из файла…"), small = true) {
        val f =
            FileDialogs(app.window)
                .files(tr("Choose a file with instructions", "Выберите файл с указаниями"), ".md")
                .firstOrNull()
        if (f != null) said = readInstructions(f) { change(m.copy(instructions = it)) }
    }
    Said(said)
}

/** Returns what is wrong with the file, or null. */
private fun readInstructions(file: Path, use: (String) -> Unit): Verdict? =
    try {
        val text = FileText.read(file)
        if (text == null || text.length > 32_000)
            Verdict(
                tr(
                    "The file must be a text up to 32,000 characters.",
                    "Нужен текстовый файл до 32 000 знаков.",
                ),
                false,
            )
        else {
            use(text.trim())
            null
        }
    } catch (e: IOException) {
        Verdict(e.message ?: "", false)
    }
