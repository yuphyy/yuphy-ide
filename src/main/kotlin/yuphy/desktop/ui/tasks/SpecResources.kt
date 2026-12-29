// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.text.font.FontWeight
import yuphy.desktop.application.project.*
import yuphy.desktop.application.spec.*
import yuphy.desktop.common.tr
import yuphy.desktop.domain.spec.*
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.*
import yuphy.desktop.ui.system.FileDialogs
import yuphy.desktop.ui.theme.c

@Composable
internal fun RolePreview(outline: Outline) {
    var show by remember { mutableStateOf<Audience?>(null) }
    WrapRow {
        for (role in listOf(Audience.WORK, Audience.REVIEW)) {
            val data = outline.resources.filter { it.audience.includes(role == Audience.REVIEW) }
            Action(
                role.label() + " · " + data.size,
                if (show == role) Look.MAIN else Look.SOFT,
                small = true,
            ) {
                show = if (show == role) null else role
            }
        }
        Note(
            tr(
                "Both receive the specification. Expand each role to inspect its additional materials.",
                "Обе роли получат ТЗ. Раскройте роль, чтобы увидеть дополнительные материалы.",
            )
        )
    }
    show?.let { role ->
        outline.resources
            .filter { it.audience.includes(role == Audience.REVIEW) }
            .forEach {
                Card(c.line) {
                    Label(it.name, weight = FontWeight.SemiBold)
                    Label(it.text)
                }
            }
    }
}

@Composable
internal fun Assignments(editor: SpecEditor) {
    val data = editor.outline
    val settings = editor.app.settings
    val reviewers = editor.choices
    val models = reviewers.workers(data.worker)
    val teams =
        mapOf("" to tr("Chat team", "Команда чата"), "alone" to tr("Solo", "Без команды")) +
            settings.teams().filter { settings.team }.associate { "team-" + it.id to it.title }
    val targets = mapOf("" to tr("Inherit from chat", "Наследовать из чата")) + models
    val choices =
        mapOf("" to tr("Select at review", "Выбрать при ревью")) +
            reviewers.forMenu(data.reviewer).associate { it.key to it.label }
    WrapRow {
        SelectSpec(
            if (data.worker.isEmpty()) targets.getValue("")
            else
                Audience.WORK.label() +
                    " · " +
                    (targets[data.worker] ?: tr("Unavailable", "Недоступно")),
            targets.keys.toList(),
            { targets.getValue(it) },
            selected = data.worker,
        ) {
            editor.set(data.copy(worker = it))
        }
        SelectSpec(
            teams[data.team] ?: tr("Team unavailable", "Команда недоступна"),
            teams.keys.toList(),
            { teams.getValue(it) },
            selected = data.team,
        ) { key ->
            val retained = data.resources.filterNot { it.inherited.startsWith("team-") }
            val extra =
                editor.presets.profiles[key].orEmpty().filter { r ->
                    r.name !in data.disabled && retained.none { it.skill && it.name == r.name }
                }
            editor.set(data.copy(team = key, resources = retained + extra))
        }
        SelectSpec(
            choices[data.reviewer] ?: tr("Reviewer unavailable", "Ревьюер недоступен"),
            choices.keys.toList(),
            { choices.getValue(it) },
            selected = data.reviewer,
        ) {
            editor.set(data.copy(reviewer = it))
        }
    }
    if (data.worker !in targets) return
    Note(
        if (data.worker.isEmpty())
            tr(
                "Opening a chat keeps its model. To start development here, choose the executor explicitly. Approval grants no access.",
                "При открытии чата останется его модель. Для запуска разработки здесь выберите исполнителя явно. Утверждение ТЗ не даёт прав.",
            )
        else
            tr(
                "The chosen model is fixed in the specification. Check permissions before starting.",
                "Выбор модели закреплён в ТЗ. Проверьте права перед запуском.",
            )
    )
    Note(
        tr(
            "With default the provider chooses the model. For bb, confirm the agent and model separately.",
            "При default модель выбирает провайдер. Для bb отдельно подтвердите агента и модель.",
        )
    )
}

@Composable
internal fun Resources(editor: SpecEditor, skills: Boolean) {
    val data = editor.outline
    val items = data.resources.filter { it.skill == skills }
    Note(
        if (skills)
            tr(
                "Skills are reference instructions only. They grant no access. Profiles apply to new drafts.",
                "Навыки служат подсказками и не дают прав. Профили применяются к новым черновикам.",
            )
        else
            tr(
                "Choose only information that can be shared. Changed files need a new version.",
                "Выберите только разрешённые материалы. При изменении файлов нужна новая версия.",
            )
    )
    if (skills) {
        Assignments(editor)
        WrapRow {
            val available = editor.skills.filter { entry -> items.none { it.name == entry.name } }
            SelectSpec(tr("Add skill", "Добавить навык"), available, { it.name }) { entry ->
                editor.set(
                    data.copy(
                        resources = data.resources + entry,
                        disabled = data.disabled - entry.name,
                    )
                )
            }
            Action(tr("Save for project", "Сохранить для проекта"), small = true) {
                editor.profile("project")
            }
            if (data.team.startsWith("team-"))
                Action(tr("Save for team", "Сохранить для команды"), small = true) {
                    editor.profile(data.team)
                }
        }
    } else {
        var name by remember { mutableStateOf("") }
        var text by remember { mutableStateOf("") }
        Card(c.line) {
            Property(tr("Decision or note", "Решение или заметка"), name) { name = it }
            Property(tr("Text", "Текст"), text, 3) { text = it }
            WrapRow {
                Action(
                    tr("Add", "Добавить"),
                    Look.SOFT,
                    small = true,
                    enabled = name.isNotBlank() && text.isNotBlank(),
                ) {
                    editor.add(Resource(name, text))
                    name = ""
                    text = ""
                }
                Action(tr("Project file…", "Файл проекта…"), small = true) {
                    FileDialogs(editor.app.window)
                        .files(tr("Context", "Контекст"))
                        .firstOrNull()
                        ?.let { editor.attach(it) }
                }
                val others =
                    editor.board.jobs
                        .map { it.task }
                        .filter { it != editor.task && it.origin == editor.owner }
                SelectSpec(
                    tr("Related task", "Связанная задача"),
                    others,
                    { it.title + " · " + it.branch },
                ) {
                    editor.add(
                        Resource(
                            it.title,
                            it.id + " · " + it.branch + " · " + it.base + "\n" + it.goal,
                        )
                    )
                }
            }
        }
    }
    for (item in items) key(item.name, item.file, data.resources.indexOf(item)) {
        Card(c.line) {
            WrapRow {
                Label(item.name + " · " + item.text.length, weight = FontWeight.SemiBold)
                if (item.inherited.isNotBlank())
                    Note(
                        if (item.inherited == "project") tr("Project", "Проект")
                        else
                            editor.app.settings
                                .teams()
                                .find { "team-" + it.id == item.inherited }
                                ?.title ?: tr("Team unavailable", "Команда недоступна")
                    )
                SelectSpec(item.audience.label(), Audience.entries, { it.label() }) { role ->
                    editor.set(
                        data.copy(
                            resources =
                                data.resources.map {
                                    if (it === item) it.copy(audience = role) else it
                                }
                        )
                    )
                }
                Action(tr("Remove", "Убрать"), Look.QUIET, small = true) {
                    editor.set(
                        data.copy(
                            resources = data.resources - item,
                            disabled =
                                if (item.inherited.isBlank()) data.disabled
                                else data.disabled + item.name,
                        )
                    )
                }
            }
            Label(item.text)
        }
    }
    RolePreview(data)
}
