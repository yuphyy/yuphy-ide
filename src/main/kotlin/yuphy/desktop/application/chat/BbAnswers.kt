// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import com.google.gson.JsonObject
import java.io.IOException
import yuphy.desktop.application.AnswerChangeRecorder
import yuphy.desktop.application.ProjectScope
import yuphy.desktop.application.bb.BbTaskRun
import yuphy.desktop.application.bb.ProjectMirror
import yuphy.desktop.application.bb.bbModelName
import yuphy.desktop.application.bb.bbProblem
import yuphy.desktop.common.tr
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.domain.bb.BbTask
import yuphy.desktop.domain.bb.LocalProjectState
import yuphy.desktop.domain.chat.Chat
import yuphy.desktop.domain.chat.EditedFile
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.domain.chat.PendingMessage
import yuphy.desktop.domain.chat.missedMessages
import yuphy.engine.AgentEngine
import yuphy.engine.api.Access
import yuphy.engine.api.TeamSetup
import yuphy.engine.common.Cancel

/** Asks agents of bb: they answer like models, but work on another computer. */
internal class BbAnswers(
    private val scope: ProjectScope,
    private val chats: Conversations,
    private val selection: ModelSelection,
    private val commands: ChatCommands,
    private val running: RunningAnswers,
    private val engine: AgentEngine,
    private val filesChanged: () -> Unit,
    private val ended: (Chat, String?) -> Unit,
) {
    private val app = scope.services
    private val attached = AttachedFiles(engine, scope.project)
    private val briefing = BbBriefing(scope)

    // -------------------------------------------------------------- sending --

    fun send(chat: Chat, sent: PendingMessage, server: BbServer) {
        val request = commands.read(sent.text)
        val chosen = server.with(chat.model, chat.effort)
        val mirror = server.mirror && !scope.talk
        val here = mirror && app.bb.worksHere(chosen)
        val earlier = earlierTask(chat, server, chosen, mirror, here)
        val news =
            missedMessages(chat.messages, earlier?.seen ?: 0) {
                it.bbTask != null && earlier != null && it.bbTask?.thread == earlier.thread
            }
        val once = sent.fullOnce != null
        val task = taskFor(chat, chosen, mirror, earlier, once)
        val takenBack = changesTakenBack(chat, task, earlier)
        val question = sent.toMessage()
        val answer =
            Message().also {
                it.role = Message.ASSISTANT
                it.started = System.currentTimeMillis()
                it.by =
                    if (chat.model.isEmpty()) server.title else app.bbModelName(server, chat.model)
                it.effort = chat.effort
                it.bbTask = task
            }
        chats.add(chat, question, answer)
        task.seen = chat.messages.size
        val roster =
            if (chat.alone || !mirror) TeamSetup.NONE else app.settings.value.team(chat.teamId)
        val leadership = briefing.leadership(task, roster)
        if (leadership.isNotEmpty()) app.rememberTeam(answer, chat.teamId, roster)
        start(
            chat,
            answer,
            chosen,
            roster.takeIf { leadership.isNotEmpty() },
            WorkPlace.of(scope.talk, chosen, here),
        ) { cancel, requestFiles ->
            val prepared =
                attached.prepare(chat, sent, chosen.id, cancel, bb = true, mirror = mirror)
            requestFiles.selected = prepared.links
            question.pre = prepared.names
            val order =
                if (request.command.isEmpty()) ""
                else commands.instructions(request.command) + "\n\n"
            news +
                briefing.write(
                    task,
                    earlier == null,
                    here,
                    takenBack,
                    leadership,
                    answer.teamId.orEmpty(),
                ) +
                question.pre +
                order +
                request.words
        }
    }

    /**
     * One task of bb belongs to one agent: another one begins its own and hears what has been said.
     */
    private fun earlierTask(
        chat: Chat,
        server: BbServer,
        chosen: BbServer,
        mirror: Boolean,
        here: Boolean,
    ): BbTask? {
        val last =
            chat.bbTasks[key(server, chosen)]
                ?: chat.bbTasks[server.id]
                ?: chat.messages
                    .lastOrNull {
                        it.bbTask?.server == server.id && it.bbTask?.thread?.isNotEmpty() == true
                    }
                    ?.bbTask
        return last?.takeIf {
            it.mirror == mirror &&
                it.filesOnly == (!scope.talk && !scope.gitEnabled) &&
                (!mirror || here == (it.path == scope.base.toString())) &&
                it.thread.isNotEmpty() &&
                (it.agent.isEmpty() && chat.model.isEmpty() || it.agent == chosen.agent)
        }
    }

    private fun key(server: BbServer, chosen: BbServer) =
        if (chosen.agent == server.agent) server.id else server.id + "/" + chosen.agent

    private fun taskFor(
        chat: Chat,
        chosen: BbServer,
        mirror: Boolean,
        earlier: BbTask?,
        once: Boolean,
    ): BbTask {
        val task = earlier?.continued() ?: BbTask()
        task.server = chosen.id
        task.agent = chosen.agent
        task.pick = chat.model
        task.effort = chat.effort
        task.mirror = mirror
        task.filesOnly = !scope.talk && !scope.gitEnabled
        val default = app.settings.value.config().access()
        task.access = accessForBb(chat, chosen, mirror, earlier, default, once)
        task.fullOnce = once
        return task
    }

    /** Changes of this agent the user has taken back since its last answer: paths of the files. */
    private fun changesTakenBack(chat: Chat, task: BbTask, earlier: BbTask?): List<String> {
        if (earlier == null) return emptyList()
        fun mark(e: EditedFile) =
            "undone:${e.run}:${e.n}" + if (e.undone) "" else ":blocks:${e.revertedBlocks}"
        val new =
            chat.messages
                .filter { it.bbTask?.thread == earlier.thread }
                .flatMap { it.edited }
                .filter { (it.undone || it.revertedBlocks > 0) && mark(it) !in task.handed }
        new.mapTo(task.handed, ::mark)
        return new.map { it.path }.distinct()
    }

    // ------------------------------------------------------------- the work --

    /**
     * Goes on looking after a task that works in bb by itself: after a break of the connection or a
     * new start of the program.
     */
    fun resume(chat: Chat, answer: Message) {
        val task = answer.bbTask ?: return
        val server = selection.server(task.server)
        if (server == null) {
            answer.error =
                tr(
                    "Restore the original bb server in Settings to continue this task.",
                    "Чтобы продолжить эту задачу, восстановите исходный сервер bb в настройках.",
                )
            scope.changed()
            return
        }
        if (chat in running) return
        answer.todo.clear()
        answer.notes = listOf(task.notice).filterTo(ArrayList()) { it.isNotEmpty() }
        answer.error = null
        answer.stopped = false
        answer.done = false
        val place =
            when {
                task.mirror ->
                    if (task.path == scope.base.toString()) WorkPlace.BB_COMPUTER
                    else WorkPlace.BB_COPY
                task.project == BbServer.PERSONAL -> WorkPlace.BB_CHAT
                else -> WorkPlace.BB_PROJECT
            }
        start(
            chat,
            answer,
            server.with(task.pick, task.effort),
            if (task.team.isEmpty()) null else app.settings.value.team(answer.teamId.orEmpty()),
            place,
            null,
        )
    }

    /**
     * @param words puts the question together in the background; null looks after a question that
     *   was sent earlier
     */
    private fun start(
        chat: Chat,
        answer: Message,
        server: BbServer,
        roster: TeamSetup?,
        place: WorkPlace,
        words: ((Cancel, BbTaskRun) -> String)?,
    ) {
        val task = answer.bbTask ?: return
        answer.status = tr("Connecting to bb…", "Подключаюсь к bb…")
        answer.since = System.currentTimeMillis()
        val run = running.begin(chat, answer, place, task.fullOnce)
        if (words == null) run.builder.replayBb(task.kept)
        chats.save(true)
        scope.changed()
        scope.execute {
            val recorder = AnswerChangeRecorder(app, scope.project, chat.id)
            val team =
                if (roster != null && roster.roles().isNotEmpty())
                    BbDelegation(
                        scope,
                        engine,
                        chat,
                        run,
                        recorder,
                        chats::save,
                        filesChanged,
                        roster,
                    )
                else null
            val mirror = if (task.mirror) ProjectMirror(app, scope.project, server) else null
            val question =
                BbTaskRun(
                    app,
                    server,
                    task,
                    mirror,
                    chat.id,
                    AgentEngine.chatDir(app, scope.project.key(), chat.id),
                    recorder,
                    team?.let { it::next },
                )
            question.takeGuidance = { deliver -> run.guidance.take(deliver) }
            val problem = problemOf {
                run.question = question
                run.checkStopped()
                if (scope.disposed) throw IOException("stopped")
                if (!task.filesOnly && !scope.talk && !scope.gitEnabled)
                    throw yuphy.desktop.domain.bb.BbException(
                        tr(
                            "This reply used Git. Enable Git in Commit before continuing it, or start a new request to work with files only.",
                            "Для этого ответа использовался Git. Чтобы продолжить, включите Git в разделе «Коммит». Для работы только с файлами отправьте новый запрос.",
                        )
                    )
                if (task.filesOnly && !task.mirror)
                    throw yuphy.desktop.domain.bb.BbException(
                        tr(
                            "The selected bb project uses Git. In Settings → bb servers choose the open folder, or enable Git in Commit.",
                            "Выбранный проект bb использует Git. В настройках сервера bb выберите работу с открытой папкой или включите Git в разделе «Коммит».",
                        )
                    )
                val project =
                    if (task.mirror) LocalProjectState.unknown(talk = false)
                    else briefing.projectState()
                question.run(
                    words?.invoke(run.preparation, question),
                    project,
                    briefing.commitTitle(chat, project.branch),
                    briefing.author(),
                    { taskIsSent(chat, answer, server, task) },
                ) {
                    showEvent(run, question, task, it, question.lastSequence)
                }
            }
            scope.ui {
                if (question.model.isNotEmpty()) answer.model = question.model
                if (System.currentTimeMillis() - answer.started > LONG_ANSWER) app.callUser()
                ended(chat, problem)
            }
        }
    }

    /** From now on the task lives without this program. */
    private fun taskIsSent(chat: Chat, answer: Message, server: BbServer, task: BbTask) =
        scope.ui {
            chat.bbTasks[key(selection.server(task.server) ?: server, server)] = task
            task.kept = answer.parts.size
            if (task.notice.isNotEmpty() && task.notice !in answer.notes)
                answer.notes.add(task.notice)
            chats.save(true)
            scope.changed()
        }

    private fun showEvent(
        run: RunningAnswer,
        question: BbTaskRun,
        task: BbTask,
        event: JsonObject,
        sequence: Long,
    ) =
        scope.ui {
            run.builder.beforeBbRecord(sequence)
            if (run.builder.take(event)) {
                val asked = run.message.parts.lastOrNull { it.state == "wait" }
                // "edits, no commands" holds for bb too
                if (task.access == Access.EDIT.id() && asked?.kind == "bb-run") {
                    asked.state = "run"
                    scope.background {
                        question.decide(asked.id, yes = false, grant = false, session = false)
                    }
                } else {
                    chats.save()
                    app.callUser()
                }
            }
            scope.changed()
        }

    private fun problemOf(work: () -> Unit): String? =
        try {
            work()
            null
        } catch (e: Cancel.Cancelled) {
            "stopped"
        } catch (e: IOException) {
            bbProblem(e.message ?: e.toString())
        } catch (e: Exception) {
            app.log("The question to bb failed", e)
            tr("The answer was cut off. Try again.", "Ответ оборвался. Попробуйте ещё раз.")
        }

    private companion object {
        /** The user has probably looked away from an answer that takes longer. */
        const val LONG_ANSWER = 20_000
    }
}

internal fun accessForBb(
    chat: Chat,
    server: BbServer,
    mirror: Boolean,
    earlier: BbTask?,
    default: Access,
    once: Boolean,
): String {
    if (once) return Access.FULL.id()
    if (mirror) return (Access.of(chat.access) ?: default).id()
    val mode = server.chatMode(chat.bbModes).ifEmpty { default.id() }
    // Leaving the flag out of "thread tell" can keep a previous full mode. Old servers
    // may not report what was in effect before it, so ask before commands in that case.
    if (earlier?.access == Access.FULL.id() && server.permissionMode(mode, false).isEmpty())
        return if (earlier.normalMode == "auto") "auto" else "accept-edits"
    return mode
}
