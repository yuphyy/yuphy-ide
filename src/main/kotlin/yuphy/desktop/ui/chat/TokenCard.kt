package yuphy.desktop.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.common.count
import yuphy.desktop.common.tr
import yuphy.desktop.domain.team.ParticipantTokens
import yuphy.desktop.domain.team.TaskTokens
import yuphy.desktop.domain.team.TokenSource
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.theme.Icons
import yuphy.desktop.ui.theme.c

private fun Number.grouped() = toString().reversed().chunked(3).joinToString(" ").reversed()

internal fun tokenSummary(report: TaskTokens): String {
    val amount = report.total?.grouped() ?: return ""
    return if (report.partial) tr("Tokens $amount (partial)", "Токены $amount (неполные данные)")
    else tr("Tokens $amount", "Токены $amount")
}

@Composable
internal fun TokenCard(report: TaskTokens, alwaysOpen: Boolean = false) {
    var expanded by remember {
        mutableStateOf(report.members.isNotEmpty() || report.helpers.isNotEmpty())
    }
    val open = alwaysOpen || expanded
    val total = report.total
    val lead = report.lead
    Column(Modifier.fillMaxWidth().border(1.dp, c.line, round(10))) {
        val toggle =
            if (alwaysOpen) Modifier
            else Modifier.press(round(10), c.panel, c.raise) { expanded = !expanded }
        Row(
            Modifier.fillMaxWidth().then(toggle).padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Label(tr("Task tokens", "Токены за задачу"), weight = FontWeight.SemiBold)
                if (total == null) Note(missing(lead.source), color = c.warn)
                else if (report.partial) Note(tr("Partial data", "Неполные данные"), color = c.warn)
                else if (!open && report.team == null && report.helpers.isEmpty())
                    Note(split(report))
            }
            if (total != null)
                Label(
                    total.grouped(),
                    Modifier.background(c.soft, round(6))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    color = c.accent,
                    size = 14.sp,
                    weight = FontWeight.SemiBold,
                )
            if (!alwaysOpen) (if (open) Icons.up else Icons.down).Draw(c.mute, 14.dp)
        }
        if (open) {
            Divider()
            Column(
                Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                Participant(lead, tr("Lead", "Главная модель"), split(report))
                if (report.team != null || report.members.isNotEmpty()) {
                    Group(tr("Team", "Команда"), report.team)
                    for (member in report.members) Participant(member)
                    if (
                        report.team != null &&
                            report.team != report.members.sumOf { it.amount ?: 0L }
                    )
                        Note(
                            tr(
                                "Only part of the team breakdown is available.",
                                "Расход известен не по всем участникам команды.",
                            )
                        )
                }
                if (report.helpers.isNotEmpty()) {
                    Group(tr("bb helpers", "Помощники bb"), null)
                    for (helper in report.helpers) Participant(helper)
                    Note(
                        tr(
                            "bb may already include these helpers in its count. They are shown separately.",
                            "bb может уже учитывать этих помощников. Их расход показан отдельно и к сумме не прибавляется.",
                        )
                    )
                }
            }
        }
    }
}

private fun split(report: TaskTokens): String =
    listOfNotNull(
            report.input?.grouped()?.let { tr("Input $it", "Вход $it") },
            report.output?.grouped()?.let { tr("Output $it", "Выход $it") },
        )
        .joinToString(" · ")

private fun missing(source: TokenSource): String =
    when (source) {
        TokenSource.BB -> tr("bb did not report usage", "bb не сообщил расход")
        TokenSource.PROVIDER -> tr("Provider did not report usage", "Провайдер не сообщил расход")
        TokenSource.UNKNOWN -> tr("No usage data", "Нет данных о расходе")
    }

@Composable
private fun Group(name: String, amount: Long?) {
    Divider()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Label(name, Modifier.weight(1f), weight = FontWeight.SemiBold)
        if (amount != null) Label(amount.grouped(), weight = FontWeight.SemiBold)
    }
}

@Composable
private fun Participant(
    person: ParticipantTokens,
    title: String = person.name,
    details: String = "",
) {
    val source =
        when (person.source) {
            TokenSource.BB -> "bb"
            TokenSource.PROVIDER -> tr("Provider", "Провайдер")
            TokenSource.UNKNOWN -> tr("Source unknown", "Источник неизвестен")
        }
    val info =
        listOfNotNull(
                source,
                person.name.takeIf { it != title },
                person.model,
                details,
                if (person.runs > 1)
                    count(person.runs, "run", "runs", "запуск", "запуска", "запусков")
                else null,
            )
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(" · ")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Label(title.ifBlank { tr("Assistant", "Помощник") }, weight = FontWeight.Medium)
            Note(info)
            if (person.amount == null) Note(missing(person.source), color = c.warn)
            else if (person.partial) Note(tr("Partial data", "Неполные данные"), color = c.warn)
        }
        Label(person.amount?.grouped() ?: "—", color = if (person.amount == null) c.mute else c.ink)
    }
}
