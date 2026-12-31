// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.state

import yuphy.desktop.application.project.*
import yuphy.desktop.common.tr
import yuphy.desktop.domain.git.*
import yuphy.desktop.domain.spec.*

internal enum class Facet {
    STATUS,
    TEAM,
    ASSIGNEE,
    MODEL,
    PRIORITY,
    BLOCKER,
    DEPENDENCY,
    REVIEW,
    PR,
    MANUAL,
    CI;

    fun label() =
        when (this) {
            STATUS -> tr("Stage", "Стадия")
            TEAM -> tr("Team", "Команда")
            ASSIGNEE -> tr("Assignee", "Исполнитель")
            MODEL -> tr("Run model", "Модель запуска")
            PRIORITY -> tr("Priority", "Приоритет")
            BLOCKER -> tr("Blocker", "Блокер")
            DEPENDENCY -> tr("Dependency", "Зависимость")
            REVIEW -> tr("Review", "Ревью")
            PR -> "PR"
            MANUAL -> tr("Manual evidence", "Ручная проверка")
            CI -> "CI"
        }
}

internal val unknownSignal
    get() = tr("Unknown", "Нет данных")
internal val reviewQueue
    get() = tr("Ready for review", "Готово к ревью")

internal data class DashboardCard(
    val id: String,
    val title: String,
    val plan: TaskPlan?,
    val row: TaskRow?,
    val outcome: TaskOutcome,
    val progress: TaskProgress?,
    val dependencies: List<Dependency>,
    val waiting: List<Dependency>,
    val info: SpecSummary?,
    val evidence: Evidence?,
    val run: RunStatus?,
    val paused: Boolean,
    val staffIssue: Boolean,
    val team: String,
    val worker: String,
    val pulls: List<RemoteSignal>,
    val candidate: CandidateStatus?,
    val validTrial: Boolean,
    val reviewer: Reviewer?,
    val outdated: Boolean,
) {
    val archived
        get() = outcome == TaskOutcome.ARCHIVED

    val accepted
        get() =
            outcome == TaskOutcome.ACCEPTED &&
                !outdated &&
                (info?.outline == null ||
                    evidence?.let {
                        if (it.integrated)
                            validTrial && candidate?.run?.state == TrialState.ACCEPTED
                        else it.pending.isEmpty()
                    } == true)

    val failedCi
        get() = pulls.any { it.ci == CheckState.FAILED }

    val manual
        get() =
            row?.manual.orEmpty().filter {
                it.task == id && it.head == row?.head && it.branch == row.task.branch
            }

    val stage
        get() =
            when {
                archived -> tr("Archived", "В архиве")
                paused -> tr("Paused", "На паузе")
                accepted -> tr("Accepted", "Принято")
                outcome == TaskOutcome.ACCEPTED -> tr("Provisional", "Предварительно")
                outcome == TaskOutcome.NEW ->
                    if (row == null) tr("Planned", "План")
                    else tr("Assigned workspace", "Папка привязана")
                else -> outcome.label()
            }

    val blockers
        get() = buildList {
            if (waiting.isNotEmpty()) add(tr("Dependency", "Зависимость"))
            if (staffIssue) add(tr("Assignment", "Назначение"))
            if (outdated) add(tr("Check workspace", "Проверить папку"))
            if (failedCi) add(tr("CI failed", "Ошибка CI"))
            if (evidence?.needsManual == true) add(tr("Manual check", "Ручная проверка"))
            if (
                outcome in
                    listOf(
                        TaskOutcome.WAITING,
                        TaskOutcome.STOPPED,
                        TaskOutcome.BROKEN,
                        TaskOutcome.FAILED,
                        TaskOutcome.REJECTED,
                    )
            )
                add(outcome.label())
            if (
                run?.step?.stage in
                    listOf(
                        Stage.DECISION,
                        Stage.RETURN,
                        Stage.LIMIT,
                        Stage.INTERRUPTED,
                        Stage.ERROR,
                    )
            )
                add(run!!.step.stage.label())
        }

    val next
        get() =
            when {
                archived ->
                    tr("Restore the task to continue", "Чтобы продолжить, восстановите задачу")
                paused -> tr("Check access before resuming", "Сверьте доступ перед продолжением")
                outcome == TaskOutcome.WAITING -> tr("Answer in chat", "Ответьте в чате")
                outcome == TaskOutcome.ACTIVE ->
                    tr("Follow the current step in Studio", "Следите за шагом в Студии")
                waiting.isNotEmpty() ->
                    tr("Waiting for ", "Ждём ") +
                        waiting.joinToString { it.title + " · " + it.predecessor.take(8) }
                staffIssue -> assignmentChanged
                row == null ->
                    tr(
                        "Open the plan to assign roles or link a workspace",
                        "Откройте план для назначения ролей или привязки папки",
                    )
                outdated ->
                    info?.blocker?.takeIf { it.isNotBlank() }
                        ?: tr(
                            "Refresh and check workspace access",
                            "Обновите панель и проверьте доступ к папке",
                        )
                failedCi ->
                    tr("Check failed CI in Pull Requests", "Разберите ошибку CI в Pull Requests")
                outcome in listOf(TaskOutcome.FAILED, TaskOutcome.STOPPED, TaskOutcome.REJECTED) ->
                    tr(
                        "Check the result and discuss changes in chat",
                        "Проверьте результат и обсудите правки в чате",
                    )
                accepted -> tr("Decision recorded", "Решение сохранено")
                reviewer != null -> tr("Preview the review request", "Проверьте запрос ревьюеру")
                evidence?.integrated == true && !validTrial ->
                    tr("Check compatibility", "Проверьте совместимость")
                evidence?.needsManual == true ->
                    tr("Verify the manual criteria", "Проверьте ручные критерии")
                evidence?.pending?.isNotEmpty() == true ->
                    tr(
                        "Check evidence and reviewer in Acceptance",
                        "Проверьте доказательства и ревьюера в приёмке",
                    )
                outcome == TaskOutcome.NEW && pulls.isEmpty() ->
                    tr("Check the plan and open the chat", "Проверьте план и откройте чат")
                else ->
                    tr(
                        "Compare changes and record a decision",
                        "Сравните изменения и примите решение",
                    )
            }

    fun values(facet: Facet): List<String> =
        when (facet) {
            Facet.STATUS -> listOf(stage)
            Facet.PRIORITY -> listOf((plan?.priority ?: PlanPriority.NORMAL).label())
            Facet.TEAM -> listOf(team)
            Facet.ASSIGNEE -> listOf(worker.ifBlank { tr("Unassigned", "Не назначен") })
            Facet.MODEL -> listOf(run?.actor?.worker ?: unknownSignal)
            Facet.BLOCKER -> blockers.ifEmpty { listOf(tr("None reported", "Нет известных")) }
            Facet.DEPENDENCY ->
                dependencies
                    .map { it.title + " · " + it.predecessor.take(8) }
                    .ifEmpty { listOf(tr("Independent", "Независимая")) }
            Facet.REVIEW ->
                buildList {
                        if (reviewer != null) add(reviewQueue)
                        if (evidence?.criteria?.any { it.review != null } == true)
                            add(tr("Criterion reviewed", "Есть ревью критерия"))
                        if (validTrial && candidate?.review?.state == ReviewState.COMPLETE)
                            add(tr("Candidate reviewed", "Есть ревью кандидата"))
                        addAll(pulls.mapNotNull { it.humanReview?.takeIf(String::isNotBlank) })
                    }
                    .ifEmpty { listOf(unknownSignal) }
            Facet.MANUAL ->
                buildList {
                        if (manual.isNotEmpty()) add(tr("Manual PR", "PR вручную"))
                        if (evidence?.needsManual == true) add(tr("Pending", "Ожидает"))
                        if (evidence?.criteria?.any { it.manual != null } == true)
                            add(tr("Recorded", "Есть отметка"))
                    }
                    .ifEmpty { listOf(unknownSignal) }
            Facet.PR ->
                (pulls.map { if (it.verified) it.state.label() else unknownSignal } +
                        manual.map { tr("Manual", "Вручную") })
                    .ifEmpty { listOf(tr("No linked PR", "Нет связи с PR")) }
            Facet.CI -> pulls.map { it.ci.label() }.ifEmpty { listOf(unknownSignal) }
        }.distinct()
}
