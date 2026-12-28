// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import yuphy.desktop.application.project.*
import yuphy.desktop.common.tr
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.ReviewerPanel
import yuphy.desktop.ui.state.TaskBoard
import yuphy.desktop.ui.theme.c
import yuphy.engine.common.Secrecy

@Composable
internal fun ReviewerWindow(board: TaskBoard, trial: TrialResult, state: TrialState) {
    val panel = board.trials.agent
    val report = panel.report
    val preview = panel.preview
    val choices = panel.choices
    if (state == TrialState.STALE && report == null) return
    Card(c.line) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Label(
                tr("Agent reviewer", "Агент-ревьюер"),
                Modifier.weight(1f),
                weight = FontWeight.Bold,
            )
            Note(tr("Read only", "Только чтение"), color = c.accent)
        }
        if (state == TrialState.READY && preview != null) {
            ReviewRequest(panel, preview)
            return@Card
        }
        if (
            state == TrialState.STALE ||
                report?.matches(trial) == false ||
                report?.state == ReviewState.STALE
        ) {
            Note(
                tr(
                    "Review out of date. Refresh and review again.",
                    "Ревью устарело. Обновите кандидат и повторите проверку.",
                ),
                color = c.warn,
            )
            if (state == TrialState.STALE) return@Card
        } else if (panel.running) {
            Note(tr("Waiting for the model…", "Ожидание ответа модели…"))
            return@Card
        } else if (panel.failed || report?.state == ReviewState.FAILED) {
            Note(
                tr("Review not performed. ", "Ревью не выполнено. ") +
                    (report?.issue?.label()
                        ?: tr("Refresh and try again.", "Обновите и повторите попытку.")),
                color = c.warn,
            )
        } else if (report != null) {
            ReviewFindings(board, report)
        }
        if (choices.isEmpty()) {
            Note(
                tr(
                    "Review not performed. Add a model or Codex CLI in Settings.",
                    "Ревью не выполнено. Добавьте модель или Codex CLI в настройках.",
                )
            )
            return@Card
        }
        if (!board.busy) ReviewChooser(panel, choices)
    }
}

@Composable
private fun ReviewChooser(panel: ReviewerPanel, choices: List<Reviewer>) {
    val current = panel.selected?.takeIf { it in choices }
    var open by remember { mutableStateOf(false) }
    WrapRow {
        Box {
            Action(
                current?.label ?: tr("Choose model or team…", "Выбрать модель или команду…"),
                Look.SOFT,
                small = true,
            ) {
                open = true
            }
            Menu(
                open,
                { open = false },
                choices.forMenu(current?.key.orEmpty()).map { option ->
                    Choice(option.label, chosen = current == option) { panel.choose(option) }
                },
                above = true,
            )
        }
        Action(
            tr("Preview review…", "Что увидит ревьюер…"),
            enabled = current != null,
            small = true,
        ) {
            panel.prepare()
        }
    }
}

@Composable
private fun ReviewRequest(panel: ReviewerPanel, preview: ReviewPreview) {
    Label(preview.reviewer.label, weight = FontWeight.SemiBold)
    Note(
        tr(
            "One request with the changes below. No chat history, tools or command output. Check for private data.",
            "Один запрос с изменениями ниже. Без переписки, инструментов и вывода команд. Проверьте, нет ли личных данных.",
        )
    )
    if (preview.evidence.preference == null)
        Note(
            tr(
                "Shared context is off. Task goals are excluded.",
                "Общий контекст выключен. Цели задач исключены.",
            )
        )
    Excluded(preview.evidence.withheld)
    var rules by remember(preview) { mutableStateOf(false) }
    WrapRow {
        Action(
            tr("Changes and tests", "Изменения и тесты"),
            if (!rules) Look.SOFT else Look.QUIET,
            small = true,
        ) {
            rules = false
        }
        Action(
            tr("Reviewer instructions", "Инструкции ревьюера"),
            if (rules) Look.SOFT else Look.QUIET,
            small = true,
        ) {
            rules = true
        }
    }
    key(preview, rules) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = 226.dp).verticalScroll(rememberScrollState())
        ) {
            SelectionContainer {
                Note(if (rules) preview.reviewer.instructions() else preview.evidence.json)
            }
        }
    }
    WrapRow {
        Action(tr("Send once for review", "Отправить на ревью один раз"), Look.MAIN) {
            panel.send()
        }
        Action(tr("Cancel", "Отмена")) { panel.choose(null) }
    }
}

@Composable
private fun Excluded(count: Int) {
    if (count > 0)
        Note(
            tr(
                "Files omitted for privacy, format or size",
                "Исключено файлов из-за приватности, формата или размера",
            ) + " · " + count,
            color = c.warn,
        )
}

@Composable
private fun ReviewFindings(board: TaskBoard, report: ReviewReport) {
    Note(report.reviewer + "  ·  " + report.time.take(19).replace("T", " ") + " UTC")
    Note(
        report.commit.take(12) + "   ·   " + tr("Snapshot", "Снимок") + " " + report.digest.take(12)
    )
    Excluded(report.withheld)
    if (report.notes.isEmpty())
        Note(
            tr(
                "No suggestions for the shared lines. Human review is still required.",
                "По переданным строкам замечаний нет. Решение остаётся за человеком.",
            )
        )
    else
        Label(
            tr(
                "Model suggestions. Verify before acting.",
                "Предположения модели. Проверьте их перед принятием решения.",
            ),
            color = c.warn,
        )
    for (note in report.notes) {
        Divider()
        Label(note.finding.kind.label() + "  ·  " + note.location(), weight = FontWeight.SemiBold)
        SelectionContainer {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Label(note.finding.why)
                Note(note.finding.recommendation)
            }
        }
        WrapRow {
            for (id in note.line.tasks) {
                val task = board.jobs.singleOrNull { it.task.id == id }?.task ?: continue
                Action(
                    tr("Add to draft", "В черновик") +
                        " · " +
                        Secrecy.mask(task.title) +
                        " · " +
                        Secrecy.mask(task.branch),
                    Look.SOFT,
                    enabled = !board.busy && board.live(task)?.inUse != true,
                    small = true,
                ) {
                    board.trials.agent.draft(note, task)
                }
            }
        }
    }
}
