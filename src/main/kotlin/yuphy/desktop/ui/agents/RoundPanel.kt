// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.agents

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.common.tr
import yuphy.desktop.domain.chat.AnswerPart
import yuphy.desktop.domain.team.AgentRound
import yuphy.desktop.domain.team.CommandState
import yuphy.desktop.domain.team.CommandStep
import yuphy.desktop.domain.team.TeamActivity
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Dot
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.Note
import yuphy.desktop.ui.kit.round
import yuphy.desktop.ui.theme.c
import yuphy.desktop.ui.theme.mono

internal fun commandLabel(command: CommandStep): String {
    val status =
        when (command.state) {
            CommandState.FAILED -> tr("Command failed", "Ошибка команды")
            CommandState.TIMED_OUT -> tr("Timed out", "Время вышло")
            CommandState.STOPPED -> tr("Command canceled", "Команда отменена")
            CommandState.WAITING -> tr("Waiting for permission", "Ждёт разрешения")
            CommandState.RUNNING -> tr("Running", "Выполняется")
            CommandState.COMPLETED -> tr("Command finished", "Команда завершена")
            CommandState.UNKNOWN -> tr("No result", "Нет результата")
        }
    val code = command.step.exitCode ?: return status
    return tr("$status · exit $code", "$status · код $code")
}

@Composable
internal fun RoundPanel(
    round: AgentRound,
    crew: TeamActivity,
    selected: CommandStep?,
    open: (CommandStep?) -> Unit,
) {
    val number = round.number
    val commands = round.commands
    var expanded by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth()
            .background(c.bg, round(8))
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Label(
                if (number > 0) tr("Round $number", "Круг $number") else tr("Commands", "Команды"),
                Modifier.weight(1f),
                size = 12.sp,
                weight = FontWeight.SemiBold,
            )
            if (selected != null)
                Action(tr("All steps", "Все шаги"), Look.QUIET, small = true) { open(null) }
            else if (commands.size > 1) {
                val total = commands.size
                Action(
                    if (expanded) tr("Collapse", "Свернуть")
                    else tr("All commands ($total)", "Все команды ($total)"),
                    Look.QUIET,
                    small = true,
                ) {
                    expanded = !expanded
                }
            }
        }
        if (commands.isEmpty()) Note(tr("No commands run", "Команды не запускались"))
        val visible =
            when {
                selected != null -> listOf(selected)
                expanded -> commands
                else -> listOfNotNull(round.highlighted)
            }
        for (command in visible) {
            CommandLine(command, selected == null) { open(command) }
        }
        for (review in round.reviews(crew)) ReviewDecision(review)
    }
}

@Composable
private fun CommandLine(command: CommandStep, showLink: Boolean, open: () -> Unit) {
    val color =
        when (command.state) {
            CommandState.FAILED -> c.bad
            CommandState.WAITING,
            CommandState.TIMED_OUT -> c.warn
            CommandState.COMPLETED -> c.ok
            CommandState.RUNNING -> c.accent
            else -> c.mute
        }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Dot(color, 6)
                Spacer(Modifier.width(6.dp))
                Label(
                    commandLabel(command),
                    color = color,
                    size = 12.sp,
                    weight = FontWeight.SemiBold,
                )
            }
            if (showLink)
                Label(
                    command.step.target.lineSequence().first().trim(),
                    style = mono(c.ink, 12.sp),
                    lines = 1,
                )
        }
        if (showLink) Action(tr("Open step", "К шагу"), Look.SOFT, small = true, onClick = open)
    }
}

@Composable
private fun ReviewDecision(review: AnswerPart) {
    val decision =
        when {
            review.outcome == "accept" -> tr("accepted", "принято")
            review.outcome == "return" -> tr("changes requested", "на доработку")
            review.state == "run" -> tr("in progress", "идёт проверка")
            review.state == "denied" -> tr("canceled", "отменено")
            else -> tr("no verdict", "нет решения")
        }
    val name = review.label
    Note(tr("Review · $name · $decision", "Решение · $name · $decision"))
}
