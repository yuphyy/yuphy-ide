// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import yuphy.desktop.application.project.*
import yuphy.desktop.common.tr
import yuphy.desktop.domain.spec.*
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.*
import yuphy.desktop.ui.theme.c

internal fun SpecSummary.workflowCriteria(kind: StepKind) =
    evidence?.criteria.orEmpty().filter {
        when (kind) {
            StepKind.COMMAND ->
                !it.integration &&
                    it.hasCommand &&
                    it.method in listOf(Method.TEST, Method.COMBINED)
            StepKind.REVIEW -> it.method in listOf(Method.REVIEW, Method.COMBINED)
            else -> true
        }
    }

@Composable
internal fun FlowBuilder(desk: FlowDesk) {
    val board = desk.board
    val steps = desk.steps
    val rows =
        board.jobs.filter { it.problem == null && it.task.id !in board.dependencies.archived }
    var kind by remember { mutableStateOf(StepKind.AGENT) }
    var selected by remember { mutableStateOf(listOf<String>()) }
    var after by remember { mutableStateOf(listOf<Int>()) }
    var criterion by remember { mutableStateOf("") }
    var pull by remember { mutableIntStateOf(0) }
    fun name(id: String) =
        rows.firstOrNull { it.task.id == id }?.let { board.name(it.task) } ?: id.take(8)
    if (rows.isEmpty()) {
        Note(
            tr(
                "Create a local task and approve its specification first.",
                "Сначала создайте локальную задачу и утвердите ТЗ.",
            )
        )
        return
    }
    Note(
        tr(
            "Build a sequence or parallel branches. Only approved local tasks can start.",
            "Соберите цепочку или параллельные ветви. Для запуска нужны локальные задачи с утверждённым ТЗ.",
        )
    )
    for (step in steps) WrapRow {
        Label("${step.id} · " + step.kind.label(), color = c.accent)
        Label(step.tasks.joinToString(" → ", transform = ::name))
        if (step.criterion.isNotEmpty()) Note(step.criterion)
        if (step.pull > 0) Note("#${step.pull}")
        if (step.after.isNotEmpty()) Note(tr("After ", "После ") + step.after.joinToString())
    }
    if (steps.isNotEmpty())
        Action(
            tr("Remove last step", "Убрать последний шаг"),
            Look.QUIET,
            small = true,
            enabled = !desk.busy,
        ) {
            after = after - steps.last().id
            desk.steps = steps.dropLast(1)
        }
    if (steps.size < 24 && !desk.busy)
        Card(c.line) {
            WrapRow {
                Label(tr("Step ", "Шаг ") + (steps.size + 1))
                SelectSpec(kind.label(), StepKind.entries, { it.label() }, kind) {
                    kind = it
                    selected = emptyList()
                    criterion = ""
                    pull = 0
                }
                SelectSpec(
                    if (selected.size == 1 && kind != StepKind.INTEGRATION) name(selected.first())
                    else tr("Choose task", "Выбрать задачу"),
                    rows,
                    { board.name(it.task) + " · " + it.task.branch },
                    rows.find { it.task.id == selected.singleOrNull() },
                ) {
                    val id = it.task.id
                    selected =
                        if (kind != StepKind.INTEGRATION) listOf(id)
                        else if (id in selected) selected - id else selected + id
                    criterion = ""
                    pull = 0
                }
            }
            if (kind == StepKind.INTEGRATION) {
                Note(
                    tr(
                        "Select the sources in integration order. Select again to remove.",
                        "Выбирайте задачи в порядке объединения. Повторный выбор уберёт задачу.",
                    )
                )
                Label(selected.joinToString(" → ", transform = ::name), color = c.accent)
            }
            val id = selected.singleOrNull()
            if (kind.criterion && id != null) {
                val criteria = board.specs.info[id]?.workflowCriteria(kind).orEmpty()
                if (criteria.isEmpty())
                    Note(
                        tr(
                            "No matching approved criteria. Check the specification and refresh tasks.",
                            "Нет подходящих утверждённых критериев. Проверьте ТЗ и обновите задачи.",
                        ),
                        color = c.warn,
                    )
                else
                    SelectSpec(
                        criterion.ifBlank { tr("Choose criterion", "Выбрать критерий") },
                        criteria,
                        { it.id + " · " + it.method.label() },
                        criteria.find { it.id == criterion },
                    ) {
                        criterion = it.id
                    }
            }
            if (kind.remote && id != null) {
                val numbers =
                    rows
                        .find { it.task.id == id }
                        ?.pulls
                        .orEmpty()
                        .map { it.revision.number }
                        .distinct()
                if (numbers.isEmpty())
                    Note(
                        tr(
                            "Link the current commit in Pull Requests and refresh tasks.",
                            "Привяжите текущий коммит в Pull Requests и обновите задачи.",
                        ),
                        color = c.warn,
                    )
                else
                    SelectSpec(
                        if (pull == 0) "Pull Requests" else "#$pull",
                        numbers,
                        { "#$it" },
                        pull,
                    ) {
                        pull = it
                    }
            }
            if (steps.isNotEmpty()) {
                Note(
                    tr(
                        "Requires these steps · none means independent",
                        "Ждёт этих шагов · без выбора шаг независимый",
                    )
                )
                WrapRow {
                    for (step in steps) Action(
                        "${step.id} · " + name(step.task),
                        if (step.id in after) Look.SOFT else Look.OUTLINE,
                        small = true,
                    ) {
                        after = if (step.id in after) after - step.id else after + step.id
                    }
                }
            }
            Action(
                tr("Add step", "Добавить шаг"),
                Look.SOFT,
                enabled =
                    selected.isNotEmpty() &&
                        (kind != StepKind.INTEGRATION || selected.size in 2..12) &&
                        (!kind.criterion || criterion.isNotEmpty()) &&
                        (!kind.remote || pull > 0),
            ) {
                desk.steps =
                    steps + FlowStep(steps.size + 1, kind, selected, after, criterion, pull)
                after = emptyList()
                selected = emptyList()
                criterion = ""
                pull = 0
            }
        }
    if (steps.isNotEmpty() && !desk.busy) {
        WrapRow {
            SelectSpec(
                tr("Parallel ", "Одновременно ") + desk.parallel,
                (1..4).toList(),
                { it.toString() },
                desk.parallel,
            ) {
                desk.parallel = it
            }
            SelectSpec(
                tr("Launches ", "Запусков ") + desk.launches,
                listOf(1, 2, 4, 8, 12, 24, 48),
                { it.toString() },
                desk.launches,
            ) {
                desk.launches = it
            }
            Field(
                desk.tokens,
                {
                    if (it.isEmpty() || (it.toLongOrNull() ?: -1) in 1L..1_000_000_000L)
                        desk.tokens = it
                },
                Modifier.width(180.dp),
                tr("Token limit", "Лимит токенов"),
            )
        }
        Note(
            tr(
                "Launches count worker runs and confirmed commands. A shared token limit requires per-task caps and serializes workers. An in-flight call may exceed the cap.",
                "Считаются запуски исполнителя и подтверждённые команды. Общий лимит токенов требует лимитов задач и запускает исполнителей по одному. Уже начатый запрос может превысить лимит.",
            )
        )
        Action(tr("Preview workflow", "Проверить план"), Look.MAIN) {
            desk.prepare(steps, desk.parallel, desk.launches, desk.tokens.toLongOrNull() ?: 0)
        }
    }
}
