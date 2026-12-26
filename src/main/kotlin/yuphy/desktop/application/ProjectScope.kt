// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application

import java.io.IOException
import java.nio.file.Path
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import yuphy.engine.api.ProjectInfo
import yuphy.engine.common.Product

/**
 * What all parts of an open project share: its place, its threads and messages for the user.
 *
 * Everything in the parts is called on the thread of the interface; slow work goes to the
 * background and comes back through [ui].
 *
 * @param interfaceThread runs work on the thread of the interface
 * @param changed tells the window that something looks different now
 */
class ProjectScope(
    val services: AppServices,
    val project: ProjectInfo,
    private val interfaceThread: (() -> Unit) -> Unit,
    val changed: () -> Unit,
) {
    @Volatile
    var disposed = false
        private set

    private val pool =
        Executors.newCachedThreadPool { Thread(it, "${Product.ID} work").apply { isDaemon = true } }
    private val timer =
        Executors.newSingleThreadScheduledExecutor {
            Thread(it, "${Product.ID} timer").apply { isDaemon = true }
        }

    val base: Path = project.base()
    /** Ordinary conversations: no project, no commands, no git. */
    val talk: Boolean = project.talk()
    val taskId = if (services.taskWorkspace(project)) base.fileName.toString() else null
    val gitEnabled: Boolean
        get() = services.gitEnabled(project)

    /** The place for everything the program keeps about the project. */
    val dataDir: Path = services.dataDir().resolve(project.key())

    /** A short message for the user at the bottom of the chat. */
    var flash: String? = null
        private set

    fun flash(text: String?) {
        flash = text
        changed()
        if (text != null) later(8000) { if (flash == text) flash(null) }
    }

    /** Comes back to the thread of the interface; late results of a closed project are dropped. */
    fun ui(work: () -> Unit) = interfaceThread { if (!disposed) work() }

    /** Does [work] on the thread of the interface after a while. */
    fun later(millis: Long, work: () -> Unit): ScheduledFuture<*>? =
        if (disposed) null else timer.schedule({ ui(work) }, millis, TimeUnit.MILLISECONDS)

    /** Runs slow work. @param problem tells the user what went wrong */
    fun background(problem: (String) -> Unit = { flash(it) }, work: () -> Unit) = execute {
        try {
            work()
        } catch (e: Exception) {
            if (e !is IOException) services.log("Background work failed", e)
            ui { problem(e.message ?: e.toString()) }
        }
    }

    /** Runs work that deals with its problems itself. */
    fun execute(work: () -> Unit) = pool.execute(work)

    fun dispose() {
        disposed = true
        timer.shutdownNow()
    }
}
