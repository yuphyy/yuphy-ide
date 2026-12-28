// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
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
import yuphy.desktop.ui.theme.c

@Composable
internal fun DescribeTask(editor: SpecEditor) {
    Card(c.line) {
        Label(
            tr("What should change?", "Что должно измениться?"),
            size = 16.sp,
            weight = FontWeight.SemiBold,
        )
        Note(
            tr(
                "Describe who needs it and what success looks like. You can finish the form yourself or ask a model for suggestions.",
                "Опишите, кому нужна задача и какой результат вы ждёте. Заполните форму сами или попросите модель предложить варианты.",
            )
        )
        Field(
            editor.draft.request,
            { editor.change(editor.draft.copy(request = it)) },
            Modifier.fillMaxWidth(),
            tr(
                "For example, let a manager download a report for a selected month.",
                "Например, менеджер может скачать отчёт за выбранный месяц.",
            ),
            lines = 5,
        )
        Action(
            tr("Use as goal and open form", "Перенести в цель и открыть форму"),
            Look.SOFT,
            enabled = editor.draft.request.isNotBlank(),
        ) {
            editor.edit(
                editor.doc.copy(
                    goal =
                        listOf(editor.doc.goal, editor.draft.request)
                            .filter { it.isNotBlank() }
                            .joinToString("\n")
                )
            )
            editor.entry = Entry.FORM
        }
    }
    SpecRequest(editor, planning = true)
    editor.proposals.forEachIndexed { index, p ->
        key(p, index) {
            var answer by remember {
                mutableStateOf(if (p.kind in listOf(Advice.QUESTION, Advice.RISK)) "" else p.text)
            }
            Card(c.line) {
                Label(p.kind.label(), color = c.accent)
                if (p.kind in listOf(Advice.QUESTION, Advice.RISK)) Label(p.text)
                WrapRow { p.options.forEach { Action(it, small = true) { answer = it } } }
                Field(answer, { answer = it }, Modifier.fillMaxWidth(), lines = 2)
                fun remove() {
                    editor.proposals = editor.proposals.filterIndexed { i, _ -> i != index }
                }
                WrapRow {
                    Action(
                        tr("Apply", "Применить"),
                        Look.SOFT,
                        small = true,
                        enabled = answer.isNotBlank() && !editor.board.busy,
                    ) {
                        editor.edit(p.apply(editor.doc, answer))
                        remove()
                    }
                    Action(tr("Dismiss", "Отклонить"), small = true) { remove() }
                }
            }
        }
    }
}

@Composable
internal fun SpecRequest(editor: SpecEditor, worker: Boolean = false, planning: Boolean = false) {
    val active = editor.book.active
    val matrix = editor.matrix
    fun caption(model: Reviewer) = if (worker || planning) model.workerLabel else model.label
    val choices =
        editor.choices
            .filter {
                when {
                    planning -> it.team == null
                    worker ->
                        it.team == null &&
                            (active?.outline?.worker.isNullOrBlank() ||
                                active.outline.worker == it.connection.id + "/" + it.model)
                    else ->
                        active?.outline?.reviewer.isNullOrBlank() ||
                            it.key == active.outline.reviewer
                }
            }
            .forMenu(editor.model?.key.orEmpty())
    Card(c.line) {
        Label(
            when {
                planning -> tr("Suggest a specification", "Предложить ТЗ")
                worker -> tr("Worker’s advisory report", "Предварительный отчёт исполнителя")
                else -> tr("Independent review by criterion", "Независимое ревью по критериям")
            },
            weight = FontWeight.SemiBold,
        )
        Note(
            tr(
                "One request without tools. You choose what to apply.",
                "Один запрос без инструментов. Вы выбираете, что принять.",
            )
        )
        if (choices.isEmpty())
            Note(
                tr(
                    "No suitable model. Check connections and assignments.",
                    "Нет подходящей модели. Проверьте подключения и назначения.",
                ),
                color = c.warn,
            )
        else
            WrapRow {
                val selected = editor.model?.takeIf { it in choices }
                SelectSpec(
                    selected?.let(::caption) ?: tr("Choose model", "Выбрать модель"),
                    choices,
                    ::caption,
                    selected = selected,
                ) {
                    editor.model = it
                    editor.offer = null
                }
                Action(
                    tr("Preview request", "Показать запрос"),
                    Look.SOFT,
                    enabled =
                        selected != null &&
                            !editor.board.busy &&
                            (planning ||
                                !editor.busy &&
                                    matrix != null &&
                                    !matrix.dirty &&
                                    matrix.rows.any {
                                        it.criterion.integration == (editor.trial != null)
                                    }),
                ) {
                    editor.preview(planning, worker)
                }
            }
        editor.offer?.let { preview ->
            Note(caption(preview.model) + " · " + preview.data.length)
            Label(preview.rules)
            Label(preview.data)
            WrapRow {
                Action(
                    tr("Send once", "Отправить один раз"),
                    Look.MAIN,
                    enabled = !editor.board.busy && (planning || !editor.busy),
                ) {
                    editor.send()
                }
                Action(tr("Cancel", "Отмена")) { editor.offer = null }
            }
        }
    }
}

@Composable
internal fun Templates(editor: SpecEditor) {
    var name by remember { mutableStateOf("") }
    var sample by remember { mutableStateOf<Specification?>(null) }
    Card(c.line) {
        Label(tr("Project templates", "Шаблоны проекта"), weight = FontWeight.SemiBold)
        WrapRow {
            val templates = examples() + editor.presets.templates
            SelectSpec(tr("Choose template", "Выбрать шаблон"), templates.keys.toList(), { it }) {
                sample = templates[it]
            }
            Field(
                name,
                { name = it },
                Modifier.width(206.dp),
                tr("New template name", "Название шаблона"),
            )
            Action(
                tr("Save template", "Сохранить шаблон"),
                small = true,
                enabled = name.isNotBlank() && name !in templates && !editor.board.busy,
            ) {
                editor.template(name)
                name = ""
            }
        }
        Note(
            tr(
                "Only the form is copied. Review all fields before using.",
                "Копируется только форма. Проверьте поля перед использованием.",
            )
        )
        sample?.let { spec ->
            SummaryCard(spec)
            WrapRow {
                Action(
                    tr("Replace draft form", "Заменить форму черновика"),
                    Look.SOFT,
                    enabled = !editor.board.busy,
                ) {
                    editor.edit(editor.doc.withTemplate(spec))
                    editor.entry = Entry.FORM
                    sample = null
                }
                Action(tr("Cancel", "Отмена")) { sample = null }
            }
        }
    }
}

private fun examples(): Map<String, Specification> =
    listOf(
            tr("Feature", "Функция") to
                tr(
                    "The user completes the new action and sees the saved result after reopening.",
                    "Пользователь выполняет новое действие и видит результат после повторного открытия.",
                ),
            tr("Bug", "Ошибка") to
                tr(
                    "Original steps reproduce the defect before the fix and pass afterwards.",
                    "Исходные шаги воспроизводят ошибку до исправления и проходят после него.",
                ),
            tr("Interface", "Интерфейс") to
                tr(
                    "The form is usable by keyboard in both themes.",
                    "Форма доступна с клавиатуры в обеих темах.",
                ),
            tr("Refactoring", "Рефакторинг") to
                tr(
                    "The public interface and observable behavior remain compatible.",
                    "Публичный интерфейс и видимое поведение сохраняют совместимость.",
                ),
            tr("Tests", "Тесты") to
                tr(
                    "The suite detects the failing case and checks the happy path.",
                    "Набор тестов ловит ошибку и проверяет успешный сценарий.",
                ),
            tr("Integration", "Интеграция") to
                tr(
                    "The client handles a valid reply, timeout and missing data.",
                    "Клиент обрабатывает верный ответ, таймаут и отсутствие данных.",
                ),
            tr("Analysis", "Анализ") to
                tr(
                    "Conclusions include reproducible evidence and remaining uncertainties.",
                    "Выводы содержат проверяемые данные и оставшиеся вопросы.",
                ),
            tr("Documentation", "Документация") to
                tr(
                    "A new user can complete the documented steps.",
                    "Новый пользователь может повторить описанные шаги.",
                ),
        )
        .associate { (name, text) ->
            name to
                Specification(title = name, goal = text)
                    .addRequirement(Requirement(text = text))
                    .addCriterion(Criterion(expected = text, links = listOf("REQ-01")))
        } + (tr("Custom", "Свой вариант") to Specification())
