// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import yuphy.desktop.application.project.*
import yuphy.desktop.application.spec.*
import yuphy.desktop.common.tr
import yuphy.desktop.domain.spec.*
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.*
import yuphy.desktop.ui.theme.c

@Composable
internal fun TrialCriteria(board: TaskBoard, run: TrialResult) {
    val desk = board.specs
    if (run.plan.specifications.isNullOrEmpty()) return
    Card(c.line) {
        Label(tr("Acceptance criteria", "Критерии приёмки"), weight = FontWeight.SemiBold)
        desk.trialBlock?.let { Note(it, color = c.warn) }
        for (matrix in desk.trialMatrices) {
            val task = matrix.revision.task
            Action(
                task.title + " · v" + matrix.revision.number + " · " + matrix.progress,
                Look.SOFT,
                enabled = board.trials.acceptance.available,
            ) {
                desk.open(task, SpecTab.CHECKS, run)
            }
        }
    }
}

@Composable
private fun MatrixHeader(editor: SpecEditor) {
    val matrix = editor.matrix
    WrapRow {
        if (matrix != null) {
            Label(
                "v" + matrix.revision.number + " · " + matrix.head.take(10),
                weight = FontWeight.SemiBold,
            )
            Label(matrix.progress, color = c.accent)
        }
        Action(
            tr("Refresh checks", "Обновить проверки"),
            small = true,
            enabled = !editor.board.busy,
        ) {
            editor.reload()
        }
    }
    if (matrix?.dirty == true)
        Note(
            tr(
                "Commit task changes before verification.",
                "Сделайте коммит изменений задачи перед проверкой.",
            ),
            color = c.warn,
        )
    if (matrix?.run == null && matrix?.rows?.any { it.criterion.integration } == true)
        Note(
            tr(
                "Combined criteria are verified on the candidate after the preliminary task decision.",
                "Общие критерии проверяются на кандидате после предварительного решения по задаче.",
            ),
            color = c.warn,
        )
}

@Composable
internal fun Checklist(editor: SpecEditor) {
    MatrixHeader(editor)
    val matrix = editor.matrix ?: return
    for (row in matrix.rows) key(row.criterion.id, matrix.stamp) {
        val item = row.criterion
        Card(if (row.blocks) c.warn else c.line) {
            CriterionResult(editor, row)
            if (item.integration == (matrix.run != null) && !matrix.dirty) {
                if (item.method == Method.TEST || item.method == Method.COMBINED) {
                    if (item.integration)
                        Note(
                            tr(
                                "Confirm this exact command in candidate checks",
                                "Подтвердите эту команду в проверках кандидата",
                            ) + " · " + item.command
                        )
                    else TestCriterion(editor, item)
                }
                if (item.method == Method.MANUAL || item.method == Method.COMBINED)
                    ManualCriterion(editor, item)
                if (item.method == Method.REVIEW || item.method == Method.COMBINED)
                    Action(tr("Review criteria…", "Ревью критериев…"), small = true) {
                        editor.tab = SpecTab.REVIEW
                    }
            }
        }
    }
}

@Composable
private fun CriterionResult(editor: SpecEditor, row: Assessment) {
    val item = row.criterion
    val info =
        listOf(item.given, item.action, item.expected, item.verify)
            .filter { it.isNotBlank() }
            .joinToString("\n")
    WrapRow {
        Label(item.id, weight = FontWeight.SemiBold)
        Label(
            row.status.label(),
            color =
                when (row.status) {
                    Status.PASS -> c.accent
                    Status.FAIL -> c.bad
                    else -> c.warn
                },
        )
        Note(
            item.method.label() +
                " · " +
                (if (item.required) tr("Required", "Обязательно")
                else tr("Optional", "Необязательно")) +
                "  " +
                item.links.joinToString()
        )
    }
    Label(info)
    val records =
        listOf(
            tr("Test", "Тест") to row.test,
            tr("Person", "Человек") to row.manual,
            tr("Review", "Ревью") to row.review,
            tr("Worker · advisory", "Исполнитель · мнение") to row.report,
        )
    for ((name, proof) in records) if (proof != null) {
        Note(name + " · " + proof.status.label() + " · " + proof.time + " " + proof.source)
        Label(proof.detail)
    }
    var draft by remember(row) { mutableStateOf<String?>(null) }
    val task = editor.task ?: return
    if (draft == null)
        Action(tr("Draft clarification", "Подготовить уточнение"), Look.QUIET, small = true) {
            draft =
                listOf(
                        tr("Please check", "Проверьте") + " " + item.id,
                        info,
                        row.review?.detail.orEmpty(),
                        row.test?.detail.orEmpty(),
                    )
                    .filter { it.isNotBlank() }
                    .joinToString("\n")
        }
    else {
        Field(draft.orEmpty(), { draft = it }, Modifier.fillMaxWidth(), lines = 4)
        WrapRow {
            Action(
                tr("Insert into chat without sending", "Вставить в чат без отправки"),
                Look.SOFT,
                enabled = !editor.board.busy && !editor.busy && !draft.isNullOrBlank(),
            ) {
                editor.board.quote(task, draft.orEmpty())
            }
            Action(tr("Cancel", "Отмена")) { draft = null }
        }
    }
}

@Composable
private fun ManualCriterion(editor: SpecEditor, item: Criterion) {
    var reason by remember { mutableStateOf("") }
    Property(tr("Your evidence", "Что вы проверили"), reason, 2) { reason = it }
    WrapRow {
        for (pass in listOf(true, false)) Action(
            if (pass) tr("Confirm", "Подтверждаю") else tr("Not met", "Не выполнено"),
            small = true,
            enabled = reason.isNotBlank() && !editor.board.busy && !editor.busy,
        ) {
            editor.manual(item, pass, reason)
            reason = ""
        }
    }
}

@Composable
private fun TestCriterion(editor: SpecEditor, item: Criterion) {
    var command by remember { mutableStateOf(item.command) }
    var confirming by remember { mutableStateOf(false) }
    val enabled = !editor.board.busy && !editor.busy && command.isNotBlank()
    if (item.command.isBlank())
        Property(tr("Test command", "Команда проверки"), command) {
            command = it
            confirming = false
        }
    else Label(command)
    if (confirming) {
        Note(
            tr(
                "A shell command can change files outside this folder. Only run commands you trust.",
                "Команда оболочки может изменить файлы вне этой папки. Запускайте только проверенные команды.",
            ),
            color = c.warn,
        )
        Label(editor.task?.path.orEmpty() + " · 120 s\n" + command)
        WrapRow {
            Action(tr("Run once", "Запустить один раз"), Look.MAIN, enabled = enabled) {
                confirming = false
                editor.execute(item, command)
            }
            Action(tr("Cancel", "Отмена")) { confirming = false }
        }
    } else
        Action(tr("Check command…", "Проверить команду…"), Look.SOFT, enabled = enabled) {
            confirming = true
        }
}

@Composable
internal fun SpecReview(editor: SpecEditor) {
    MatrixHeader(editor)
    Note(
        tr(
            "A model’s assessment cannot replace required tests or the decision to merge.",
            "Оценка модели не заменяет обязательные тесты и решение о переносе изменений.",
        )
    )
    SpecRequest(editor)
    editor.matrix?.rows?.forEach { row ->
        key(row.criterion.id) { Card(c.line) { CriterionResult(editor, row) } }
    }
}

@Composable
internal fun SpecHistory(editor: SpecEditor) {
    val versions = editor.book.versions
    var selected by remember(versions) { mutableStateOf(versions.last()) }
    SelectSpec(
        "v" + selected.number + " · " + selected.time,
        versions.asReversed(),
        { "v" + it.number + " · " + it.time },
    ) {
        selected = it
    }
    val doc = TaskMarkdown.render(selected.outline.spec)
    Card(c.line) {
        Label(doc)
        RolePreview(selected.outline)
        val previous = versions.getOrNull(selected.number - 2)?.outline
        if (previous != null) {
            val before = TaskMarkdown.render(previous.spec).lines()
            val after = doc.lines()
            Label(
                tr("Changes since previous version", "Изменения с прошлой версии"),
                weight = FontWeight.SemiBold,
            )
            for (line in before - after.toSet()) Note("− " + line, color = c.bad)
            for (line in after - before.toSet()) Note("+ " + line, color = c.accent)
            if (previous.resources != selected.outline.resources)
                Note(tr("Materials changed", "Материалы изменены"), color = c.warn)
        }
    }
    val proofs = editor.book.proofs.asReversed().filter { it.stamp.startsWith(selected.key + "@") }
    proofs.forEach { proof ->
        Card(c.line) {
            Label(
                proof.criterion +
                    " · " +
                    proof.status.label() +
                    " · " +
                    when (proof.kind) {
                        "human" -> tr("Person", "Человек")
                        "review" -> tr("Reviewer", "Ревьюер")
                        "test" -> tr("Test", "Тест")
                        else -> tr("Worker", "Исполнитель")
                    } +
                    " · " +
                    proof.time
            )
            Note(proof.stamp.substringAfter("@") + " · " + proof.source)
            Label(proof.detail)
        }
    }
}
