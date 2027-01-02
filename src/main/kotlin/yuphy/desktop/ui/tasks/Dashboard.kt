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
import yuphy.desktop.common.tr
import yuphy.desktop.domain.git.*
import yuphy.desktop.domain.spec.*
import yuphy.desktop.ui.agents.*
import yuphy.desktop.ui.kit.*
import yuphy.desktop.ui.state.*
import yuphy.desktop.ui.theme.c
import yuphy.engine.common.Secrecy

private val heading
    get() = tr("Team dashboard", "Панель команды")

@Composable
internal fun BoardControls(board: TaskBoard) {
    DashboardButton(board)
    FlowButton(board)
    Action(tr("Plan a task", "Запланировать"), Look.MAIN, enabled = !board.busy) {
        board.planning.edit(PlanPage.SCHEDULE)
    }
}

@Composable
internal fun DashboardButton(board: TaskBoard) {
    Action(heading, Look.SOFT, enabled = !board.busy) { board.dashboard.open() }
}

@Composable
internal fun Dashboard(app: App) {
    app.live()
    val board = app.tasks
    val desk = board.dashboard
    val cards = desk.cards()
    val facet = desk.dimension
    val filter = desk.filter
    val visible = cards.filter { filter == null || filter in it.values(facet) }
    val start = desk.page.coerceAtMost((visible.size - 1).coerceAtLeast(0) / PAGE_SIZE) * PAGE_SIZE
    val queue = cards.count { it.reviewer != null }
    val stages = cards.groupingBy { it.stage }.eachCount()
    val teams = app.settings.teams().associate { "team-" + it.id to it.title }
    fun display(value: String) =
        Secrecy.mask(
            when {
                facet != Facet.TEAM -> value
                value == "alone" -> tr("Solo", "Без команды")
                else -> teams[value]?.let { it + " · " + value.takeLast(6) } ?: value
            }
        )
    fun select(by: Facet, value: String?) {
        desk.dimension = by
        desk.filter = value
        desk.page = 0
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        AgentBadge(heading, Suit.PILOT.classic, compact = true)
        Column(Modifier.weight(1f)) {
            Label(heading + " · " + cards.size, size = 16.sp, weight = FontWeight.SemiBold)
            PathLabel(Secrecy.mask(board.repository.toString()))
        }
        FlowButton(board)
        Action(tr("All tasks", "К списку"), small = true) { desk.close() }
    }
    WrapRow {
        for ((stage, count) in stages) Action(
            "$stage · $count",
            if (filter == stage) Look.SOFT else Look.OUTLINE,
            small = true,
        ) {
            select(Facet.STATUS, stage)
        }
        if (queue > 0)
            Action("$reviewQueue · $queue", Look.SOFT, small = true) {
                select(Facet.REVIEW, reviewQueue)
            }
    }
    if (desk.failed)
        Note(
            tr(
                "Some local data could not be verified. Refresh the board.",
                "Не все локальные данные удалось проверить. Обновите панель.",
            ),
            color = c.warn,
        )
    if (cards.isEmpty()) {
        EmptyWorkspace()
        return
    }
    val values = cards.flatMap { it.values(facet) }.distinct().sorted()
    WrapRow {
        SelectSpec(facet.label(), Facet.entries, { it.label() }, facet) { select(it, null) }
        SelectSpec(
            filter?.let(::display) ?: tr("All values", "Все значения"),
            values,
            ::display,
            filter,
        ) {
            select(facet, it)
        }
        if (filter != null)
            Action(tr("Clear", "Сбросить"), Look.QUIET, small = true) { select(facet, null) }
        Note(
            if (visible.isEmpty()) tr("No matches", "Нет совпадений")
            else
                (start + 1).toString() +
                    "–" +
                    minOf(start + PAGE_SIZE, visible.size) +
                    " / " +
                    visible.size
        )
        if (visible.size > PAGE_SIZE) {
            Action(tr("Previous", "Назад"), enabled = start > 0, small = true) {
                desk.page = start / PAGE_SIZE - 1
            }
            Action(tr("Next", "Далее"), enabled = start + PAGE_SIZE < visible.size, small = true) {
                desk.page = start / PAGE_SIZE + 1
            }
        }
    }
    if (visible.any { it.pulls.isNotEmpty() })
        Note(
            tr(
                "Server status is cached. Refresh it in Pull Requests.",
                "Статусы сервера из кеша. Обновить их можно в Pull Requests.",
            )
        )
    for (card in visible.drop(start).take(PAGE_SIZE)) key(board.repository, card.id) {
        TeamCard(app, card, teams[card.team])
    }
}

@Composable
private fun TeamCard(app: App, card: DashboardCard, team: String?) {
    val board = app.tasks
    val desk = board.dashboard
    val job = card.row?.task
    val plan = card.plan
    var expanded by remember { mutableStateOf(false) }
    val color =
        when {
            card.failedCi || card.outcome == TaskOutcome.FAILED -> c.bad
            card.blockers.isNotEmpty() && !card.accepted -> c.warn
            else -> c.accent
        }
    Card(c.line) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AgentBadge(
                card.stage,
                (if (card.reviewer != null) Suit.INSPECTOR else Suit.PILOT).classic,
                compact = true,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Label(
                    Secrecy.mask(card.title) + " · " + card.id.take(8),
                    size = 15.sp,
                    weight = FontWeight.SemiBold,
                    lines = 2,
                )
                Label(
                    Secrecy.mask(job?.goal ?: plan?.goal.orEmpty()),
                    color = c.mute,
                    size = 12.sp,
                    lines = if (expanded) Int.MAX_VALUE else 2,
                )
            }
        }
        val parts =
            listOfNotNull(
                card.stage,
                (plan?.priority ?: PlanPriority.NORMAL).label(),
                plan?.deadline?.takeIf(String::isNotBlank),
                card.info?.title?.takeIf(String::isNotBlank),
            )
        Label(parts.joinToString("  ·  "), color = color, weight = FontWeight.SemiBold)
        Note(
            Secrecy.mask(
                listOfNotNull(team, card.worker.takeIf(String::isNotBlank))
                    .joinToString(" · ")
                    .ifEmpty { tr("No assigned worker", "Исполнитель не назначен") }
            )
        )
        val event = plan?.events?.lastOrNull()
        val log = card.run
        val version = card.evidence
        val source =
            listOfNotNull(
                    event?.let { it.time to it.action.label() },
                    version?.let { it.time to tr("Specification approved", "ТЗ утверждено") },
                    log?.let {
                        it.step.time to
                            tr("Run log", "Журнал запуска") + " · " + it.step.stage.label()
                    },
                    card.progress
                        ?.reply
                        ?.takeIf { it.started > 0 }
                        ?.let {
                            java.time.Instant.ofEpochMilli(it.started).toString() to
                                tr("Chat", "Чат")
                        },
                )
                .maxByOrNull { it.first }
        Note(
            source?.let { it.second + " · " + it.first.take(19).replace('T', ' ') + " UTC" }
                ?: tr("Event time unknown", "Время события неизвестно")
        )
        if (card.pulls.any { it.state == PullState.MERGED && it.verified } && !card.accepted)
            Note(
                tr("PR merged · human acceptance pending", "PR слит · ожидается решение человека"),
                color = c.warn,
            )
        if (card.blockers.isNotEmpty() && !card.archived)
            Note(card.blockers.joinToString(" · "), color = color)
        Label(Secrecy.mask(card.next), lines = 3)
        if (expanded) Details(card)
        WrapRow {
            Action(
                if (expanded) tr("Less", "Свернуть") else tr("Evidence", "Сведения"),
                Look.SOFT,
                small = true,
            ) {
                expanded = !expanded
            }
            if (card.reviewer != null)
                Action(reviewQueue + "…", Look.MAIN, small = true, enabled = !board.busy) {
                    desk.preview(card)
                }
            if (card.staffIssue)
                Action(
                    tr("Check roles", "Проверить роли"),
                    Look.SOFT,
                    small = true,
                    enabled = !board.busy,
                ) {
                    board.planning.edit(PlanPage.ROLES, job, plan)
                }
            Action(tr("Task", "Задача"), small = true) {
                val page = board.planning.rows().indexOfFirst { it.first == card.id }
                if (page >= 0) {
                    board.planning.page = page / PAGE_SIZE
                    board.showOverlaps = false
                    desk.close()
                }
            }
            if (!card.archived && !board.busy) {
                if (job == null && plan != null)
                    Action(tr("Plan", "План"), small = true) {
                        board.planning.edit(PlanPage.SCHEDULE, null, plan)
                    }
                if (job != null) {
                    Action(tr("Chat", "Чат"), small = true) { board.open(job) }
                    Action(tr("Compare", "Сравнить"), small = true) { board.inspect(job) }
                    Action("PR", small = true) {
                        desk.close()
                        board.close()
                        app.workspace?.showPulls(job)
                    }
                    if (card.candidate != null || version?.integrated == true)
                        Action(tr("Candidate", "Кандидат"), small = true) { board.trials.open() }
                }
                Action(
                    if (version == null) tr("Specification", "ТЗ") else tr("Criteria", "Критерии"),
                    small = true,
                ) {
                    if (job == null) board.specs.open(null, plan = plan) else desk.criteria(card)
                }
            }
        }
    }
}

@Composable
private fun Details(card: DashboardCard) {
    Divider()
    val run = card.run
    val data = card.evidence
    val candidate = card.candidate
    val trial = candidate?.run
    val tests = trial?.checks
    val review = candidate?.review
    val current = card.validTrial
    Note(
        tr("Worker output", "Результат исполнителя") +
            " · " +
            (card.progress?.status?.label() ?: unknownSignal)
    )
    if (run != null) {
        Note(Secrecy.mask((run.actor?.worker ?: unknownSignal) + " · " + run.step.head.take(10)))
        Note(run.costLine())
        if (run.version != data?.key || run.step.head != card.row?.head)
            Note(tr("Historical run", "Прошлый запуск"), color = c.warn)
    }
    if (card.waiting.isNotEmpty() || run?.blockedSeconds != null)
        Note(
            tr("Time blocked", "Время ожидания") +
                " · " +
                (run?.blockedSeconds?.let { "$it " + tr("s", "с") } ?: unknownSignal)
        )
    if (data != null) {
        for (item in data.criteria) Note(
            Secrecy.mask(item.id) +
                " · " +
                (if (card.outdated) Status.STALE else item.status).label() +
                "   /   " +
                listOfNotNull(
                        item.manual?.let { tr("Manual", "Вручную") + " " + it.label() },
                        item.test?.let { tr("Test", "Тест") + " " + it.label() },
                        item.review?.let { tr("Review", "Ревью") + " " + it.label() },
                    )
                    .joinToString(" · ")
                    .ifEmpty { unknownSignal }
        )
    }
    if (trial != null) {
        Note(
            tr("Candidate", "Кандидат") +
                " · " +
                trial.state.label() +
                if (!current) tr(" · historical or unverified", " · история или требует сверки")
                else ""
        )
        Note(
            tr("Integration tests", "Интеграционные тесты") +
                " · " +
                if (!current || tests == null || !tests.verified) unknownSignal
                else
                    tests.commands.count { it.passed }.toString() +
                        " / " +
                        tests.commands.size +
                        " · " +
                        if (tests.passed) CheckState.PASSED.label()
                        else tr("Not passed", "Не пройдены")
        )
        Note(
            tr("Advisory model review", "Рекомендация модели") +
                " · " +
                if (
                    current &&
                        review?.matches(trial) == true &&
                        review.state == ReviewState.COMPLETE
                )
                    tr("Findings", "Замечания") + " " + review.notes.size
                else unknownSignal
        )
    }
    if (card.pulls.isEmpty() && card.manual.isEmpty()) Note(tr("No linked PR", "Нет связанного PR"))
    for (p in card.pulls) Note(
        "PR #" +
            p.number +
            " · " +
            (if (p.verified) tr("Server", "Сервер") + " · " + p.state.label()
            else tr("Unverified", "Нет подтверждения")) +
            " · CI " +
            p.ci.label() +
            " · " +
            tr("PR review", "Ревью PR") +
            " " +
            (p.humanReview?.takeIf(String::isNotBlank) ?: unknownSignal) +
            " " +
            p.updated.orEmpty()
    )
    for (p in card.manual) Note(
        "Git + Web #" +
            p.number +
            " · " +
            tr("Manual only", "Только вручную") +
            " · " +
            (p.state?.label() ?: unknownSignal) +
            " · " +
            p.updated
    )
    Note(
        tr("Final human decision", "Итоговое решение человека") +
            " · " +
            when {
                card.accepted -> tr("Accepted", "Принято")
                card.outcome == TaskOutcome.REJECTED -> TaskOutcome.REJECTED.label()
                else -> tr("Not confirmed", "Нет подтверждения")
            }
    )
}
