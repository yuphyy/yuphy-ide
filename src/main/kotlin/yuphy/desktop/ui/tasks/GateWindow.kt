// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import yuphy.desktop.application.project.*
import yuphy.desktop.common.tr
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.GatePanel
import yuphy.desktop.ui.state.TaskBoard
import yuphy.desktop.ui.theme.c
import yuphy.engine.common.Secrecy

@Composable
internal fun GateWindow(board: TaskBoard, trial: TrialResult, state: TrialState) {
    val gate = board.trials.gate
    val checks = gate.progress ?: trial.checks
    val accepted = state == TrialState.ACCEPTED
    val canStart = state == TrialState.READY && !board.busy && gate.permitted
    val changed = checks != null && gate.commands.isNotBlank() && !checks.matches(gate.input)
    Card(c.line) {
        Label(tr("Required checks", "Обязательные проверки"), weight = FontWeight.Bold)
        val status =
            when {
                state == TrialState.RETURNED ->
                    tr(
                        "Previous results only. Build a new candidate.",
                        "Это история проверок. Соберите новый кандидат.",
                    )
                changed || state == TrialState.STALE ->
                    tr(
                        "Out of date. Rebuild the candidate.",
                        "Результат устарел. Соберите кандидат заново.",
                    )
                checks == null -> tr("Tests have not run", "Тесты не запускались")
                gate.progress != null -> tr("Checking…", "Идёт проверка…")
                gate.ready || accepted -> tr("All checks passed", "Все проверки прошли")
                !checks.verified && checks.commands.all { it.passed } ->
                    tr(
                        "Final validation was interrupted. Run the checks again.",
                        "Финальная сверка прервана. Повторите проверки.",
                    )
                checks.passed ->
                    tr(
                        "Previous run passed. Run again to accept.",
                        "Прошлый запуск успешен. Для приёмки повторите проверки.",
                    )
                else ->
                    tr(
                        "Not all checks passed. Acceptance blocked.",
                        "Не все проверки прошли. Приёмка заблокирована.",
                    )
            }
        Label(
            status,
            color =
                if ((gate.ready || accepted) && !changed && state != TrialState.STALE) c.accent
                else c.warn,
        )
        if (checks != null) {
            Note(checks.started + "  ·  " + checks.seconds + tr(" s per command", " с на команду"))
            for ((i, item) in checks.commands.withIndex()) CheckRow(i, item, gate.progress != null)
        }
        val reviewed = accepted || (gate.reviewed && !changed && state == TrialState.READY)
        Label(
            (if (reviewed) tr("You reviewed the candidate", "Вы проверили кандидат")
            else tr("Human review pending", "Ожидает проверки человеком")) +
                "  ·  " +
                (if (accepted) tr("Accepted locally", "Принято локально")
                else tr("Not accepted", "Не принято"))
        )
        if (accepted || state != TrialState.READY || board.busy || board.trials.removing)
            return@Card
        if (!gate.permitted) {
            Note(
                tr(
                    "Command access is required in this project and in each task.",
                    "Для проекта и выбранных задач нужно разрешение на запуск команд.",
                ),
                color = c.warn,
            )
            return@Card
        }
        if (gate.ready) Acceptance(gate, trial, canStart && board.trials.acceptance.blocker == null)
        else RequiredCommands(gate, trial, canStart && !changed)
    }
}

@Composable
private fun CheckRow(index: Int, item: CommandCheck, live: Boolean) {
    val status =
        when {
            item.state == TrialCheckState.RUNNING && !live -> tr("Interrupted", "Прервано")
            item.state == TrialCheckState.EXITED && item.exitCode != null ->
                tr("Exit code ", "Код выхода ") + item.exitCode
            item.state == TrialCheckState.EXITED -> TrialCheckState.ERROR.label()
            else -> item.state.label()
        }
    val color =
        when {
            item.passed -> c.accent
            item.state == TrialCheckState.RUNNING || item.state == TrialCheckState.NOT_RUN -> c.mute
            else -> c.bad
        }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Label((index + 1).toString() + "   " + Secrecy.mask(item.command), Modifier.weight(1f))
        Label(status, color = color)
    }
    if (item.output.isNotBlank()) {
        var expanded by remember(item) { mutableStateOf(false) }
        Action(
            if (expanded) tr("Hide output", "Скрыть вывод")
            else tr("Show output", "Показать вывод"),
            Look.QUIET,
            small = true,
        ) {
            expanded = !expanded
        }
        if (expanded) SelectionContainer { Note(Secrecy.mask(item.output)) }
    }
}

@Composable
private fun RequiredCommands(gate: GatePanel, trial: TrialResult, allowed: Boolean) {
    Note(
        tr(
            "Enter one required command per line. The first failure stops the list. Do not include secrets. Commands and a short output are stored locally.",
            "Одна обязательная команда на строку. Первая ошибка остановит список. Не вводите секреты. Команды и часть вывода сохраняются локально.",
        )
    )
    if (!gate.confirmingRun) {
        Field(
            gate.commands,
            { gate.edit(it, gate.seconds) },
            Modifier.fillMaxWidth(),
            tr("Enter commands", "Введите команды"),
            lines = 3,
            code = true,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Label(tr("Timeout per command, seconds", "Таймаут на команду, секунд"))
            Field(
                gate.seconds,
                { if (it.length <= 4 && it.all(Char::isDigit)) gate.edit(gate.commands, it) },
                Modifier.width(76.dp),
            )
        }
        if (!gate.input.valid && gate.commands.isNotBlank())
            Note(
                tr(
                    "Use 1–12 commands of up to 2,000 characters and 1–3,600 seconds.",
                    "Укажите 1–12 команд до 2 000 знаков и 1–3 600 секунд.",
                ),
                color = c.warn,
            )
        Action(
            tr("Review commands…", "Проверить команды…"),
            Look.MAIN,
            enabled = allowed && gate.input.valid,
        ) {
            gate.prepare()
        }
    } else {
        Label(
            tr(
                "The shell is not a sandbox. Commands can change files outside this folder. Run only trusted code.",
                "Командная оболочка не изолирована. Команды могут изменить файлы за пределами папки. Запускайте только доверенный код.",
            ),
            color = c.warn,
        )
        Note(Secrecy.mask(trial.folder.orEmpty()) + "  ·  " + gate.seconds + tr(" s", " с"))
        gate.input.commands.forEachIndexed { i, cmd ->
            Label((i + 1).toString() + "   " + Secrecy.mask(cmd))
        }
        WrapRow {
            Action(tr("Confirm and run", "Подтвердить и запустить"), Look.MAIN, enabled = allowed) {
                gate.run()
            }
            Action(tr("Cancel", "Отмена")) { gate.cancelConfirmation() }
        }
    }
}

@Composable
private fun Acceptance(gate: GatePanel, trial: TrialResult, allowed: Boolean) {
    val branch = Secrecy.mask(trial.plan.target.branch)
    if (!gate.reviewed) {
        Note(
            tr(
                "Review the files and command results before continuing.",
                "Перед продолжением проверьте файлы и результаты команд.",
            )
        )
        Action(
            tr("I reviewed the candidate", "Я проверил кандидат"),
            Look.SOFT,
            enabled = allowed,
        ) {
            gate.review()
        }
    } else if (!gate.confirmingMerge) {
        Action(
            tr("Accept verified candidate…", "Принять проверенный кандидат…"),
            Look.MAIN,
            enabled = allowed,
        ) {
            gate.prepareMerge()
        }
    } else {
        Label(
            tr(
                "Update the local branch without pushing?",
                "Обновить локальную ветку без отправки на сервер?",
            ),
            weight = FontWeight.Bold,
        )
        Label(
            branch + "  ·  " + trial.plan.target.head.take(12) + "  →  " + trial.candidate!!.commit
        )
        Note(Secrecy.mask(trial.plan.repository))
        WrapRow {
            Action(tr("Confirm merge", "Подтвердить слияние"), Look.MAIN, enabled = allowed) {
                gate.accept()
            }
            Action(tr("Cancel", "Отмена")) { gate.cancelConfirmation() }
        }
    }
}
