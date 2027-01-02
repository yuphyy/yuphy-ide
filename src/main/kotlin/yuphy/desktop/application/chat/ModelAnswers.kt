// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import java.io.IOException
import yuphy.desktop.application.ProjectScope
import yuphy.desktop.common.tr
import yuphy.desktop.domain.chat.Chat
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.domain.chat.PendingMessage
import yuphy.desktop.domain.chat.missedMessages
import yuphy.desktop.domain.settings.Connection
import yuphy.engine.AgentEngine
import yuphy.engine.EngineException
import yuphy.engine.Question
import yuphy.engine.api.Access
import yuphy.engine.api.TeamSetup

/**
 * Asks models of providers: the engine of this program works with them.
 *
 * @param branch the branch the project is on now, or an empty string
 * @param ended is called on the thread of the interface; the last argument says what went wrong
 */
internal class ModelAnswers(
    private val scope: ProjectScope,
    private val chats: Conversations,
    private val commands: ChatCommands,
    private val running: RunningAnswers,
    private val engine: AgentEngine,
    private val branch: () -> String,
    private val ended: (Chat, String?) -> Unit,
    private val guard: DispatchCheck,
) {
    private val app = scope.services
    private val attached = AttachedFiles(engine, scope.project)

    private var completion: Pair<Message, (Message, Boolean) -> Unit>? = null

    internal fun submitApproved(
        selection: ModelSelection,
        request: ApprovedRequest,
        done: (Message, Boolean) -> Unit,
    ): Boolean {
        val chat = chats.current ?: return false
        if (
            scope.taskId != request.version.task.id ||
                chat.id != scope.taskId ||
                chat in running ||
                !scope.canRun(chat, approved = true) ||
                selection.fullOnce ||
                completion != null
        )
            return false
        selection.settle(chat)
        send(chat, PendingMessage(request.prompt, emptyList()), approved = request)
        val run = checkNotNull(running[chat])
        run.target = selection.target(chat)
        run.access = chat.access.ifEmpty { scope.services.settings.value.access }
        completion = run.message to done
        selection.recall()
        return true
    }

    fun send(
        chat: Chat,
        sent: PendingMessage,
        snapshot: SharedSnapshot? = null,
        approved: ApprovedRequest? = null,
    ) {
        val fixed = scope.taskId?.let { TaskProvider(app, snapshot, approved?.steps) }
        val connection = app.settings.value.connection(chat.connection)
        chat.connection = connection.id
        if (!connection.retains(chat.model)) chat.model = ""
        val question = sent.toMessage()
        chats.add(chat, question, answerOf(connection, chat))

        val request = commands.read(sent.text)
        val once = sent.fullOnce != null && !scope.talk
        val access =
            if (approved != null) approved.access
            else if (once) Access.FULL
            else Access.of(chat.access) ?: app.settings.value.config().access()
        val model = chat.model
        val effort = chat.effort
        val team = !chat.alone && !scope.talk
        val setup = if (team) app.settings.value.team(chat.teamId) else TeamSetup.NONE
        val roster = setup.forRequest(approved != null)
        app.rememberTeam(chat.messages.last(), chat.teamId, roster)
        val title = chat.title
        val teamKey = if (team) "team-" + chat.teamId else "alone"
        val recipient = connection.id + "/" + model.ifBlank { connection.model.trim() }
        val moved = branchNote(chat)
        val news = whatOthersSaid(chat)
        val run = running.begin(chat, chat.messages.last(), WorkPlace.of(scope.talk, null), once)
        chats.save(true)
        scope.changed()
        scope.execute {
            val problem = problemOf {
                fixed?.verify(
                    scope,
                    chat.id,
                    recipient,
                    teamKey,
                    approved?.version,
                    approved?.head.orEmpty(),
                    approved?.planStamp,
                    guard,
                )
                run.checkStopped()
                val files = attached.prepare(chat, sent, connection.id, run.preparation)
                run.preparation.check()
                val before = moved + files.names
                scope.ui { question.pre = before }
                val prompt = news + before + request.words
                val chosen =
                    Question(
                        prompt,
                        request.command,
                        connection.id,
                        model,
                        effort,
                        access,
                        team,
                        title,
                        files.links,
                    )
                ask(chat.id, run, chosen, roster, fixed)
            }
            scope.ui {
                // Consume the matching continuation before publishing completion to other
                // listeners.
                val next = completion?.takeIf { it.first === run.message }
                if (next != null) completion = null
                ended(chat, problem)
                next?.second?.invoke(run.message, run.stopping)
            }
        }
    }

    private fun answerOf(connection: Connection, chat: Chat) =
        Message().also {
            it.role = Message.ASSISTANT
            it.status = tr("Thinking…", "Думает…")
            it.started = System.currentTimeMillis()
            it.since = it.started
            it.effort = chat.effort
            if (app.settings.value.more.isNotEmpty()) it.by = connection.name.trim()
        }

    /** The model remembers files of the branch it has worked on. */
    private fun branchNote(chat: Chat): String {
        val now = branch()
        if (now.isEmpty()) return ""
        val old = chat.branch
        chat.branch = now
        if (old.isEmpty() || old == now) return ""
        return tr(
            "(The project is on the branch $now now, it was on $old before. Read the files again.)",
            "(Проект теперь в ветке $now, раньше был в $old. Прочитай файлы заново.)",
        ) + "\n\n"
    }

    /** Agents of bb may have answered since the last time. */
    private fun whatOthersSaid(chat: Chat): String {
        val before = chat.messages.dropLast(2)
        val known =
            if (chat.seen >= 0) chat.seen
            else before.indexOfLast { it.byAgent && it.bbTask == null } + 1
        return missedMessages(before, known) { it.bbTask == null }
    }

    private fun ask(
        chatId: String,
        run: RunningAnswer,
        question: Question,
        roster: TeamSetup,
        fixed: TaskProvider?,
    ) {
        val call = EngineCall { events ->
            engine.ask(
                scope.project,
                chatId,
                question,
                roster,
                { run.guidance.take() },
                events,
                fixed ?: app,
            )
        }
        run.question = call
        run.checkStopped()
        call.run { event ->
            scope.ui {
                if (run.builder.take(event)) chats.save()
                scope.changed()
            }
        }
    }

    /** Runs the work of an answer and returns what went wrong, for the user. */
    private fun problemOf(work: () -> Unit): String? =
        try {
            work()
            null
        } catch (e: yuphy.engine.common.Cancel.Cancelled) {
            "stopped"
        } catch (e: Exception) {
            if (e !is IOException) app.log("The question failed", e)
            if (e is EngineException || e is TaskFailure || e is AttachmentFailure) e.message
            else tr("The answer was cut off. Try again.", "Ответ оборвался. Попробуйте ещё раз.")
        }
}
