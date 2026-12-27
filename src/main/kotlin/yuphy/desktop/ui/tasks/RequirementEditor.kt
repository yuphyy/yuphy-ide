// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import yuphy.desktop.application.project.*
import yuphy.desktop.application.spec.*
import yuphy.desktop.common.tr
import yuphy.desktop.domain.spec.*
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.*
import yuphy.desktop.ui.theme.c

@Composable
internal fun RequirementEditor(editor: SpecEditor) {
    val doc = editor.doc
    Card(c.line) {
        Property(tr("Title", "Название"), doc.title) { editor.edit(doc.copy(title = it)) }
        Property(tr("Goal", "Цель"), doc.goal, 2) { editor.edit(doc.copy(goal = it)) }
        var expanded by remember { mutableStateOf(false) }
        Action(
            tr("Description, constraints and expected result", "Описание, ограничения и результат"),
            Look.QUIET,
            small = true,
        ) {
            expanded = !expanded
        }
        if (expanded) {
            Property(tr("Description", "Описание"), doc.description, 3) {
                editor.edit(doc.copy(description = it))
            }
            Property(tr("Constraints", "Ограничения"), doc.limits, 2) {
                editor.edit(doc.copy(limits = it))
            }
            Property(tr("Context for both roles", "Контекст для обеих ролей"), doc.context, 3) {
                editor.edit(doc.copy(context = it))
            }
            Property(tr("Dependency notes", "Сведения о зависимостях"), doc.dependencies, 2) {
                editor.edit(doc.copy(dependencies = it))
            }
            Property(tr("Expected result", "Ожидаемый результат"), doc.result, 2) {
                editor.edit(doc.copy(result = it))
            }
            if (doc.extra.isNotEmpty())
                Property(tr("Other sections", "Другие разделы"), doc.extra, 4) {
                    editor.edit(doc.copy(extra = it))
                }
        }
    }
    val missing = doc.uncovered()
    Label(
        tr("Requirements", "Требования") + "  ·  " + doc.requirements.size,
        weight = FontWeight.SemiBold,
    )
    if (missing.isNotEmpty())
        Note(
            tr("No linked check", "Нет связанного критерия") +
                " · " +
                missing.joinToString { it.id },
            color = c.warn,
        )
    doc.requirements.forEachIndexed { i, item ->
        key(item.id) {
            fun change(r: Requirement) =
                editor.edit(
                    doc.copy(requirements = doc.requirements.map { if (it == item) r else it })
                )
            Card(if (item in missing) c.warn else c.line) {
                ItemBar(
                    item.id,
                    i,
                    doc.requirements.size,
                    { editor.edit(doc.copy(requirements = doc.requirements.move(i, it))) },
                    { editor.edit(doc.addRequirement(item)) },
                    { editor.edit(doc.removeRequirement(item.id)) },
                )
                Field(
                    item.text,
                    { change(item.copy(text = it)) },
                    Modifier.fillMaxWidth(),
                    tr("What should work?", "Что должно работать?"),
                    lines = 2,
                )
                WrapRow {
                    SelectSpec(item.priority.label(), Priority.entries, { it.label() }) {
                        change(item.copy(priority = it))
                    }
                    Field(
                        item.group,
                        { change(item.copy(group = it)) },
                        Modifier.width(168.dp),
                        tr("Group", "Группа"),
                    )
                    Action(
                        tr("+ Linked criterion", "+ Связанный критерий"),
                        Look.SOFT,
                        small = true,
                    ) {
                        editor.edit(doc.addCriterion(Criterion(links = listOf(item.id))))
                    }
                }
            }
        }
    }
    WrapRow {
        Action(tr("+ Requirement", "+ Требование"), Look.SOFT) { editor.edit(doc.addRequirement()) }
        var bulk by remember { mutableStateOf(editor.draft.paste.isNotEmpty()) }
        Action(tr("Paste list", "Вставить список"), Look.QUIET) { bulk = !bulk }
        if (bulk) {
            Property(
                tr("One requirement per line", "Одно требование на строку"),
                editor.draft.paste,
                4,
            ) {
                editor.change(editor.draft.copy(paste = it))
            }
            val items =
                editor.draft.paste
                    .lines()
                    .map { it.trim().replaceFirst(Regex("""^(?:[-*•]|\d+[.)])\s+"""), "") }
                    .filter { it.isNotBlank() }
            Action(
                tr("Add items", "Добавить пункты") + " · " + items.size,
                enabled = items.isNotEmpty() && items.size + doc.requirements.size <= 100,
            ) {
                val updated =
                    items.fold(doc) { spec, text -> spec.addRequirement(Requirement(text = text)) }
                editor.change(
                    editor.draft.copy(paste = "", outline = editor.outline.copy(spec = updated))
                )
                bulk = false
            }
        }
    }
    Label(
        tr("Acceptance criteria", "Критерии приёмки") + "  ·  " + doc.criteria.size,
        weight = FontWeight.SemiBold,
    )
    doc.criteria.forEachIndexed { i, item -> key(item.id) { CriterionEditor(editor, item, i) } }
    Action(tr("+ Criterion", "+ Критерий"), Look.SOFT) { editor.edit(doc.addCriterion()) }
    doc.issue(true)?.let { Note(it, color = c.warn) }
}

private fun <T> List<T>.move(index: Int, to: Int) =
    toMutableList().apply { add(to, removeAt(index)) }

@Composable
private fun ItemBar(
    id: String,
    index: Int,
    count: Int,
    move: (Int) -> Unit,
    duplicate: () -> Unit,
    remove: () -> Unit,
) {
    var delete by remember { mutableStateOf(false) }
    WrapRow {
        Label(id, weight = FontWeight.SemiBold, color = c.accent)
        Action("↑", Look.QUIET, enabled = index > 0, small = true) { move(index - 1) }
        Action("↓", Look.QUIET, enabled = index < count - 1, small = true) { move(index + 1) }
        Action(tr("Duplicate", "Дублировать"), Look.QUIET, small = true) { duplicate() }
        Action(
            if (delete) tr("Confirm deletion", "Подтвердить удаление") else tr("Remove", "Удалить"),
            small = true,
        ) {
            if (delete) remove() else delete = true
        }
        if (delete) Action(tr("Cancel", "Отмена"), Look.QUIET, small = true) { delete = false }
    }
}

@Composable
private fun CriterionEditor(editor: SpecEditor, item: Criterion, index: Int) {
    val doc = editor.doc
    val rows = doc.criteria
    fun change(value: Criterion) =
        editor.edit(doc.copy(criteria = rows.map { if (it == item) value else it }))
    Card(c.line) {
        ItemBar(
            item.id,
            index,
            rows.size,
            { editor.edit(doc.copy(criteria = rows.move(index, it))) },
            { editor.edit(doc.addCriterion(item)) },
            { editor.edit(doc.copy(criteria = rows - item)) },
        )
        var steps by remember {
            mutableStateOf(item.given.isNotEmpty() || item.action.isNotEmpty())
        }
        if (steps) {
            Property(tr("Given", "Условие"), item.given) { change(item.copy(given = it)) }
            Property(tr("When", "Действие"), item.action) { change(item.copy(action = it)) }
        }
        Property(tr("Expected behavior", "Ожидаемое поведение"), item.expected, 2) {
            change(item.copy(expected = it))
        }
        if (!steps)
            Action(
                tr("Add condition and action", "Добавить условие и действие"),
                Look.QUIET,
                small = true,
            ) {
                steps = true
            }
        Property(tr("How to verify", "Как проверить"), item.verify) {
            change(item.copy(verify = it))
        }
        WrapRow {
            SelectSpec(item.method.label(), Method.entries, { it.label() }) {
                change(item.copy(method = it))
            }
            Action(
                if (item.required) tr("Required", "Обязательно")
                else tr("Optional", "Необязательно"),
                if (item.required) Look.SOFT else Look.QUIET,
                small = true,
            ) {
                change(item.copy(required = !item.required))
            }
            Action(
                if (item.integration) tr("Combined candidate", "Общий кандидат")
                else tr("Task only", "Отдельная задача"),
                small = true,
            ) {
                change(item.copy(integration = !item.integration))
            }
        }
        if (item.method in listOf(Method.TEST, Method.COMBINED) || item.command.isNotEmpty()) {
            Property(
                tr(
                    "Test command · requires separate confirmation",
                    "Команда теста · требует отдельного подтверждения",
                ),
                item.command,
            ) {
                change(item.copy(command = it))
            }
        }
        if (doc.requirements.isNotEmpty())
            WrapRow {
                Note(tr("Covers", "Покрывает"))
                for (r in doc.requirements) {
                    val chosen = r.id in item.links
                    Action(r.id, if (chosen) Look.MAIN else Look.QUIET, small = true) {
                        change(
                            item.copy(links = if (chosen) item.links - r.id else item.links + r.id)
                        )
                    }
                }
            }
    }
}
