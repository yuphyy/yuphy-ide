// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.state

import androidx.compose.runtime.*
import java.nio.file.Path
import yuphy.desktop.application.editor.Tab
import yuphy.desktop.application.git.TaskDiff
import yuphy.desktop.application.git.TaskReview
import yuphy.desktop.application.git.TaskTrees
import yuphy.desktop.application.git.WorkTask
import yuphy.desktop.application.project.*
import yuphy.desktop.common.tr
import yuphy.engine.common.Cancel
import yuphy.engine.common.Secrecy

/** Owned by the window so a redraw cannot start another Git operation. */
internal class TaskBoard(private val app: App) {
    private val catalog = TaskCatalog(app.services)
    val overlaps = OverlapWatch(app, this)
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

    var creating by mutableStateOf(false)
    var removing by mutableStateOf<WorkTask?>(null)
    var base by mutableStateOf("")
    var title by mutableStateOf("")
    var goal by mutableStateOf("")
    var scope by mutableStateOf("")
    var branch by mutableStateOf("")

    fun live(task: WorkTask) = app.projects.firstOrNull { it.base == task.dir }

    fun show(w: Workspace) {
        if (busy) return
        overlaps.stop()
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
        removing = null
        jobs = emptyList()
        repository = null
        val id = w.scope.taskId
        work({ trees ->
            val owner = if (id == null) w.base else trees.read(id).origin
            owner to catalog.rows(trees, owner)
        }) { (owner, rows) ->
            jobs = rows
            repository = owner
            overlaps.start()
            base =
                app.projects
                    .firstOrNull { it.base == owner }
                    ?.commits
                    ?.tree
                    ?.branch
                    .orEmpty()
                    .ifBlank { "HEAD" }
        }
    }

    fun close() {
        if (busy) return
        overlaps.stop()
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
            close()
            if (studio) app.bottom = Bottom.AGENTS
            after(opened)
        }
    }

    var review by mutableStateOf<TaskDiff?>(null)
    var confirming by mutableStateOf(false)

    fun inspect(task: WorkTask) {
        confirming = false
        work({ TaskReview(it).inspect(task) }) { review = it }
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
        if (owner?.inUse == true || live(task)?.inUse == true) {
            error =
                tr(
                    "Finish active work and save edits in both folders.",
                    "Завершите работу и сохраните правки в обеих папках.",
                )
            return
        }
        work({ TaskReview(it).accept(view, true) }) {
            owner?.filesChanged()
            owner?.refreshGit()
            inspect(task)
        }
    }

    fun remove(task: WorkTask) {
        if (removing != task) return
        removing = null
        work({ it.remove(task, true) }) {
            review = null
            jobs = jobs.filterNot { it.task == task }
            overlaps.start()
        }
    }

    fun cancel() {
        operation?.cancel()
    }

    fun <T> work(run: (TaskTrees) -> T, done: (T) -> Unit) {
        if (busy) return
        error = null
        val token = Cancel()
        operation = token
        app.background {
            val result = runCatching { run(TaskTrees(app.services, token)) }
            app.ui {
                operation = null
                result.fold(done) {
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
