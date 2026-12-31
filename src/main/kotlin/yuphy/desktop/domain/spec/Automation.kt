// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.domain.spec

import yuphy.desktop.common.tr

/** Budgets are checked between turns. An in-flight provider request can exceed either one. */
internal data class Automation(
    val review: Boolean = false,
    val returnWork: Boolean = false,
    val repeatReview: Boolean = false,
    val rounds: Int = 2,
    val tokens: Long = 0,
    val budget: Double = 0.0,
    val rate: Double = 0.0,
    val notifyUser: Boolean = false,
) {
    fun needsWorker(reviewOnly: Boolean) = !reviewOnly || returnWork

    val valid
        get() =
            (!returnWork || review) &&
                (!repeatReview || returnWork) &&
                rounds in 1..5 &&
                tokens in 0..1_000_000_000L &&
                budget in 0.0..1_000_000.0 &&
                rate in 0.0..1_000_000.0 &&
                (budget == 0.0 || rate > 0)

    fun cost(total: Long) = total * rate / 1_000_000

    fun exhausted(total: Long?) =
        when {
            total == null -> tokens > 0 || budget > 0
            else -> tokens > 0 && total >= tokens || budget > 0 && cost(total) >= budget
        }
}

internal enum class Stage {
    WORK,
    CHECK,
    REVIEW,
    RETURN,
    REWORK,
    RECHECK,
    DECISION,
    LIMIT,
    READY,
    ERROR,
    STOPPED,
    INTERRUPTED;

    val running
        get() = this in listOf(WORK, REVIEW, REWORK, RECHECK)

    val inspecting
        get() = this == REVIEW || this == RECHECK

    fun label() =
        when (this) {
            WORK -> tr("Developing", "В разработке")
            CHECK -> tr("Waiting for checks", "Ожидает проверок")
            REVIEW -> tr("Reviewing", "На ревью")
            RETURN -> tr("Changes requested", "Нужна доработка")
            REWORK -> tr("Reworking", "На доработке")
            RECHECK -> tr("Reviewing changes", "Повторное ревью")
            DECISION -> tr("Decision required", "Требуется решение")
            LIMIT -> tr("Limit reached", "Достигнут лимит")
            READY -> tr("Ready for acceptance", "Готово к приёмке")
            ERROR -> tr("Could not complete", "Ошибка выполнения")
            STOPPED -> tr("Stopped", "Остановлено")
            INTERRUPTED -> tr("Interrupted · check the history", "Прервано · проверьте историю")
        }
}

internal data class Turn(
    val stage: Stage,
    val round: Int,
    val head: String,
    val time: String,
    val model: String = "",
    val tokens: Long? = null,
    val note: String = "",
    val result: String = "",
)

/** Together with the immutable revision and turn SHA, identifies the exact dispatch. */
internal data class RunAssignment(
    val worker: String,
    val team: String,
    val reviewer: String,
    val access: String,
    val workerEffort: String,
    val reviewerEffort: String,
    val planStamp: String?,
)

internal data class Development(
    val version: String,
    val options: Automation,
    val turns: List<Turn> = emptyList(),
    val assignment: RunAssignment? = null,
) {
    val last
        get() = turns.last()

    val round
        get() = last.round

    val usage: Long?
        get() {
            val calls = turns.filter { it.model.isNotEmpty() }
            if (calls.any { it.tokens == null }) return null
            return calls.sumOf { it.tokens ?: 0 }
        }

    fun afterWorker(dirty: Boolean, applicable: Boolean): Stage =
        when {
            dirty || !applicable || !options.review || round > 0 && !options.repeatReview ->
                Stage.CHECK
            options.exhausted(usage) -> Stage.LIMIT
            round == 0 -> Stage.REVIEW
            else -> Stage.RECHECK
        }

    fun afterReview(rows: List<Assessment>, unchanged: Boolean): Stage {
        val required = rows.filter { it.criterion.required }
        val local = required.filterNot { it.criterion.integration }
        return when {
            local.any { it.review?.status !in listOf(Status.FAIL, Status.PASS) } -> Stage.DECISION
            local.any { it.review?.status == Status.FAIL } ->
                when {
                    !options.returnWork -> Stage.RETURN
                    unchanged -> Stage.DECISION
                    round >= options.rounds || options.exhausted(usage) -> Stage.LIMIT
                    else -> Stage.REWORK
                }
            required.any { it.blocks } -> Stage.CHECK
            else -> Stage.READY
        }
    }
}
