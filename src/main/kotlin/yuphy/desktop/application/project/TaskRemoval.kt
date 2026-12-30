// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import yuphy.desktop.application.git.TaskTrees
import yuphy.desktop.application.git.WorkTask
import yuphy.desktop.common.tr

internal data class RemovalPlan(
    val task: WorkTask,
    val head: String,
    val target: String,
    val targetRef: String?,
    val history: String?,
    val merged: Boolean,
)

internal class TaskRemoval(private val trees: TaskTrees) {
    private val app = trees.app
    private val catalog = TaskCatalog(app)

    private val stale
        get() =
            tr(
                "Task or project changed. Refresh and confirm again.",
                "Задача или проект изменились. Обновите список и подтвердите заново.",
            )

    private fun history(task: WorkTask): String? {
        val file = catalog.historyPath(task)
        if (Files.notExists(file, NOFOLLOW_LINKS)) return null
        check(
            Files.isRegularFile(file, NOFOLLOW_LINKS) &&
                file.toRealPath() == app.home.toRealPath().resolve(app.home.relativize(file))
        ) {
            stale
        }
        val fingerprint = digestOf(Files.readString(file))
        catalog.requireFinished(task)
        return fingerprint
    }

    private fun inspect(task: WorkTask): RemovalPlan {
        val head = trees.head(task.dir)
        val target = trees.head(task.origin)
        val ref = targetRef(task)
        return RemovalPlan(
            task,
            head,
            target,
            ref,
            history(task),
            ref != null && merged(task, head, target),
        )
    }

    // A detached HEAD is not a lasting reference to the commits after the next checkout.
    private fun targetRef(task: WorkTask): String? {
        val ref = trees.result(task.origin, "symbolic-ref", "--quiet", "HEAD")
        return if (ref.code() != 0) null
        else
            ref.text().trimEnd().takeIf {
                it.startsWith("refs/heads/") && it != "refs/heads/" + task.branch
            }
    }

    private fun merged(task: WorkTask, head: String, target: String) =
        trees.result(task.origin, "merge-base", "--is-ancestor", head, target).code() == 0

    fun preview(task: WorkTask): RemovalPlan {
        var plan: RemovalPlan? = null
        app.projects.whileClosed(task.dir) {
            trees.verify(task)
            trees.clean(task.dir, ignored = true)
            plan = inspect(task)
        }
        return checkNotNull(plan)
    }

    /** A failure after Git removed the worktree must not invite another removal attempt. */
    fun remove(
        plan: RemovalPlan,
        confirmed: Boolean,
        branch: Boolean = false,
        chat: Boolean = false,
    ): List<String> {
        check(confirmed) { tr("Confirm removal first", "Подтвердите удаление") }
        val task = plan.task
        val notices = mutableListOf<String>()
        app.projects.whileClosed(task.dir) {
            trees.verify(task)
            check(
                inspect(task) == plan && (!branch || plan.merged) && (!chat || plan.history != null)
            ) {
                stale
            }
            trees.removeClosed(task)
            if (branch)
                runCatching {
                        val ref = "refs/heads/" + task.branch
                        check(
                            trees.run(task.origin, "rev-parse", "--verify", ref) == plan.head &&
                                trees.head(task.origin) == plan.target &&
                                targetRef(task) == plan.targetRef &&
                                merged(task, plan.head, plan.target)
                        ) {
                            stale
                        }
                        trees.run(task.origin, "branch", "-d", "--", task.branch)
                    }
                    .onFailure {
                        notices +=
                            tr(
                                "Folder removed. Check the local branch in Git.",
                                "Папка удалена. Проверьте локальную ветку в Git.",
                            ) + " " + task.branch
                    }
            if (chat)
                runCatching {
                        trees.cancel.check()
                        check(history(task) == plan.history) { stale }
                        Files.delete(catalog.historyPath(task))
                    }
                    .onFailure {
                        notices +=
                            tr(
                                "Folder removed. Chat history could not be removed.",
                                "Папка удалена. Не удалось удалить историю чата.",
                            )
                    }
        }
        return notices
    }
}
