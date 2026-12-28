// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.application.project.*
import yuphy.desktop.application.spec.*
import yuphy.desktop.common.tr
import yuphy.desktop.domain.spec.*
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.*
import yuphy.desktop.ui.system.FileDialogs
import yuphy.desktop.ui.theme.Icons
import yuphy.desktop.ui.theme.c

@Composable
internal fun <T> SelectSpec(
    title: String,
    options: List<T>,
    label: (T) -> String,
    selected: T? = null,
    pick: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.press(round(7), c.soft, c.soft.copy(alpha = 0.75f), options.isNotEmpty()) {
                    open = true
                }
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Label(title, Modifier.weight(1f, fill = false), color = c.accent, lines = 1)
            Spacer(Modifier.width(6.dp))
            Icons.down.Draw(c.accent, 10.dp)
        }
        Menu(
            open,
            { open = false },
            options.map { item -> Choice(label(item), chosen = item == selected) { pick(item) } },
        )
    }
}

@Composable
internal fun Property(title: String, value: String, lines: Int = 1, change: (String) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Note(title)
        Field(value, change, Modifier.fillMaxWidth(), lines = lines)
    }
}

@Composable
internal fun SpecificationWindow(editor: SpecEditor) =
    key(editor) {
        val active = editor.book.active
        val editable = editor.trial == null
        val approved = active != null
        val board = editor.board
        Row(Modifier.fillMaxWidth()) {
            Label(
                editor.doc.title.ifBlank { tr("Task builder", "Конструктор ТЗ") },
                Modifier.weight(1f),
                size = 17.sp,
                weight = FontWeight.SemiBold,
                lines = 2,
            )
            Note(
                when {
                    editor.saving -> tr("Saving…", "Сохраняю…")
                    editor.trial != null ->
                        tr("Candidate", "Кандидат") +
                            " · " +
                            editor.trial.candidate?.commit?.take(9)
                    active == null -> tr("Local draft", "Локальный черновик")
                    editor.outline != active.outline || editor.draft.raw != null ->
                        "v" + active.number + " + " + tr("draft", "черновик")
                    else -> tr("Approved", "Утверждено") + " · v" + active.number
                },
                color = c.accent,
            )
        }
        WrapRow {
            for (page in SpecTab.entries) {
                if (
                    !editable &&
                        page in listOf(SpecTab.EDITOR, SpecTab.CONTEXT, SpecTab.SKILLS, SpecTab.RUN)
                )
                    continue
                if (
                    !approved &&
                        page in listOf(SpecTab.RUN, SpecTab.CHECKS, SpecTab.REVIEW, SpecTab.HISTORY)
                )
                    continue
                Action(
                    page.label(),
                    if (editor.tab == page) Look.MAIN else Look.QUIET,
                    small = true,
                    enabled = !board.busy,
                ) {
                    editor.tab = page
                    editor.approving = false
                    editor.offer = null
                }
            }
        }
        if (board.error != null && editor.modified) {
            var discard by remember { mutableStateOf(false) }
            Action(
                if (discard) tr("Leave without unsaved changes", "Выйти без несохранённых правок")
                else tr("Leave editor…", "Выйти из редактора…"),
                Look.QUIET,
                small = true,
                enabled = !board.busy,
            ) {
                if (discard) editor.leaveWithoutSaving() else discard = true
            }
        }
        editor.warning?.let { Note(it, color = c.warn) }
        if (editor.busy)
            Note(
                tr(
                    "An agent is working on the approved version. You can edit the draft.",
                    "Агент работает с утверждённой версией. Можно редактировать черновик.",
                ),
                color = c.warn,
            )
        when (editor.tab) {
            SpecTab.EDITOR -> DocumentEditor(editor)
            SpecTab.OVERVIEW -> Overview(editor)
            SpecTab.CONTEXT -> Resources(editor, false)
            SpecTab.SKILLS -> Resources(editor, true)
            SpecTab.RUN -> Execution(editor)
            SpecTab.CHECKS -> Checklist(editor)
            SpecTab.REVIEW -> SpecReview(editor)
            SpecTab.HISTORY -> SpecHistory(editor)
        }
        if (editable && editor.tab in listOf(SpecTab.CONTEXT, SpecTab.SKILLS, SpecTab.EDITOR)) {
            Action(
                tr("Preview and approve…", "Просмотреть и утвердить…"),
                Look.MAIN,
                enabled = !board.busy,
            ) {
                editor.tab = SpecTab.OVERVIEW
            }
        }
    }

@Composable
private fun DocumentEditor(editor: SpecEditor) {
    val busy = editor.board.busy
    WrapRow {
        fun choose(next: Entry) {
            if (editor.draft.raw != null && next != Entry.MARKDOWN) {
                editor.parse()
                if (editor.draft.raw != null) return
            }
            editor.offer = null
            editor.entry = next
        }
        for (mode in Entry.entries) {
            val name =
                when (mode) {
                    Entry.WORDS -> tr("In your words", "Своими словами")
                    Entry.FORM -> tr("Form", "Форма")
                    Entry.MARKDOWN -> "TASK.md"
                }
            Action(
                name,
                if (editor.entry == mode) Look.SOFT else Look.QUIET,
                enabled = !busy,
                small = true,
            ) {
                choose(mode)
            }
        }
        Action(tr("Import…", "Импорт…"), small = true, enabled = !busy) {
            FileDialogs(editor.app.window).files("TASK.md", ".md").firstOrNull()?.let {
                editor.importTask(it)
            }
        }
        Action(tr("Save copy…", "Сохранить копию…"), small = true, enabled = !busy) {
            FileDialogs(editor.app.window).saveCopy("TASK.md")?.let { editor.export(it) }
        }
    }
    when (editor.entry) {
        Entry.WORDS -> DescribeTask(editor)
        Entry.FORM -> RequirementEditor(editor)
        Entry.MARKDOWN -> {
            Note(
                tr(
                    "Review changes before returning to the form. Checkboxes are text only.",
                    "Проверьте изменения перед возвратом к форме. Отметки в тексте не подтверждают приёмку.",
                )
            )
            Field(
                editor.draft.raw ?: TaskMarkdown.render(editor.doc),
                { editor.change(editor.draft.copy(raw = it)) },
                Modifier.fillMaxWidth(),
                lines = 17,
                code = true,
            )
            Action(tr("Apply to form", "Перенести в форму"), Look.SOFT, enabled = !busy) {
                if (editor.draft.raw == null) editor.entry = Entry.FORM else editor.parse()
            }
            if (editor.draft.raw != null) {
                var asking by remember { mutableStateOf(false) }
                WrapRow {
                    Action(
                        if (asking) tr("Discard Markdown changes", "Отменить изменения Markdown")
                        else tr("Restore form…", "Вернуть форму…"),
                        Look.QUIET,
                        enabled = !busy,
                    ) {
                        if (asking) {
                            editor.change(editor.draft.copy(raw = null))
                            editor.entry = Entry.FORM
                        } else asking = true
                    }
                    if (asking) Action(tr("Cancel", "Отмена")) { asking = false }
                }
            }
        }
    }
    if (editor.entry != Entry.MARKDOWN) Templates(editor)
}

@Composable
private fun Overview(editor: SpecEditor) {
    val board = editor.board
    val task = editor.task
    val active = editor.book.active
    if (editor.draft.raw != null && editor.trial == null) {
        Note(
            tr(
                "Apply Markdown changes in the form first.",
                "Сначала перенесите изменения Markdown в форму.",
            ),
            color = c.warn,
        )
        return
    }
    val doc = if (editor.trial == null) editor.doc else checkNotNull(active).outline.spec
    if (task == null) {
        Card(c.line) {
            Note(editor.owner.toString())
            Property(tr("Base branch or commit", "Ветка или коммит основы"), board.base) {
                board.base = it
                editor.approving = false
            }
            Property(tr("New branch · optional", "Новая ветка · необязательно"), board.branch) {
                board.branch = it
                editor.approving = false
            }
            Property(
                tr("Planned paths · one per line", "Планируемые пути · по одному на строку"),
                board.scope,
                2,
            ) {
                board.scope = it
                editor.approving = false
            }
        }
    } else Note(task.branch + " · " + task.path)
    if (editor.trial == null) {
        var assigned by remember { mutableStateOf(false) }
        Action(
            tr("Pin models and team to this version", "Закрепить модели и команду в ТЗ") +
                if (assigned) " ▴" else " ▾",
            Look.QUIET,
            small = true,
        ) {
            assigned = !assigned
        }
        if (assigned) Assignments(editor)
        if (editor.outline != active?.outline) AutomationOptions(editor, editor.outline)
    }
    if (doc.title.isNotBlank() || doc.goal.isNotBlank()) SummaryCard(doc)
    if (editor.trial != null) return
    RolePreview(editor.outline)
    val issue = doc.issue(true)
    if (issue != null) Note(issue, color = c.warn)
    if (editor.outline != active?.outline) {
        val allowed =
            !editor.busy &&
                !board.busy &&
                issue == null &&
                (task != null || board.base.isNotBlank())
        if (editor.approving) {
            Note(
                tr(
                    "Freezes the current specification and materials. Previous checks stay in history. Only the launch button sends a request.",
                    "ТЗ и материалы будут зафиксированы. Проверки останутся в истории. Запрос уйдёт только при запуске.",
                ),
                color = c.warn,
            )
            WrapRow {
                Action(
                    if (task == null) tr("Create task and approve", "Создать задачу и утвердить")
                    else tr("Confirm new version", "Подтвердить новую версию"),
                    Look.MAIN,
                    enabled = allowed,
                ) {
                    editor.approve()
                }
                val launch = editor.runSettings.assignment(editor.outline)
                Action(
                    tr("Approve and start", "Утвердить и запустить"),
                    Look.SOFT,
                    enabled = allowed && launch != null,
                ) {
                    editor.approve(launch)
                }
                Action(tr("Cancel", "Отмена")) { editor.approving = false }
            }
        } else
            Action(tr("Approve version…", "Утвердить версию…"), Look.MAIN, enabled = allowed) {
                editor.approving = true
            }
    }
}

@Composable
private fun Execution(editor: SpecEditor) {
    val task = editor.task ?: return
    val version = editor.book.active ?: return
    val outline = version.outline
    DevelopmentPanel(editor, version)
    Card(c.line) {
        Label(outline.spec.goal, weight = FontWeight.SemiBold)
        Note(task.branch + " · " + task.path)
        Note(
            tr(
                "Only the approved version goes to the agent. Check model and access before sending.",
                "Агент получит только утверждённую версию. Проверьте модель и доступ до отправки.",
            )
        )
        RolePreview(outline)
        Action(
            tr("Open task chat", "Открыть чат задачи"),
            Look.SOFT,
            enabled = !editor.board.busy,
        ) {
            editor.board.open(task) { w ->
                if (w.inUse) return@open
                val choice = w.selection
                choice.takeGrant()
                choice.assignedModel(outline.worker)?.let { choice.use(it) }
                if (outline.team == "alone") choice.workAlone(true)
                if (outline.team.startsWith("team-"))
                    choice.useTeam(outline.team.removePrefix("team-"))
            }
        }
    }
    CommandResults(
        editor.board.live(task)?.chat ?: editor.board.jobs.find { it.task == task }?.saved
    )
    SpecRequest(editor, true)
}

@Composable
internal fun SummaryCard(doc: Specification) {
    Card(c.line) {
        Label(doc.title, weight = FontWeight.SemiBold)
        if (doc.goal.isNotBlank()) Label(doc.goal)
        for ((name, value) in
            listOf(
                tr("Description", "Описание") to doc.description,
                tr("Constraints", "Ограничения") to doc.limits,
                tr("Context", "Контекст") to doc.context,
                tr("Dependencies", "Зависимости") to doc.dependencies,
                tr("Expected result", "Ожидаемый результат") to doc.result,
            )) {
            if (value.isNotBlank()) {
                Note(name)
                Label(value)
            }
        }
        if (doc.requirements.isNotEmpty()) {
            Divider()
            Label(tr("Requirements", "Требования"), weight = FontWeight.SemiBold)
            for (item in doc.requirements) {
                Note(
                    listOf(item.id, item.priority.label(), item.group)
                        .filter { it.isNotBlank() }
                        .joinToString(" · "),
                    color = c.accent,
                )
                Label(item.text)
            }
        }
        if (doc.criteria.isNotEmpty()) {
            Divider()
            Label(tr("Acceptance criteria", "Критерии приёмки"), weight = FontWeight.SemiBold)
            for (item in doc.criteria) {
                val importance =
                    if (item.required) tr("Required", "Обязательно")
                    else tr("Optional", "Необязательно")
                val scope =
                    if (item.integration) tr("Candidate", "Кандидат") else tr("Task", "Задача")
                Note(
                    (listOf(item.id, importance, scope, item.method.label()) + item.links)
                        .joinToString(" · "),
                    color = c.accent,
                )
                if (item.given.isNotBlank()) Note(tr("Given", "Условие") + " · " + item.given)
                if (item.action.isNotBlank()) Note(tr("When", "Действие") + " · " + item.action)
                Label(item.expected)
                if (item.verify.isNotBlank())
                    Note(tr("Verify", "Как проверить") + " · " + item.verify)
                if (item.command.isNotEmpty())
                    Note(
                        tr("Separate confirmation needed", "Требует отдельного подтверждения") +
                            " · " +
                            item.command,
                        color = c.warn,
                    )
            }
        }
        if (doc.extra.isNotBlank()) Label(doc.extra)
    }
}
