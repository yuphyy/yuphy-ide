// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.tasks

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Locale
import yuphy.desktop.application.project.*
import yuphy.desktop.application.spec.*
import yuphy.desktop.common.tr
import yuphy.desktop.domain.spec.*
import yuphy.desktop.ui.agents.*
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.*
import yuphy.desktop.ui.theme.c

@Composable
internal fun EmptyWorkspace() {
    Card(c.line) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            AgentBadge(Audience.WORK.label(), Suit.PILOT.classic)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Label(
                    tr("What should the team build?", "Что поручим агентам?"),
                    weight = FontWeight.SemiBold,
                )
                Note(
                    tr(
                        "Plan a task without Git or a model. Link a workspace when you are ready to run.",
                        "Начните с плана без Git и модели. Привяжите рабочую папку, когда будете готовы к запуску.",
                    )
                )
            }
            AgentBadge(Audience.REVIEW.label(), Suit.INSPECTOR.classic)
        }
    }
}

@Composable
internal fun DevelopmentSummary(board: TaskBoard, row: TaskRow) {
    val task = row.task
    val run = board.development.latest[task] ?: row.session ?: return
    val phase = run.phase(board.development.busy(task))
    val waiting = board.live(task)?.let { it.answers.needsUser(it.chat) } == true
    val status = if (waiting) waitingForAnswer() else phase.label()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        AgentBadge(
            status,
            if (phase.inspecting) Suit.INSPECTOR.classic else Suit.PILOT.classic,
            phase.pose(),
            true,
        )
        Column(Modifier.weight(1f)) {
            Label(tr("Specification run", "Запуск по ТЗ") + " · " + status, color = c.accent)
            Note(run.summary() + " · " + run.last.head.take(9))
        }
        Action(
            SpecTab.RUN.label(),
            Look.SOFT,
            small = true,
            enabled = !board.busy && row.problem == null,
        ) {
            board.specs.open(task, SpecTab.RUN)
        }
    }
}

internal fun waitingForAnswer() = tr("Waiting for an answer", "Ожидает ответа")

private fun Development.phase(live: Boolean) =
    if (!live && last.stage.running) Stage.INTERRUPTED else last.stage

private fun Stage.pose() =
    when (this) {
        Stage.WORK,
        Stage.REWORK -> Pose.WORK
        Stage.REVIEW,
        Stage.RECHECK -> Pose.WATCH
        Stage.RETURN -> Pose.RETURN
        Stage.READY -> Pose.DONE
        Stage.ERROR -> Pose.ERROR
        Stage.STOPPED -> Pose.STOP
        else -> Pose.ASK
    }

private fun Development.summary(): String {
    val count =
        tr("Rework", "Доработки") +
            " · " +
            round +
            " / " +
            (if (options.returnWork) options.rounds else 0)
    val total = usage
    val units = if (total != null && turns.any { it.model.isNotBlank() }) total.toString() else "—"
    val cost =
        if (options.rate > 0 && total != null && turns.any { it.model.isNotBlank() })
            " · ≈ " + String.format(Locale.ROOT, "%.4f", options.cost(total)) + " USD"
        else ""
    return count + "   ·   " + tr("Tokens", "Токены") + " " + units + cost
}

@Composable
internal fun DevelopmentPanel(editor: SpecEditor, version: Revision) {
    val job = version.task
    val desk = editor.board.development
    val settings = editor.runSettings
    val live = desk.busy(job)
    val run = desk.latest[job] ?: settings.history.lastOrNull()
    val blocked = !live && settings.teamIssue(version.outline) != null
    if (blocked) AutomationOptions(editor, version.outline)
    if (run != null) {
        val waiting = editor.board.live(job)?.let { it.answers.needsUser(it.chat) } == true
        val stage = if (waiting) Stage.DECISION else run.phase(live)
        Card(if (live) c.accent else c.line) {
            if (blocked) Note(tr("Previous run", "Прошлый запуск"))
            RunStrip(editor.app, job, run, editor.matrix?.evidence())
            if (waiting)
                Note(
                    tr("Open the chat to respond to the agent.", "Откройте чат и ответьте агенту."),
                    color = c.warn,
                )
            if (
                !live &&
                    (version.key != run.version ||
                        editor.matrix?.head != run.last.head ||
                        editor.matrix?.dirty == true)
            )
                Note(
                    tr(
                        "Historical result · verify the current files.",
                        "Прошлый результат · проверьте текущие файлы.",
                    ),
                    color = c.warn,
                )
            if (stage == Stage.LIMIT)
                Note(
                    tr(
                        "Check the round limit, reported usage and budget.",
                        "Проверьте лимит доработок, данные о токенах и бюджет.",
                    ),
                    color = c.warn,
                )
            if (run.last.note.isNotBlank() && stage != Stage.RETURN)
                Note(run.last.note, color = c.warn)
            if (live)
                WrapRow {
                    if (run.options.review)
                        Action(
                            tr("Disable further calls", "Отключить следующие вызовы"),
                            enabled = !desk.stopping(job) && desk.control(job)?.paused != true,
                        ) {
                            desk.disable(job)
                            settings.options =
                                settings.options.copy(
                                    review = false,
                                    returnWork = false,
                                    repeatReview = false,
                                )
                        }
                }
            WrapRow {
                if (
                    !live &&
                        stage == Stage.RETURN &&
                        run.version == version.key &&
                        editor.matrix?.head == run.last.head &&
                        editor.matrix?.dirty == false
                )
                    Action(tr("Draft feedback", "Подготовить замечания"), Look.SOFT, small = true) {
                        editor.board.quote(job, version.instruction(run.round + 1, run.last.note))
                    }
                Action(
                    tr("Criteria", "Критерии") + " · " + editor.matrix?.progress.orEmpty(),
                    small = true,
                ) {
                    editor.tab = SpecTab.CHECKS
                }
                Action(tr("Open chat", "Открыть чат"), small = true) { editor.board.open(job) }
                Action(
                    tr("Compare files", "Сравнить файлы"),
                    small = true,
                    enabled = !live && !editor.board.busy,
                ) {
                    editor.board.specs.editor = null
                    editor.board.inspect(job)
                }
            }
            var show by remember { mutableStateOf(false) }
            Action(
                tr("Run history", "История запусков") + if (show) " ▴" else " ▾",
                Look.QUIET,
                small = true,
            ) {
                show = !show
            }
            if (show)
                for (session in (settings.history + run).distinct().asReversed()) {
                    Divider()
                    Note(session.turns.first().time + " · " + session.summary())
                    for (turn in
                        session.turns.filter { !it.stage.running || it.model.isNotBlank() }) Label(
                        listOf(
                                turn.stage.label(),
                                turn.head.take(9),
                                turn.model,
                                if (turn.stage == Stage.RETURN) "" else turn.note,
                                turn.tokens?.toString().orEmpty(),
                            )
                            .filter { it.isNotEmpty() }
                            .joinToString(" · ")
                    )
                }
        }
    }
    if (!live) {
        if (!blocked) AutomationOptions(editor, version.outline)
        settings.issue(version.outline)?.let { Note(it, color = c.warn) }
        var preview by remember(editor, version) { mutableStateOf(false) }
        Tick(
            preview,
            tr("Preview a coding plan locally", "Предпросмотр плана правки на компьютере"),
        ) {
            preview = it
        }
        if (preview) {
            CodingPanel(editor, version)
            return
        }
        val launch = settings.assignment(version.outline)
        val available = !editor.board.busy && !editor.busy
        val review =
            if (settings.options.review) settings.assignment(version.outline, reviewOnly = true)
            else null
        WrapRow {
            Action(
                tr("Start development", "Запустить разработку") + " · v" + version.number,
                Look.MAIN,
                enabled = available && launch != null,
            ) {
                settings.start(checkNotNull(launch))
            }
            if (settings.options.review)
                Action(
                    tr("Continue with review", "Продолжить с ревью"),
                    Look.SOFT,
                    enabled = available && review != null,
                ) {
                    settings.start(checkNotNull(review), true)
                }
        }
    }
}
