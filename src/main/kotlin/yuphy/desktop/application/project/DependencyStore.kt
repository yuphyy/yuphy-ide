// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import com.google.gson.Gson
import java.nio.file.Files
import java.nio.file.Path
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.git.*
import yuphy.desktop.application.spec.SpecPrivacy
import yuphy.desktop.application.spec.SpecStore
import yuphy.desktop.common.tr
import yuphy.desktop.common.writeAtomically

/** Separate from chat history and immutable worktree receipts. */
internal class DependencyStore(private val app: AppServices, owner: Path) {
    private val root = owner.toRealPath()
    private val file =
        app.dataDir().resolve(app.projects.describe(root).key()).resolve("dependencies.json")

    private companion object {
        val lock = Any()
    }

    fun read(): TaskDependencies =
        synchronized(lock) {
            if (Files.notExists(file)) return TaskDependencies()
            try {
                val data = Gson().fromJson(Files.readString(file), TaskDependencies::class.java)
                for ((id, item) in data.plans) {
                    check(id == item.id && item.project == project && item.events.isNotEmpty())
                    item.validate()
                    check(item.priority in PlanPriority.entries)
                    check(
                        item.events.all {
                            it.action in PlanAction.entries &&
                                it.time.isNotBlank() &&
                                '\u0000' !in it.detail
                        }
                    )
                }
                check(data.names.all { (id, name) -> id.isNotBlank() && name.isNotBlank() })
                check(data.archived.none { it.isBlank() })
                check(
                    data.links.all {
                        it.task.isNotBlank() && it.predecessor.isNotBlank() && it.title.isNotBlank()
                    }
                )
                check(
                    data.decisions.all { (id, d) ->
                        id.isNotBlank() && d.commit.isNotBlank() && d.reply.count >= 0
                    }
                )
                data
            } catch (e: Exception) {
                throw IllegalStateException(
                    tr(
                        "Cannot read dependencies.json. Check the file before editing dependencies.",
                        "Не удалось прочитать dependencies.json. Проверьте файл перед изменением связей.",
                    ),
                    e,
                )
            }
        }

    private fun update(change: (TaskDependencies) -> TaskDependencies): TaskDependencies =
        synchronized(lock) {
            val next = change(read())
            writeAtomically(file, Gson().toJson(next))
            next
        }

    private fun local(task: WorkTask) {
        require(task.origin == root) {
            tr("Choose a task in this project.", "Выберите задачу в этом проекте.")
        }
    }

    private val project = app.projects.describe(root).key()
    private val stale
        get() =
            tr(
                "Task changed. Refresh the list and try again.",
                "Задача изменилась. Обновите список и попробуйте снова.",
            )

    private fun TaskDependencies.record(
        plan: TaskPlan,
        action: PlanAction,
        detail: String = "",
    ): TaskDependencies {
        check(plan.project == project) { stale }
        plan.validate()
        val privacy = SpecPrivacy(app)
        val values = listOf(plan.title, plan.goal, plan.staffing?.toString().orEmpty(), detail)
        check(values.all(privacy::safe) && privacy.safe(Gson().toJson(values))) {
            tr("Remove private data before saving.", "Уберите секреты перед сохранением.")
        }
        return copy(plans = plans + (plan.id to plan.log(action, detail)))
    }

    private fun TaskDependencies.log(
        id: String,
        action: PlanAction,
        detail: String = "",
    ): TaskDependencies {
        val item = plans[id] ?: return this
        return record(item, action, detail)
    }

    fun createPlan(
        title: String,
        goal: String,
        priority: PlanPriority,
        deadline: String,
    ): TaskDependencies = update {
        val item =
            TaskPlan(
                project,
                java.util.UUID.randomUUID().toString(),
                title.trim(),
                goal.trim(),
                priority,
                deadline.trim(),
            )
        it.record(item, PlanAction.CREATED)
    }

    private fun TaskDependencies.checked(task: WorkTask?, previous: TaskPlan?): TaskPlan {
        val item =
            if (task == null) checkNotNull(previous)
            else {
                local(task)
                check(TaskTrees(app).read(task.id) == task) { stale }
                previous ?: TaskPlan(project, task.id, task.title, task.goal, bound = true)
            }
        check(
            item.project == project &&
                item.bound == (task != null) &&
                (task == null || task.id == item.id) &&
                plans[item.id] == previous &&
                item.id !in archived
        ) {
            stale
        }
        return item
    }

    fun schedule(
        task: WorkTask?,
        previous: TaskPlan?,
        priority: PlanPriority,
        deadline: String,
        title: String? = null,
        goal: String? = null,
    ): TaskDependencies = update {
        val current = it.checked(task, previous)
        val next =
            current.copy(
                priority = priority,
                deadline = deadline.trim(),
                title = if (task == null) title?.trim() ?: current.title else current.title,
                goal = if (task == null) goal?.trim() ?: current.goal else current.goal,
            )
        it.record(next, PlanAction.SCHEDULED, priority.name + " " + next.deadline)
    }

    fun assign(
        task: WorkTask?,
        previous: TaskPlan?,
        selected: Staffing?,
        available: List<InputVersion> = emptyList(),
    ): TaskDependencies = update {
        val item = it.checked(task, previous)
        check(selected == null || selected.current(app.settings.value, available)) {
            assignmentChanged
        }
        it.record(
            item.copy(staffing = selected),
            PlanAction.ASSIGNED,
            selected?.recipients?.worker.orEmpty(),
        )
    }

    fun archivePlan(plan: TaskPlan, archived: Boolean): TaskDependencies = update {
        check(!plan.bound && plan.project == project && it.plans[plan.id] == plan) { stale }
        it.copy(archived = if (archived) it.archived + plan.id else it.archived - plan.id)
            .log(plan.id, if (archived) PlanAction.ARCHIVED else PlanAction.RESTORED)
    }

    fun bind(
        trees: TaskTrees,
        plan: TaskPlan,
        ref: String,
        branch: String,
        scope: String,
        confirmed: Boolean,
    ): Pair<WorkTask, TaskDependencies> {
        check(confirmed) { stale }
        read().checked(null, plan)
        check(SpecStore(app, root, plan.id).read(null).active == null) { stale }
        val task = trees.create(root, ref, plan.title, plan.goal, branch, scope, plan.id)
        return task to
            update { data ->
                val current = checkNotNull(data.plans[plan.id])
                data.record(current.copy(bound = true), PlanAction.BOUND, task.base)
            }
    }

    fun link(trees: TaskTrees, child: TaskRef, parent: TaskRef): TaskDependencies {
        for (ref in listOf(child, parent)) {
            check(ref.project == project) { stale }
            ref.task?.let { task ->
                local(task)
                check(task.id == ref.id) { stale }
                trees.verify(task)
                check(TaskCatalog(app).history(task).chats.none { it.archived }) { stale }
            }
        }
        return update { data ->
            for (ref in listOf(child, parent)) if (ref.task == null)
                check(data.plans[ref.id]?.let { !it.bound && it.ref == ref } == true) { stale }
            val next =
                if (child.task != null && parent.task != null) data.add(child.task, parent.task)
                else data.link(child.id, parent.id, parent.title)
            next.log(child.id, PlanAction.LINKED, parent.id)
        }
    }

    fun unlink(ref: TaskRef, link: Dependency) = update {
        check(ref.project == project && link.task == ref.id) { stale }
        it.remove(link).log(ref.id, PlanAction.UNLINKED, link.predecessor)
    }

    fun add(trees: TaskTrees, task: WorkTask, predecessor: WorkTask) =
        link(
            trees,
            TaskRef(task.id, project, task.title, task),
            TaskRef(predecessor.id, project, predecessor.title, predecessor),
        )

    fun remove(task: WorkTask, link: Dependency): TaskDependencies {
        local(task)
        require(link.task == task.id)
        return unlink(TaskRef(task.id, project, task.title, task), link)
    }

    /** Display aliases must not change the immutable task signed into approved specifications. */
    fun rename(trees: TaskTrees, task: WorkTask, title: String): TaskDependencies {
        local(task)
        val name = title.trim()
        require(name.length in 1..120 && name.none { it.isISOControl() }) {
            tr("Enter a name of up to 120 characters.", "Введите название до 120 символов.")
        }
        check(trees.read(task.id) == task)
        return update {
            it.copy(names = it.names + (task.id to name)).log(task.id, PlanAction.RENAMED)
        }
    }

    fun archive(trees: TaskTrees, task: WorkTask, archived: Boolean): TaskDependencies {
        local(task)
        check(trees.read(task.id) == task)
        var saved: TaskDependencies? = null
        app.projects.whileClosed(task.dir) {
            if (archived) TaskCatalog(app).requireFinished(task)
            saved = update {
                it.copy(archived = if (archived) it.archived + task.id else it.archived - task.id)
                    .log(task.id, if (archived) PlanAction.ARCHIVED else PlanAction.RESTORED)
            }
        }
        return checkNotNull(saved)
    }

    fun decide(
        trees: TaskTrees,
        view: TaskDiff,
        progress: TaskProgress,
        accepted: Boolean,
    ): TaskDependencies {
        val task = view.task
        local(task)
        check(
            progress.reviewable &&
                (progress.status == TaskStatus.DONE || view.source != task.base) &&
                (!accepted || !view.dirty) &&
                TaskReview(trees).inspect(task) == view
        ) {
            tr(
                "Check the latest result and commit edits before accepting.",
                "Проверьте свежий результат и сделайте коммит перед приёмкой.",
            )
        }
        if (accepted) trees.clean(task.dir)
        val store = SpecStore(app, task.origin)
        if (accepted) store.requireReady(task, view.source, true)
        val decision =
            TaskDecision(accepted, view.source, progress.reply, store.read(task).active?.key)
        return update {
            check(task.id !in it.archived) {
                tr("Restore the archived task first.", "Сначала восстановите задачу из архива.")
            }
            it.copy(decisions = it.decisions + (task.id to decision))
        }
    }
}

/** Called by the existing background scan after worktree identity has been checked. */
internal fun TaskDependencies.verifyDecisions(
    trees: TaskTrees,
    report: OverlapReport,
    cached: Map<String, Boolean>,
): Map<String, Boolean> = buildMap {
    for ((task, paths) in report.paths) {
        val decision = decisions[task.id] ?: continue
        if (paths == null) continue
        if (
            !runCatching {
                    val store = SpecStore(trees.app, task.origin)
                    check(store.current(task)?.key == decision.specification)
                    if (decision.accepted && decision.specification != null)
                        store.requireReady(task, decision.commit, true)
                }
                .isSuccess
        ) {
            put(task.id, false)
            continue
        }
        val valid =
            cached[task.id]
                ?: runCatching {
                        if (decision.accepted) trees.clean(task.dir)
                        trees.head(task.dir) == decision.commit &&
                            trees.branch(task.dir) == task.branch
                    }
                    .getOrDefault(false)
        put(task.id, valid)
    }
}
