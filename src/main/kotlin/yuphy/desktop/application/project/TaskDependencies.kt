// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import yuphy.desktop.application.git.WorkTask
import yuphy.desktop.common.tr
import yuphy.desktop.domain.chat.Chat
import yuphy.engine.common.Secrecy

/** Keep a display name even if Git later removes the task receipt. */
internal data class Dependency(val task: String, val predecessor: String, val title: String)

internal data class ReplyStamp(val count: Int, val started: Long, val duration: Long)

internal data class TaskDecision(
    val accepted: Boolean,
    val commit: String,
    val reply: ReplyStamp,
    val specification: String? = null,
)

internal enum class TaskOutcome {
    NEW,
    ACTIVE,
    WAITING,
    REVIEW,
    FAILED,
    STOPPED,
    ARCHIVED,
    BROKEN,
    CHECKING,
    CHANGED,
    REJECTED,
    ACCEPTED,
    BLOCKED;

    fun label() =
        when (this) {
            NEW -> tr("No accepted result yet", "Пока нет принятого результата")
            ACTIVE -> tr("In progress", "Выполняется")
            WAITING -> tr("Needs a decision", "Ожидает решения")
            REVIEW -> tr("Result awaits review", "Результат не проверен")
            FAILED -> tr("Failed", "Ошибка выполнения")
            STOPPED -> tr("Stopped", "Остановлена")
            ARCHIVED -> tr("Broken link · archived", "Связь разорвана · в архиве")
            BROKEN -> tr("Broken link · task unavailable", "Связь разорвана · задача недоступна")
            CHECKING -> tr("Checking the result…", "Проверяю результат…")
            CHANGED -> tr("Review changes again", "Проверьте изменения заново")
            REJECTED -> tr("Result rejected", "Результат отклонён")
            ACCEPTED -> tr("Result accepted", "Результат принят")
            BLOCKED -> tr("Waiting for dependencies", "Ожидает другие задачи")
        }
}

/** A completed reply and a human decision are independent facts. */
internal data class TaskProgress(
    val status: TaskStatus,
    val reply: ReplyStamp,
    val archived: Boolean,
    val unavailable: Boolean,
) {
    val reviewable
        get() = !archived && !unavailable && status in listOf(TaskStatus.READY, TaskStatus.DONE)

    fun outcome(decision: TaskDecision?, verified: Boolean?): TaskOutcome =
        when {
            archived -> TaskOutcome.ARCHIVED
            unavailable -> TaskOutcome.BROKEN
            status == TaskStatus.WAITING -> TaskOutcome.WAITING
            status == TaskStatus.RUNNING -> TaskOutcome.ACTIVE
            status == TaskStatus.FAILED -> TaskOutcome.FAILED
            status == TaskStatus.STOPPED -> TaskOutcome.STOPPED
            decision != null && reply != decision.reply -> TaskOutcome.CHANGED
            decision != null && verified == null -> TaskOutcome.CHECKING
            decision != null && verified == false -> TaskOutcome.CHANGED
            decision?.accepted == false -> TaskOutcome.REJECTED
            decision != null -> TaskOutcome.ACCEPTED
            status == TaskStatus.READY -> TaskOutcome.NEW
            else -> TaskOutcome.REVIEW
        }
}

internal fun TaskRow.progress(chat: Chat?, busy: Boolean, waiting: Boolean) =
    taskProgress(chat, busy, waiting, problem)

internal fun taskProgress(
    chat: Chat?,
    busy: Boolean,
    waiting: Boolean,
    problem: String? = null,
): TaskProgress {
    val last = chat?.messages?.lastOrNull { it.workReply }
    return TaskProgress(
        taskStatus(chat, busy, waiting, problem),
        ReplyStamp(
            chat?.messages?.count { !it.analysis } ?: 0,
            last?.started ?: 0,
            last?.took ?: 0,
        ),
        chat?.archived == true,
        problem != null,
    )
}

internal data class TaskDependencies(
    val links: List<Dependency> = emptyList(),
    val decisions: Map<String, TaskDecision> = emptyMap(),
    val archived: Set<String> = emptySet(),
    val names: Map<String, String> = emptyMap(),
    val plans: Map<String, TaskPlan> = emptyMap(),
) {
    fun forTask(id: String) = links.filter { it.task == id }

    fun add(task: WorkTask, predecessor: WorkTask): TaskDependencies {
        require(task.repository == predecessor.repository && task.common == predecessor.common) {
            tr("Choose a task in this project.", "Выберите задачу в этом проекте.")
        }
        return link(task.id, predecessor.id, predecessor.title)
    }

    fun link(idOfTask: String, parent: String, title: String): TaskDependencies {
        require(idOfTask !in archived && parent !in archived) {
            tr("Restore the archived task first.", "Сначала восстановите задачу из архива.")
        }
        require(idOfTask != parent) {
            tr("A task cannot depend on itself.", "Задача не может зависеть от самой себя.")
        }
        require(forTask(idOfTask).none { it.predecessor == parent }) {
            tr("Dependency already exists.", "Такая зависимость уже есть.")
        }
        val parents = links.groupBy { it.task }
        val pending = ArrayDeque<String>()
        val seen = hashSetOf<String>()
        pending.add(parent)
        while (pending.isNotEmpty()) {
            val id = pending.removeFirst()
            require(id != idOfTask) {
                tr("That dependency would create a cycle.", "Эта зависимость создаст цикл.")
            }
            if (seen.add(id)) parents[id]?.forEach { pending.add(it.predecessor) }
        }
        return copy(links = links + Dependency(idOfTask, parent, Secrecy.mask(title)))
    }

    fun remove(link: Dependency): TaskDependencies {
        require(link in links) { tr("Refresh the task list.", "Обновите список задач.") }
        return copy(links = links - link)
    }

    /** Propagate only verified results. Missing IDs and even corrupt cycles stay blocked. */
    fun evaluate(
        progress: Map<String, TaskProgress>,
        verified: Map<String, Boolean>,
    ): DependencyReport {
        val outcomes =
            progress
                .mapValues { (id, p) ->
                    if (id in archived) TaskOutcome.ARCHIVED
                    else p.outcome(decisions[id], verified[id])
                }
                .toMutableMap()
        val children = links.groupBy { it.predecessor }
        val remaining = links.groupingBy { it.task }.eachCount().toMutableMap()
        val ready = ArrayDeque<String>()
        for ((id, outcome) in outcomes) if (id !in remaining && outcome == TaskOutcome.ACCEPTED)
            ready.add(id)
        while (ready.isNotEmpty()) {
            for (link in children[ready.removeFirst()].orEmpty()) {
                val left = remaining.getValue(link.task) - 1
                remaining[link.task] = left
                if (left == 0 && outcomes[link.task] == TaskOutcome.ACCEPTED) ready.add(link.task)
            }
        }
        val blocked = remaining.filterValues { it > 0 }.keys
        for (id in blocked) if (
            outcomes[id] in listOf(TaskOutcome.NEW, TaskOutcome.REVIEW, TaskOutcome.ACCEPTED)
        )
            outcomes[id] = TaskOutcome.BLOCKED
        return DependencyReport(links.groupBy { it.task }, outcomes, blocked)
    }
}

internal class DependencyReport(
    val links: Map<String, List<Dependency>>,
    private val results: Map<String, TaskOutcome>,
    val blocked: Set<String>,
) {
    fun outcome(id: String) = results[id] ?: TaskOutcome.BROKEN
}
