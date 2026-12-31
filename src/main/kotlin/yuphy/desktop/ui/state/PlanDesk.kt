// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.state

import androidx.compose.runtime.*
import yuphy.desktop.application.chat.teamIssue
import yuphy.desktop.application.git.WorkTask
import yuphy.desktop.application.project.*
import yuphy.desktop.application.spec.Recipients
import yuphy.desktop.application.spec.RunBook
import yuphy.desktop.common.tr
import yuphy.desktop.domain.settings.Settings
import yuphy.desktop.domain.spec.Automation
import yuphy.desktop.domain.spec.Outline
import yuphy.engine.api.Access

internal const val PAGE_SIZE = 10

internal enum class PlanPage {
    SCHEDULE,
    ROLES,
    BIND,
}

internal data class PlanForm(val page: PlanPage, val task: WorkTask?, val original: TaskPlan?)

internal class PlanDesk(private val app: App, private val board: TaskBoard) {
    var form by mutableStateOf<PlanForm?>(null)
    var project by mutableStateOf("")
    var page by mutableIntStateOf(0)

    fun rows(): List<Pair<String, TaskRow?>> {
        val data = board.dependencies
        val tasks = board.jobs.associateBy { it.task.id }
        return (tasks.keys + data.plans.values.filterNot { it.bound }.map { it.id })
            .sortedWith(
                compareBy<String> { it in data.archived }
                    .thenBy { data.plans[it]?.priority ?: PlanPriority.NORMAL }
                    .thenBy { data.plans[it]?.deadline.orEmpty().ifEmpty { "~" } }
            )
            .map { it to tasks[it] }
    }

    fun edit(
        tab: PlanPage,
        task: WorkTask? = null,
        plan: TaskPlan? = task?.let { board.dependencies.plans[it.id] },
    ) {
        if (board.busy) return
        board.error = null
        form = PlanForm(tab, task, plan)
    }

    fun schedule(title: String, goal: String, priority: PlanPriority, deadline: String) {
        val before = form ?: return
        val owner = board.repository ?: return
        board.work({
            val store = DependencyStore(app.services, owner)
            if (before.task == null && before.original == null)
                store.createPlan(title, goal, priority, deadline)
            else store.schedule(before.task, before.original, priority, deadline, title, goal)
        }) {
            board.dependencies = it
            form = null
            val id = before.task?.id ?: before.original?.id ?: it.plans.keys.last()
            page = rows().indexOfFirst { it.first == id }.coerceAtLeast(0) / PAGE_SIZE
            board.showOverlaps = false
        }
    }

    fun assign(selected: Recipients?) {
        val before = form ?: return
        val owner = board.repository ?: return
        val settings = app.settings
        board.work({
            val selection = selected?.let { settings.staffing(it) }
            DependencyStore(app.services, owner).assign(before.task, before.original, selection)
        }) {
            board.dependencies = it
            form = null
        }
    }

    fun archive(plan: TaskPlan, archived: Boolean) {
        val owner = board.repository ?: return
        board.work({ DependencyStore(app.services, owner).archivePlan(plan, archived) }) {
            board.dependencies = it
        }
    }

    fun bind(ref: String, branch: String, scope: String, confirmed: Boolean) {
        val plan = form?.original ?: return
        val owner = board.repository ?: return
        if (!confirmed || !board.canStart || form?.page != PlanPage.BIND) return
        board.work({ trees ->
            DependencyStore(app.services, owner).bind(trees, plan, ref.trim(), branch, scope, true)
        }) { (task, data) ->
            board.dependencies = data
            form = null
            board.approved(task, true)
            board.specs.open(task)
        }
    }

    fun ref(task: WorkTask) = TaskRef(task.id, project, board.name(task), task)

    fun link(task: TaskRef, predecessor: TaskRef) {
        val owner = board.repository ?: return
        if (
            listOf(task, predecessor).any { candidate ->
                candidate.task != null &&
                    board.jobs.none {
                        it.task == candidate.task &&
                            it.problem == null &&
                            !board.progress(it).archived
                    }
            }
        ) {
            board.error =
                tr("Task unavailable. Refresh the board.", "Задача недоступна. Обновите список.")
            return
        }
        board.work({ DependencyStore(app.services, owner).link(it, task, predecessor) }) {
            board.dependencies = it
            board.overlaps.start()
        }
    }

    fun unlink(task: TaskRef, link: Dependency) {
        val owner = board.repository ?: return
        board.work({ DependencyStore(app.services, owner).unlink(task, link) }) {
            board.dependencies = it
        }
    }
}

internal data class SpecSummary(
    val title: String,
    val blocker: String,
    val preliminary: Boolean,
    val outline: Outline? = null,
    val dirty: Boolean = false,
    val preferences: RunBook = RunBook(),
    val evidence: Evidence? = null,
    val updated: String = "",
)

internal fun TaskBoard.launchLabel(row: TaskRow, settings: Settings): String {
    val plan = dependencies.plans[row.task.id]
    val roles = plan?.staffing
    val info = specs.info[row.task.id]
    val approval = info?.outline
    return when {
        roles != null && !roles.current(settings) -> tr("Check roles", "Проверьте роли")
        info == null || approval == null && !info.preliminary ->
            tr("Check specification", "Проверьте ТЗ")
        approval == null && roles != null -> tr("Assigned", "Назначена")
        approval == null && (plan != null || info.title.isNotBlank()) ->
            tr("Planning", "Планируется")
        approval == null -> tr("Ready for chat", "Можно открыть чат")
        info.dirty -> tr("Uncommitted changes", "Есть правки без коммита")
        roles != null && !roles.fits(approval) -> tr("Check roles", "Проверьте роли")
        !canStart -> tr("Check Git", "Проверьте Git")
        else -> {
            val access =
                Access.of((live(row.task)?.chat ?: row.saved)?.access.orEmpty())
                    ?: settings.config().access()
            val options = info.preferences.options ?: Automation()
            val choice =
                info.preferences.recipients
                    .forPlan(plan)
                    .resolve(approval, settings.reviewersForTrial(), options, access)
            when {
                !access.mayEdit() -> tr("Check access", "Проверьте доступ")
                choice == null -> tr("Check execution", "Проверьте исполнение")
                choice.team != "alone" &&
                    settings.teamIssue(choice.team.removePrefix("team-"), true) != null ->
                    tr("Check team", "Проверьте команду")
                roles?.permits(
                    settings,
                    approval,
                    choice.worker,
                    choice.team,
                    choice.reviewer,
                    options,
                    false,
                ) == false -> tr("Check roles", "Проверьте роли")
                else -> TaskStatus.READY.label()
            }
        }
    }
}

internal fun TaskBoard.treeDetails(row: TaskRow): String =
    with(row.task) {
        path +
            "\n" +
            tr("Base", "Основа") +
            "  " +
            base +
            "\nHEAD  " +
            (row.head ?: "—") +
            "\nID  " +
            id
    }
