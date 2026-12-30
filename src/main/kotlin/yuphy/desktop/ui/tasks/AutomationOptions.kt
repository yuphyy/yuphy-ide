// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import yuphy.desktop.application.project.*
import yuphy.desktop.application.spec.*
import yuphy.desktop.common.tr
import yuphy.desktop.domain.settings.appearance
import yuphy.desktop.domain.spec.*
import yuphy.desktop.ui.agents.*
import yuphy.desktop.ui.chat.accessName
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.*
import yuphy.desktop.ui.theme.c

@Composable
internal fun AutomationOptions(editor: SpecEditor, outline: Outline) {
    val state = editor.runSettings
    val config = state.options
    val models = editor.choices
    val selected = outline.worker.ifBlank { state.worker }
    val workers = models.workers(selected)
    val teams =
        mapOf("alone" to tr("Solo", "Без команды")) +
            editor.app.settings
                .teams()
                .filter { editor.app.settings.team }
                .associate { "team-" + it.id to it.title }
    val group = outline.team.ifBlank { state.team }
    val reviewer = models.find { it.key == outline.reviewer.ifBlank { state.reviewer } }
    val avatar =
        editor.app.settings
            .teams()
            .find { it.id == reviewer?.team }
            ?.members
            ?.find { it.id == reviewer?.role?.id() }
            ?.appearance
    state.teamIssue(outline)?.let { problem ->
        Card(c.warn) {
            Label(
                tr("Start blocked", "Ошибка запуска"),
                weight = FontWeight.SemiBold,
                color = c.warn,
            )
            Note(problem.message, color = c.warn)
            WrapRow {
                Action(tr("Fix connection", "Исправить подключение"), Look.SOFT, small = true) {
                    editor.app.teamIssue = problem
                    editor.app.settingsPage = Page.TEAM
                }
                Action(
                    if (outline.team.isBlank()) tr("Choose Solo", "Выбрать «Без команды»")
                    else tr("Change team", "Сменить команду"),
                    Look.QUIET,
                    small = true,
                ) {
                    if (outline.team.isBlank()) state.team = "alone"
                    else editor.tab = SpecTab.SKILLS
                }
            }
        }
    }
    Card(c.line) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AgentBadge(Audience.WORK.label(), Suit.PILOT.classic, Pose.WORK)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Label(Audience.WORK.label(), weight = FontWeight.SemiBold)
                if (outline.worker.isEmpty())
                    SelectSpec(
                        workers[selected] ?: tr("Choose model", "Выбрать модель"),
                        workers.keys.toList(),
                        { workers.getValue(it) },
                        selected = selected,
                    ) {
                        state.worker = it
                    }
                else Note(workers[selected] ?: tr("Model unavailable", "Модель недоступна"))
                val worker =
                    models.find { it.team == null && it.connection.id + "/" + it.model == selected }
                RunThinking(worker, selected, state.workerLevel) { state.workerLevel = it }
                Note(accessName(state.access))
            }
            if (outline.team.isEmpty())
                SelectSpec(
                    teams[group] ?: tr("Team unavailable", "Команда недоступна"),
                    teams.keys.toList(),
                    { teams.getValue(it) },
                ) {
                    state.team = it
                }
            else Note(teams[group] ?: tr("Team unavailable", "Команда недоступна"))
        }
        Divider()
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AgentBadge(
                Audience.REVIEW.label(),
                avatar ?: Suit.INSPECTOR.classic,
                if (config.review) Pose.WATCH else Pose.REST,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Tick(
                    config.review,
                    tr("Automatic review after completion", "Автоматическое ревью после выполнения"),
                ) {
                    state.options =
                        config.copy(review = it, returnWork = false, repeatReview = false)
                    state.invalid = false
                }
                if (!config.review)
                    Note(
                        tr(
                            "No extra reviewer calls. Manual review remains available.",
                            "Без дополнительных вызовов ревьюера. Можно проверить вручную.",
                        )
                    )
                else if (outline.reviewer.isEmpty())
                    SelectSpec(
                        reviewer?.label ?: tr("Choose reviewer", "Выбрать ревьюера"),
                        models.forMenu(reviewer?.key.orEmpty()),
                        { it.label },
                        selected = reviewer,
                    ) {
                        state.reviewer = it.key
                    }
                else Note(reviewer?.label ?: tr("Reviewer unavailable", "Ревьюер недоступен"))
                if (config.review && reviewer != null)
                    RunThinking(reviewer, reviewer.key, state.reviewerLevel) {
                        state.reviewerLevel = it
                    }
            }
        }
        if (config.review) {
            Note(
                tr(
                    "Read-only · sends the approved review materials, filtered commit diff and recorded checks. Uncommitted changes pause the run.",
                    "Только чтение · передаём материалы ревьюера, отфильтрованный diff коммита и результаты проверок. Правки без коммита приостановят запуск.",
                )
            )
            Tick(
                config.returnWork,
                tr(
                    "Automatically return failed criteria for rework",
                    "Автоматически вернуть на доработку по обязательным критериям",
                ),
            ) {
                state.options = config.copy(returnWork = it, repeatReview = false)
            }
            if (config.returnWork)
                WrapRow {
                    Tick(
                        config.repeatReview,
                        tr("Review again after fixes", "Повторное ревью после исправлений"),
                    ) {
                        state.options = config.copy(repeatReview = it)
                    }
                    SelectSpec(
                        tr("Rework limit", "Лимит доработок") + " · " + config.rounds,
                        (1..5).toList(),
                        { it.toString() },
                    ) {
                        state.options = config.copy(rounds = it)
                    }
                }
            Budgets(state)
        }
        if (group != "alone")
            Note(
                tr(
                    "Runs without intermediate team reviewers.",
                    "Запуск без промежуточных проверяющих команды.",
                )
            )
        Tick(
            config.notifyUser,
            tr("Notify me when a decision is needed", "Уведомить, когда нужно решение"),
        ) {
            state.options = config.copy(notifyUser = it)
        }
        WrapRow {
            if (editor.task != null)
                Action(
                    tr("Save for task", "Сохранить для задачи"),
                    Look.SOFT,
                    small = true,
                    enabled = config.valid && !state.invalid,
                ) {
                    state.save(false)
                }
            Action(
                tr("Use as project defaults", "По умолчанию для проекта"),
                small = true,
                enabled = config.valid && !state.invalid,
            ) {
                state.save(true)
            }
        }
        val reason =
            when {
                workers.isEmpty() ->
                    tr(
                        "Connect a local provider in Settings before starting.",
                        "Для запуска добавьте подключение к модели в настройках.",
                    )
                !state.access.mayEdit() ->
                    tr(
                        "The task is read-only. Check its access in the chat.",
                        "Задача открыта только для чтения. Проверьте доступ в чате.",
                    )
                state.invalid || !config.valid ->
                    tr(
                        "Check the limits. A dollar budget needs a positive rate.",
                        "Проверьте лимиты. Для бюджета в долларах укажите тариф больше нуля.",
                    )
                selected !in workers ->
                    tr(
                        "To start here, choose a worker model. You can approve without starting.",
                        "Для запуска здесь выберите модель исполнителя. Утвердить ТЗ можно без запуска.",
                    )
                config.review && reviewer == null ->
                    tr(
                        "Choose a reviewer or turn off automatic review.",
                        "Выберите ревьюера или выключите автоматическое ревью.",
                    )
                else -> null
            }
        if (reason != null) Note(reason, color = c.warn)
    }
}

@Composable
private fun Budgets(state: RunSettings) {
    val config = state.options
    var show by remember {
        mutableStateOf(config.tokens != 0L || config.budget != 0.0 || config.rate != 0.0)
    }
    Action(
        tr("Spending limits", "Лимиты расходов") + if (show) " ▴" else " ▾",
        Look.QUIET,
        small = true,
    ) {
        show = !show
    }
    if (show) {
        var tokens by remember {
            mutableStateOf(config.tokens.takeIf { it != 0L }?.toString().orEmpty())
        }
        var rate by remember {
            mutableStateOf(config.rate.takeIf { it != 0.0 }?.toString().orEmpty())
        }
        var budget by remember {
            mutableStateOf(config.budget.takeIf { it != 0.0 }?.toString().orEmpty())
        }
        fun update() {
            val next =
                config.copy(
                    tokens = tokens.ifEmpty { "0" }.toLongOrNull() ?: -1,
                    rate = rate.replace(',', '.').ifEmpty { "0" }.toDoubleOrNull() ?: -1.0,
                    budget = budget.replace(',', '.').ifEmpty { "0" }.toDoubleOrNull() ?: -1.0,
                )
            state.invalid = !next.valid
            if (next.valid) state.options = next
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                Property(tr("Tokens", "Токены"), tokens) {
                    tokens = it
                    update()
                }
            }
            Column(Modifier.weight(1f)) {
                Property(tr("USD per million", "USD за миллион"), rate) {
                    rate = it
                    update()
                }
            }
            Column(Modifier.weight(1f)) {
                Property(tr("Budget · USD", "Бюджет · USD"), budget) {
                    budget = it
                    update()
                }
            }
        }
        Note(
            tr(
                "Optional. Estimates use one rate. Stops between turns at the limit or if usage is missing. A turn can exceed the limit.",
                "Необязательно. Расчёт по единому тарифу. При достижении лимита или неизвестном расходе следующий шаг не начнётся. Текущий шаг может превысить лимит.",
            )
        )
    }
}

@Composable
private fun RunThinking(
    model: Reviewer?,
    key: String,
    saved: RunLevel?,
    change: (RunLevel?) -> Unit,
) {
    if (model == null || !model.connection.codex) return
    val selected = saved?.takeIf { it.recipient == key }?.level.orEmpty()
    val inherited = model.role.effort().ifBlank { model.connection.effort }
    val levels = model.connection.efforts(model.model, inherited)
    val current = levels.firstOrNull { it.value() == selected }
    if (levels.size > 1 || current == null) {
        WrapRow {
            Note(tr("Thinking", "Размышление"))
            Dropdown(
                current?.label() ?: tr("Choose level", "Выберите уровень"),
                {
                    levels.map { option ->
                        Choice(option.label(), chosen = option == current) {
                            change(
                                option.value().takeIf { it.isNotBlank() }?.let { RunLevel(key, it) }
                            )
                        }
                    }
                },
            )
        }
    }
    if (!model.accepts(selected))
        Note(
            tr(
                "Level unavailable. Check the selection and the team role.",
                "Уровень недоступен. Проверьте выбор и роль в команде.",
            ),
            color = c.warn,
        )
}
