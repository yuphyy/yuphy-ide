// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.bb

import com.google.gson.JsonObject
import java.io.IOException
import yuphy.desktop.application.AppServices
import yuphy.desktop.common.text
import yuphy.desktop.domain.bb.BbException
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.domain.bb.BbTask
import yuphy.desktop.domain.bb.LocalProjectState
import yuphy.engine.common.Cancel

/**
 * One question to an agent of bb and its answer: no project, no files, and nothing stays in the
 * list of bb.
 */
class BbOneShot(
    private val app: AppServices,
    private val server: BbServer,
    private val title: String,
    private val cancel: Cancel,
) {
    fun ask(prompt: String): String {
        val task = BbTask().also { it.server = server.id }
        // a folder of its own: with a project of bb the agent would begin to work with it; and it
        // asks about commands, whatever bb allows by itself
        val run =
            BbTaskRun(app, server.copy(mirror = true, project = "", mode = "accept-edits"), task)
        val words = LastWords()
        // the user does not wait for the end there
        val stop = Runnable { run.abort() }
        cancel.onCancel(stop)
        try {
            run.run(prompt, LocalProjectState.unknown(talk = true), title, GitAuthor.PROGRAM, {}) {
                e ->
                words.take(e)
                if (e.text("type") == "step" && e.text("state") == "wait") refuse(run, e)
            }
        } catch (e: IOException) {
            cancel.check()
            throw e
        } finally {
            cancel.remove(stop)
            if (task.thread.isNotEmpty()) daemon("answer") { runCatching { putAway(task) } }
        }
        cancel.check()
        words.problem?.let { throw BbException(it) }
        return words.text
    }

    /** It was asked for words only, so there is nothing to allow. */
    private fun refuse(run: BbTaskRun, question: JsonObject) =
        daemon("answer") {
            runCatching {
                if (question.text("kind") in ASKS_FOR_WORDS) run.stop()
                else run.decide(question.text("id"), yes = false, grant = false, session = false)
            }
        }

    private fun putAway(task: BbTask) =
        app.bb.connect(server).use { client ->
            if (cancel.isCancelled) runCatching { client.ask("thread", "stop", task.thread) }
            client.ask("thread", "archive", task.thread)
        }

    companion object {
        /** Questions that cannot be answered with yes or no. */
        val ASKS_FOR_WORDS = setOf("bb-ask", "bb-answer", "bb-form")
    }
}
