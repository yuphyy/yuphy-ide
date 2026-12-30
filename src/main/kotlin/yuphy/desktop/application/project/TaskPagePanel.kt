// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.nio.file.Files
import java.nio.file.StandardOpenOption.CREATE_NEW
import java.util.concurrent.Semaphore
import java.util.concurrent.atomic.AtomicBoolean
import yuphy.desktop.application.chat.chatProblem
import yuphy.desktop.common.tr
import yuphy.desktop.common.writeAtomically
import yuphy.engine.api.Access
import yuphy.engine.common.Cancel
import yuphy.engine.mcp.TaskMcp

/** One UI owner per workspace. Closing a view revokes its preview and any pending callbacks. */
internal class TaskPagePanel(private val workspace: Workspace) {
    private val scope = workspace.scope
    private var pending: Cancel? = null
    private var session: TaskPages? = null
    private var expiry: java.util.concurrent.ScheduledFuture<*>? = null
    var shown = false
        private set

    val busy
        get() = pending != null

    var preview: PagePreview? = null
        private set

    var result: TaskMcp.Result? = null
        private set

    var problem: String? = null
        private set

    private fun access() =
        Access.of(workspace.selection.access) ?: scope.services.settings.value.config().access()

    private fun active() =
        scope.taskId != null &&
            workspace.chat?.id == scope.taskId &&
            workspace.chat?.let { !it.archived && scope.chatProblem(it) == null } == true &&
            workspace.selection.bb == null &&
            !scope.disposed

    fun show() {
        if (active()) {
            shown = true
            scope.changed()
        } else scope.flash(tr("Open a local task chat first.", "Откройте чат локальной задачи."))
    }

    fun close() {
        if (!shown) return
        shown = false
        clear()
    }

    fun clear() {
        pending?.cancel()
        pending = null
        expiry?.cancel(false)
        expiry = null
        session = null
        preview = null
        result = null
        problem = null
        scope.changed()
    }

    fun prepare(choice: PageChoice) {
        if (!shown || busy || !active()) return
        clear()
        val pages = TaskPages(scope, access())
        session = pages
        run(pages, null) { stop ->
            val prepared = pages.prepare(choice, stop)
            val publish: () -> Unit = {
                preview = prepared
                expiry =
                    scope.later(120_000) {
                        if (preview === prepared) {
                            clear()
                            problem =
                                tr(
                                    "Preview expired. Check again.",
                                    "Время подтверждения истекло. Повторите проверку.",
                                )
                            scope.changed()
                        }
                    }
            }
            publish
        }
    }

    fun confirm(approved: PagePreview) {
        val pages = session ?: return
        if (!shown || approved !== preview || busy) return
        preview = null
        expiry?.cancel(false)
        if (!active() || pages.access != access() || !pages.current()) {
            problem = stalePage
            scope.changed()
            return
        }
        run(pages, approved) { stop ->
            val data = pages.execute(approved, stop, true)
            val publish: () -> Unit = { result = data }
            publish
        }
    }

    private fun run(pages: TaskPages, approved: PagePreview?, work: (Cancel) -> () -> Unit) {
        val stop = Cancel()
        val timedOut = AtomicBoolean(false)
        val access = pages.access
        pending = stop
        scope.changed()
        val timer =
            scope.later(30_000) {
                if (pending === stop) {
                    timedOut.set(true)
                    stop.cancel()
                }
            }
        scope.execute {
            val acquired = slots.tryAcquire()
            val outcome = runCatching {
                if (!acquired)
                    throw PageProblem(
                        tr(
                            "Both readers are busy. Try again.",
                            "Уже идут две проверки. Повторите позже.",
                        )
                    )
                if (approved == null) work(stop)
                else record(approved, stop, timedOut) { work(stop) }
            }
            if (acquired) slots.release()
            timer?.cancel(false)
            scope.ui {
                if (pending !== stop) return@ui
                pending = null
                val error = outcome.exceptionOrNull()
                problem =
                    when {
                        timedOut.get() ->
                            tr(
                                "Reading timed out. Nothing was sent.",
                                "Время чтения истекло. Ничего не отправлено.",
                            )
                        stop.isCancelled || !active() || access != access() || !pages.current() ->
                            stalePage
                        error is PageProblem -> error.reason
                        error is TaskMcp.ToolFailure ->
                            tr("The local tool failed.", "Ошибка локального инструмента.")
                        error != null -> stalePage
                        else -> null
                    }
                if (problem == null) outcome.getOrThrow().invoke()
                scope.changed()
            }
        }
    }

    /**
     * Never restore grants or the selected text. An interrupted receipt cannot authorize replay.
     */
    private fun record(
        approved: PagePreview,
        stop: Cancel,
        timedOut: AtomicBoolean,
        work: () -> () -> Unit,
    ): () -> Unit {
        val root = Files.createDirectories(scope.services.dataDir()).toRealPath()
        val folder = root.resolve(scope.project.key()).resolve("task-mcp")
        val file = folder.resolve(approved.call.id() + ".txt")
        check(yuphy.engine.file.TaskFiles.safe(root, file))
        Files.createDirectories(folder)
        check(folder.toRealPath() == folder)
        val method = approved.choice.method.id
        Files.writeString(file, "$method pending", CREATE_NEW)
        val outcome = runCatching {
            stop.check()
            work()
        }
        val status =
            when {
                timedOut.get() -> "timeout"
                stop.isCancelled -> "cancelled"
                outcome.isFailure -> "failed"
                else -> "completed"
            }
        writeAtomically(file, "$method $status")
        return outcome.getOrThrow()
    }

    private companion object {
        val slots = Semaphore(2)
    }
}
