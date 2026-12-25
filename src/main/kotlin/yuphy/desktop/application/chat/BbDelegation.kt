// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import java.io.IOException
import yuphy.desktop.application.ChangeRecorder
import yuphy.desktop.application.ProjectScope
import yuphy.desktop.common.event
import yuphy.desktop.common.objects
import yuphy.desktop.common.text
import yuphy.desktop.common.tr
import yuphy.desktop.domain.bb.DelegationProtocol
import yuphy.desktop.domain.chat.Chat
import yuphy.engine.AgentEngine
import yuphy.engine.TeamOrder
import yuphy.engine.api.Access
import yuphy.engine.api.TeamSetup
import yuphy.engine.change.FileJournal

/**
 * Gives tasks of an agent of bb that leads the team to this team, see [DelegationProtocol].
 *
 * @param filesChanged files of the project are different now
 */
internal class BbDelegation(
    private val scope: ProjectScope,
    private val engine: AgentEngine,
    private val chat: Chat,
    private val run: RunningAnswer,
    private val recorder: ChangeRecorder,
    private val saveChats: () -> Unit,
    private val filesChanged: () -> Unit,
    private val roster: TeamSetup,
) {
    private val answer = run.message
    private var given = 0
    private var unreadable = 0

    /**
     * Does what the agent has asked for in its last words. Returns its next message, or null when
     * it has answered the user.
     */
    fun next(words: String): String? {
        val orders = DelegationProtocol.read(words)
        val broken = orders.broken
        if (orders.tasks.isEmpty() && broken == null) return null
        hideBlocks()
        if (orders.tasks.isEmpty())
            return if (++unreadable > MAX_UNREADABLE) null
            else DelegationProtocol.unreadable(broken!!)
        if (given >= DelegationProtocol.MAX_TASKS) {
            val n = DelegationProtocol.MAX_TASKS
            scope.ui {
                answer.notes.add(
                    tr(
                        "The agent has handed over $n tasks in one answer, so the program has stopped it here.",
                        "Агент раздал $n поручений за один ответ, и программа остановила его здесь.",
                    )
                )
            }
            return null
        }
        return DelegationProtocol.outcome(
            orders.tasks.take(MAX_AT_ONCE).map { titleOf(it) to carryOut(it) }
        )
    }

    private fun titleOf(task: JsonObject) =
        task.text("title").ifEmpty { task.text("task").take(60) }

    /** The user sees steps of the team instead of the blocks. */
    private fun hideBlocks() =
        scope.ui {
            for (p in answer.parts) if (p.type == "text") p.text = DelegationProtocol.hide(p.text)
            scope.changed()
        }

    private fun carryOut(task: JsonObject): String {
        given++
        val lead = answer.bbTask!!
        val order =
            TeamOrder(
                "d$given",
                task,
                lead.server,
                lead.pick,
                lead.effort,
                Access.of(lead.access) ?: Access.READ,
            )
        val outcome = Outcome()
        val call = EngineCall { events ->
            engine.delegate(scope.project, chat.id, order, roster, events)
        }
        run.teamTask = call
        try {
            run.checkStopped()
            call.run { if (!outcome.take(it)) show(it) }
        } finally {
            run.teamTask = null
        }
        outcome.files?.let(::joinChanges)
        if (outcome.stopped) throw IOException("stopped")
        run.checkStopped()
        return outcome.text.ifEmpty { "The task was not done: the team gave no answer." }
    }

    /** What a task has ended with; everything else is for the chat. */
    private class Outcome {
        var text = ""
        var stopped = false
        var files: JsonArray? = null

        /** Returns false when the user should see the event. */
        fun take(event: JsonObject): Boolean {
            when (event.text("type")) {
                "result" -> text = event.text("text")
                "error" -> text = event.text("message")
                "stopped" -> stopped = true
                "edited" -> files = event.getAsJsonArray("files")
                "start",
                "files",
                "done" -> {}
                else -> return false
            }
            return true
        }
    }

    private fun show(event: JsonObject) =
        scope.ui {
            if (run.builder.take(event)) {
                saveChats()
                scope.services.callUser()
            }
            scope.changed()
        }

    /**
     * The changes of the team and of the agent are one list, and every file is taken back to what
     * it was before the question.
     */
    private fun joinChanges(files: JsonArray) {
        val dir = AgentEngine.chatDir(scope.services, scope.project.key(), chat.id)
        for (f in files.objects()) FileJournal.find(dir, f.text("run"), f.get("n").asInt)?.let {
            recorder.remember(it.file(), it.before())
        }
        val all = recorder.save()
        scope.ui {
            run.builder.take(event("edited") { add("files", all) })
            filesChanged()
        }
    }

    private companion object {
        /** So many times the agent may write its block anew. */
        const val MAX_UNREADABLE = 2
        const val MAX_AT_ONCE = 6
    }
}
