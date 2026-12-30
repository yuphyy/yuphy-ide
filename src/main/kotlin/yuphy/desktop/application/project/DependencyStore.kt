// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import com.google.gson.Gson
import java.nio.file.Files
import java.nio.file.Path
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.git.*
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

    fun add(trees: TaskTrees, task: WorkTask, predecessor: WorkTask): TaskDependencies {
        for (item in listOf(task, predecessor)) {
            local(item)
            trees.verify(item)
            check(TaskCatalog(app).history(item).chats.none { it.archived }) {
                tr("An archived task cannot be linked.", "Задачу из архива связать нельзя.")
            }
        }
        return update { it.add(task, predecessor) }
    }

    fun remove(task: WorkTask, link: Dependency): TaskDependencies {
        local(task)
        require(link.task == task.id)
        return update { it.remove(link) }
    }

    /** Display aliases must not change the immutable task signed into approved specifications. */
    fun rename(trees: TaskTrees, task: WorkTask, title: String): TaskDependencies {
        local(task)
        val name = title.trim()
        require(name.length in 1..120 && name.none { it.isISOControl() }) {
            tr("Enter a name of up to 120 characters.", "Введите название до 120 символов.")
        }
        check(trees.read(task.id) == task)
        return update { it.copy(names = it.names + (task.id to name)) }
    }

    fun archive(trees: TaskTrees, task: WorkTask, archived: Boolean): TaskDependencies {
        local(task)
        check(trees.read(task.id) == task)
        var saved: TaskDependencies? = null
        app.projects.whileClosed(task.dir) {
            if (archived) TaskCatalog(app).requireFinished(task)
            saved = update {
                it.copy(archived = if (archived) it.archived + task.id else it.archived - task.id)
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
