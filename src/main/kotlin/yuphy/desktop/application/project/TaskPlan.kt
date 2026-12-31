// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import yuphy.desktop.application.git.WorkTask
import yuphy.desktop.application.spec.Recipients
import yuphy.desktop.application.spec.fingerprint
import yuphy.desktop.common.tr
import yuphy.desktop.domain.settings.Settings
import yuphy.desktop.domain.spec.Outline

internal enum class PlanPriority {
    HIGH,
    NORMAL,
    LOW;

    fun label() =
        when (this) {
            HIGH -> tr("High", "Высокий")
            NORMAL -> tr("Normal", "Обычный")
            LOW -> tr("Low", "Низкий")
        }
}

internal enum class PlanAction {
    CREATED,
    SCHEDULED,
    ASSIGNED,
    BOUND,
    ARCHIVED,
    RESTORED,
    RENAMED,
    LINKED,
    UNLINKED;

    fun label() =
        when (this) {
            CREATED -> tr("Planned", "Запланировано")
            SCHEDULED -> tr("Schedule updated", "Срок или приоритет изменён")
            ASSIGNED -> tr("Assignment updated", "Назначение изменено")
            BOUND -> tr("Workspace linked", "Рабочая папка привязана")
            ARCHIVED -> tr("Archived", "В архиве")
            RESTORED -> tr("Restored", "Восстановлено")
            RENAMED -> tr("Title updated", "Название изменено")
            LINKED -> tr("Dependency added", "Добавлена зависимость")
            UNLINKED -> tr("Dependency removed", "Связь удалена")
        }
}

internal data class PlanEvent(val action: PlanAction, val time: String, val detail: String)

/** An opaque, role-scoped reference. Never the material itself or permission to read it. */
internal data class InputVersion(
    val kind: String,
    val id: String,
    val version: String,
    val owner: String,
    val acl: String,
    val role: String,
)

internal data class Staffing(
    val recipients: Recipients,
    val identity: String,
    val inputs: List<InputVersion> = emptyList(),
) {
    fun current(settings: Settings, available: List<InputVersion> = emptyList()) =
        inputs.all { it in available } &&
            runCatching { settings.staffing(recipients, inputs) == this }.getOrDefault(false)

    fun fits(outline: Outline) =
        with(recipients) {
            (worker.isEmpty() || outline.worker.isEmpty() || worker == outline.worker) &&
                (reviewer.isEmpty() ||
                    outline.reviewer.isEmpty() ||
                    reviewer == outline.reviewer) &&
                (outline.team.isEmpty() || team == outline.team)
        }
}

internal val assignmentChanged
    get() =
        tr(
            "Assignment changed or unavailable. Check the roles and save again.",
            "Назначение изменилось или недоступно. Проверьте роли и сохраните заново.",
        )

internal fun Settings.staffing(
    selection: Recipients,
    inputs: List<InputVersion> = emptyList(),
): Staffing {
    val choices = reviewersForTrial()
    val worker =
        choices.singleOrNull {
            it.team == null && it.connection.id + "/" + it.model == selection.worker
        }
    val reviewer = choices.singleOrNull { it.key == selection.reviewer }
    val group = teams().singleOrNull { team && "team-" + it.id == selection.team }
    check(
        (selection.worker.isBlank() || worker != null) &&
            (selection.reviewer.isBlank() || reviewer != null) &&
            (selection.team == "alone" || group != null)
    ) {
        assignmentChanged
    }
    check(
        worker == null ||
            reviewer == null ||
            worker.connection.id != reviewer.connection.id ||
            worker.model != reviewer.model
    ) {
        tr(
            "Choose a different connection or model for independent review.",
            "Для независимого ревью выберите другое подключение или модель.",
        )
    }
    // Hash configuration, never persist endpoint parameters, instructions or access tokens.
    val identity =
        fingerprint(
            listOf(
                selection,
                worker?.connection,
                reviewer?.connection,
                reviewer?.role?.instructions(),
                group,
                if (group == null) null else connections(),
                inputs,
            )
        )
    return Staffing(selection, identity, inputs)
}

internal data class TaskRef(
    val id: String,
    val project: String,
    val title: String,
    val task: WorkTask? = null,
)

internal data class TaskPlan(
    val project: String,
    val id: String,
    val title: String,
    val goal: String,
    val priority: PlanPriority = PlanPriority.NORMAL,
    val deadline: String = "",
    val staffing: Staffing? = null,
    val bound: Boolean = false,
    val events: List<PlanEvent> = emptyList(),
) {
    val assignmentStamp
        get() = events.lastOrNull { it.action == PlanAction.ASSIGNED }?.time

    val ref
        get() = TaskRef(id, project, title)

    fun validate() {
        require(
            UUID.fromString(id).toString() == id &&
                title.isNotBlank() &&
                title.length <= 120 &&
                title.none { it.isISOControl() } &&
                goal.isNotBlank() &&
                goal.length <= 4000
        ) {
            tr(
                "Enter a title (up to 120 characters) and goal (up to 4,000).",
                "Укажите название до 120 символов и цель до 4 000.",
            )
        }
        require(
            deadline.isEmpty() ||
                deadline.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")) &&
                    runCatching { LocalDate.parse(deadline).year > 0 }.getOrDefault(false)
        ) {
            tr(
                "Use a valid date, YYYY-MM-DD, or leave it blank.",
                "Введите дату в формате ГГГГ-ММ-ДД или оставьте поле пустым.",
            )
        }
    }

    fun log(action: PlanAction, detail: String = "") =
        copy(events = events + PlanEvent(action, Instant.now().toString(), detail))
}

internal fun TaskDependencies.planningProgress() =
    plans.values.filterNot { it.bound }.associate { it.id to taskProgress(null, false, false) }

internal fun Staffing.matchesWorker(worker: String, team: String) =
    (recipients.worker.isBlank() || recipients.worker == worker) && recipients.team == team

internal fun Staffing.permits(
    settings: Settings,
    outline: Outline,
    worker: String,
    team: String,
    reviewer: String,
    options: yuphy.desktop.domain.spec.Automation,
    reviewOnly: Boolean,
): Boolean {
    if (
        !current(settings) ||
            !fits(outline) ||
            options.needsWorker(reviewOnly) && !matchesWorker(worker, team)
    )
        return false
    if (!options.review) return true
    val target = settings.reviewersForTrial().singleOrNull { it.key == reviewer } ?: return false
    return (recipients.reviewer.isBlank() || recipients.reviewer == reviewer) &&
        worker != target.connection.id + "/" + target.model
}
