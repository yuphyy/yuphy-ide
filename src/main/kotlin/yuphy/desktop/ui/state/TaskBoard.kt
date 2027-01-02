// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.state

import androidx.compose.runtime.*
import java.nio.file.Path
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.application.git.GitReadiness
import yuphy.desktop.application.git.TaskDiff
import yuphy.desktop.application.git.TaskReview
import yuphy.desktop.application.git.TaskTrees
import yuphy.desktop.application.git.WorkTask
import yuphy.desktop.application.project.*
import yuphy.desktop.application.spec.SpecStore
import yuphy.desktop.common.tr
import yuphy.engine.common.Cancel
import yuphy.engine.common.Secrecy

/** Owned by the window so a redraw cannot start another Git operation. */
internal class TaskBoard(private val app: App) {
    private val catalog = TaskCatalog(app.services)
    val overlaps = OverlapWatch(app, this)
    val planning = PlanDesk(app, this)
    val dashboard = DashboardDesk(app, this)
    val workflows = FlowHub(app, this)
    val development = DevelopmentDesk(app)
    val specs = SpecDesk(app, this)
    val trials = TrialPanel(app, this)
    var showOverlaps by mutableStateOf(false)
    var shown by mutableStateOf(false)
        private set

    var jobs by mutableStateOf<List<TaskRow>>(emptyList())
        private set

    var repository by mutableStateOf<Path?>(null)
        private set

    var error by mutableStateOf<String?>(null)
    private var operation by mutableStateOf<Cancel?>(null)
    val busy
        get() = operation != null

    var git by mutableStateOf(GitReadiness.UNAVAILABLE)
        private set

    val canStart
        get() = !busy && git == GitReadiness.READY

    var creating by mutableStateOf(false)
    var action by mutableStateOf<TaskAction?>(null)
    var removal by mutableStateOf<RemovalPlan?>(null)
        private set

    var base by mutableStateOf("")
    var title by mutableStateOf("")
    var goal by mutableStateOf("")
    var scope by mutableStateOf("")
    var branch by mutableStateOf("")

    fun live(task: WorkTask) = app.projects.firstOrNull { it.base == task.dir }

    var dependencies by mutableStateOf(TaskDependencies())

    fun approved(task: WorkTask, created: Boolean) {
        if (created) {
            jobs = listOf(TaskRow(task, null)) + jobs
            title = ""
            goal = ""
            branch = ""
            scope = ""
        }
        dependencies = dependencies.copy(decisions = dependencies.decisions - task.id)
        overlaps.start()
    }

    private var reviewProgress: TaskProgress? = null

    fun progress(row: TaskRow): TaskProgress {
        val workspace = live(row.task)
        val chat = workspace?.chat ?: row.saved
        return row.progress(
            chat,
            workspace?.answers?.anyBusy == true || development.busy(row.task),
            workspace?.answers?.needsUser(chat) == true,
        )
    }

    fun dependencyReport(): DependencyReport {
        val current =
            jobs.associate { row ->
                val progress = progress(row)
                val invalid = row.task in overlaps.report?.unknown.orEmpty()
                row.task.id to if (invalid) progress.copy(unavailable = true) else progress
            }
        return dependencies.evaluate(dependencies.planningProgress() + current, overlaps.verified)
    }

    fun unresolved(task: WorkTask) =
        (live(task)?.chat ?: jobs.firstOrNull { it.task == task }?.saved)?.messages?.any {
            it.bbTask?.open == true
        } == true

    fun archive(task: WorkTask, archived: Boolean) {
        if (archived && unresolved(task)) return
        val owner = repository ?: return
        if (jobs.none { it.task == task } || live(task) != null) return
        work({ DependencyStore(app.services, owner).archive(it, task, archived) }) {
            action = null
            dependencies = it
            overlaps.start()
        }
    }

    fun link(task: WorkTask, predecessor: WorkTask) =
        planning.link(planning.ref(task), planning.ref(predecessor))

    fun unlink(task: WorkTask, link: Dependency) = planning.unlink(planning.ref(task), link)

    fun refreshed(rows: List<Pair<TaskRow, SpecSummary>>) {
        val fresh = rows.associate { it.first.task to it.first }
        jobs = jobs.map { fresh[it.task] ?: it }
        specs.info = specs.info + rows.associate { it.first.task.id to it.second }
    }

    fun show(w: Workspace, resume: TaskAction? = null, dashboardOpen: Boolean = false) {
        if (busy) return
        workflows.shown = false
        dashboard.close()
        overlaps.stop()
        trials.close()
        specs.reset()
        planning.form = null
        planning.page = 0
        if (!shown) showOverlaps = false
        shown = true
        review = null
        confirming = false
        if (repository != w.base) {
            title = ""
            goal = ""
            scope = ""
            branch = ""
        }
        creating = false
        action = null
        removal = null
        dependencies = TaskDependencies()
        jobs = emptyList()
        repository = null
        val id = w.scope.taskId
        work({ trees ->
            val owner = if (id == null) w.base else trees.read(id).origin
            val rows = catalog.rows(trees, owner)
            val info = rows.associate { it.task.id to specs.load(trees, it.task) }
            Triple(
                Triple(
                    owner,
                    rows,
                    DependencyStore(app.services, owner).read() to
                        app.services.projects.describe(owner.toRealPath()).key(),
                ),
                info,
                if (w.scope.gitEnabled) trees.readiness(owner) else GitReadiness.UNAVAILABLE,
            )
        }) { (snapshot, info, status) ->
            git = status
            val (owner, rows, data) = snapshot
            specs.info = info
            dependencies = data.first
            planning.project = data.second
            jobs = rows
            repository = owner
            workflows.attach(owner)
            overlaps.start()
            base =
                app.projects
                    .firstOrNull { it.base == owner }
                    ?.commits
                    ?.tree
                    ?.branch
                    .orEmpty()
                    .ifBlank { "HEAD" }
            if (dashboardOpen) dashboard.open()
            if (resume != null) manage(resume.task, resume.kind)
        }
    }

    fun close() {
        if (busy) return
        if (planning.form != null) {
            planning.form = null
            error = null
            return
        }
        if (action != null) {
            action = null
            removal = null
            error = null
            return
        }
        if (specs.editor != null) {
            specs.back()
            return
        }
        if (workflows.shown && !trials.shown) {
            workflows.shown = false
            return
        }
        if (dashboard.shown || workflows.shown) {
            if (trials.shown) {
                trials.close()
                if (workflows.shown) workflows.desk?.refresh() else dashboard.open()
            } else if (review != null) {
                review = null
                confirming = false
            } else dashboard.close()
            error = null
            return
        }
        overlaps.stop()
        trials.close()
        shown = false
        app.focusComposer()
    }

    fun create() {
        val owner = repository ?: return
        val ref = base.trim()
        val name = title
        val prompt = goal
        val plan = scope
        val newBranch = branch
        work({ it.create(owner, ref, name, prompt, newBranch, plan) }) {
            title = ""
            goal = ""
            scope = ""
            branch = ""
            creating = false
            jobs = listOf(TaskRow(it, null)) + jobs
            open(it)
            overlaps.start()
        }
    }

    fun open(task: WorkTask, studio: Boolean = false, after: (Workspace) -> Unit = {}) {
        work({ trees ->
            trees.verify(task)
            catalog.history(task)
        }) { history ->
            app.openProject(task.dir, task = task, history = history)
            val opened = live(task) ?: return@work
            specs.reset()
            dashboard.close()
            close()
            if (studio) app.bottom = Bottom.AGENTS
            after(opened)
        }
    }

    fun quote(task: WorkTask, text: String) {
        open(task) { workspace ->
            if (workspace.chat?.id == task.id && !workspace.inUse) {
                workspace.selection.takeGrant()
                workspace.draft.quote(text)
            } else
                app.flash(
                    tr(
                        "Task unavailable. Draft unchanged.",
                        "Задача недоступна. Черновик не изменён.",
                    )
                )
        }
    }

    var review by mutableStateOf<TaskDiff?>(null)
    var confirming by mutableStateOf(false)

    fun inspect(task: WorkTask) {
        confirming = false
        val current = jobs.firstOrNull { it.task == task }?.let(::progress) ?: return
        work({ TaskReview(it).inspect(task) to specs.load(it, task) }) { (view, info) ->
            specs.info = specs.info + (task.id to info)
            reviewProgress = current
            review = view
        }
    }

    fun decide(view: TaskDiff, accepted: Boolean) {
        val task = view.task
        if (review != view || confirming) return
        val current = jobs.firstOrNull { it.task == task }?.let(::progress) ?: return
        if (reviewProgress != current || live(task)?.inUse == true) {
            error = tr("Finish work and compare again.", "Завершите работу и сравните заново.")
            return
        }
        work({ DependencyStore(app.services, task.origin).decide(it, view, current, accepted) }) {
            dependencies = it
            review = null
            showOverlaps = false
            overlaps.start()
        }
    }

    fun compare(view: TaskDiff, path: String) {
        work({ TaskReview(it).versions(view, path) }) { (before, after) ->
            open(view.task) { it.editor.show(Tab.Versions(path, view.task.base, before, after)) }
        }
    }

    fun accept(view: TaskDiff) {
        if (view != review || !confirming) return
        confirming = false
        val task = view.task
        val owner = app.projects.firstOrNull { it.base == task.origin }
        if (owner?.inUse == true || live(task)?.inUse == true || unresolved(task)) {
            error =
                tr(
                    "Finish active work and save edits in both folders.",
                    "Завершите работу и сохраните правки в обеих папках.",
                )
            return
        }
        val current = jobs.firstOrNull { it.task == task }?.let(::progress) ?: return
        val reviewed = reviewProgress
        work({ trees ->
            val checker = TaskReview(trees)
            checker.accept(view, true) {
                SpecStore(app.services, task.origin).requireReady(task, view.source, false)
            }
            runCatching {
                if (current.reviewable && current == reviewed) {
                    val merged = checker.inspect(task)
                    check(merged.integrated && merged.source == view.source)
                    DependencyStore(app.services, task.origin).decide(trees, merged, current, true)
                } else null
            }
        }) { result ->
            owner?.filesChanged()
            owner?.refreshGit()
            result.getOrNull()?.let { dependencies = it }
            review = null
            overlaps.start()
            if (result.isSuccess) inspect(task)
            else {
                error =
                    tr(
                        "Merged locally. Could not save the decision. Refresh and review again.",
                        "Локальное слияние выполнено. Решение не сохранено. Обновите список и проверьте результат.",
                    )
            }
        }
    }

    fun name(task: WorkTask) =
        dependencies.names[task.id]
            ?: live(task)?.chat?.title
            ?: jobs.find { it.task == task }?.saved?.title
            ?: task.title

    fun rename(task: WorkTask, name: String) {
        val owner = repository ?: return
        if (jobs.none { it.task == task }) return
        work({ DependencyStore(app.services, owner).rename(it, task, name) }) {
            dependencies = it
            action = null
        }
    }

    fun manage(task: WorkTask, kind: Management) {
        if (busy || jobs.none { it.task == task }) return
        error = null
        removal = null
        action = TaskAction(task, kind)
        if (kind == Management.DELETE && live(task) == null && !unresolved(task))
            work({ TaskRemoval(it).preview(task) }) { removal = it }
    }

    fun closeFolder(task: WorkTask) {
        val workspace = live(task) ?: return
        if (busy || workspace.inUse || development.busy(task) || unresolved(task)) return
        app.closeProject(workspace) {
            app.openProject(task.origin)
            app.workspace?.let { show(it, action) }
        }
    }

    fun remove(plan: RemovalPlan, branch: Boolean, chat: Boolean) {
        val task = plan.task
        if (
            busy ||
                removal != plan ||
                action != TaskAction(task, Management.DELETE) ||
                live(task) != null ||
                unresolved(task) ||
                development.busy(task)
        )
            return
        removal = null
        work({ TaskRemoval(it).remove(plan, true, branch, chat) }) { notices ->
            action = null
            review = null
            jobs = jobs.filterNot { it.task == task }
            overlaps.start()
            if (notices.isNotEmpty()) error = notices.joinToString("\n")
        }
    }

    fun cancel() = operation?.cancel()

    fun <T> work(run: (TaskTrees) -> T, done: (T) -> Unit) = work({}, run, done)

    fun <T> work(failed: () -> Unit, run: (TaskTrees) -> T, done: (T) -> Unit) {
        if (busy) return
        error = null
        val token = Cancel()
        operation = token
        app.background {
            val trees = TaskTrees(app.services, token)
            val result = runCatching { run(trees) }
            app.ui {
                operation = null
                if (trees.skippedRecords)
                    error =
                        tr(
                            "Some local task records could not be read. Check the task-links folder.",
                            "Часть локальных записей задач не удалось прочитать. Проверьте папку task-links.",
                        )
                result.fold(done) {
                    failed()
                    error =
                        if (token.isCancelled)
                            tr(
                                "Interrupted. Refresh to check Git.",
                                "Прервано. Обновите, чтобы проверить Git.",
                            )
                        else Secrecy.mask(it.message ?: it.javaClass.simpleName)
                }
            }
        }
    }
}

internal enum class Management {
    RENAME,
    ARCHIVE,
    DELETE,
}

internal data class TaskAction(val task: WorkTask, val kind: Management)
