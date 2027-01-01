// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import yuphy.desktop.application.ProjectScope
import yuphy.desktop.application.bb.BbReplyJson
import yuphy.desktop.application.bb.BbTaskRun
import yuphy.desktop.common.tr
import yuphy.desktop.domain.bb.BbReply
import yuphy.desktop.domain.bb.uncertainty
import yuphy.desktop.domain.chat.AnswerPart
import yuphy.desktop.domain.chat.Chat
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.domain.chat.PendingMessage
import yuphy.engine.AgentEngine

/**
 * Each chat queues subsequent messages until the current reply ends.
 *
 * @param branch the branch the project is on now, or an empty string
 * @param filesChanged files of the project may be different now
 */
class Answers
internal constructor(
    private val scope: ProjectScope,
    private val chats: Conversations,
    private val selection: ModelSelection,
    private val draft: MessageDraft,
    commands: ChatCommands,
    private val engine: AgentEngine,
    branch: () -> String,
    private val filesChanged: () -> Unit,
    guard: DispatchCheck,
) {
    internal val running = RunningAnswers()
    internal var continueBound: (() -> Unit)? = null
    val outbox = MessageQueue(scope, chats, draft, selection, ::busy, ::send)
    private val models =
        ModelAnswers(scope, chats, commands, running, engine, branch, ::ended, guard)
    private val bb =
        BbAnswers(scope, chats, selection, commands, running, engine, filesChanged, ::ended)

    /** The open chat waits for its answer. */
    val busy: Boolean
        get() = busy(chats.current)

    val activePlace: WorkPlace?
        get() = running[chats.current]?.place

    val activeFullOnce: Boolean
        get() = running[chats.current]?.fullOnce == true

    val anyBusy: Boolean
        get() = running.all.isNotEmpty()

    fun busy(chat: Chat?): Boolean = chat in running

    /** An agent asks the user something in this chat. */
    fun needsUser(chat: Chat?): Boolean =
        running[chat]?.message?.parts?.any { it.state == "wait" } == true

    /** Messages of the open chat that wait for the end of the answer. */
    val queue: List<PendingMessage>
        get() = outbox.messages

    val pendingGuidance: PendingMessage?
        get() = running[chats.current]?.guidance?.pending

    fun canSteer(message: PendingMessage? = null): Boolean {
        val chat = chats.current ?: return false
        val run = running[chat] ?: return false
        if (
            run.stopping ||
                run.fullOnce ||
                run.target != selection.target(chat) ||
                run.access != chat.access.ifEmpty { scope.services.settings.value.access } ||
                run.bbModes != chat.bbModes ||
                run.guidance.pending != null ||
                needsUser(chat) ||
                editing != null
        )
            return false
        if (message == null && selection.fullOnce || message?.fullOnce != null) return false
        val words = (message?.text ?: draft.text).trim()
        return words.isNotEmpty() &&
            !words.startsWith("/") &&
            (message?.files ?: draft.files).isEmpty()
    }

    fun steer(message: PendingMessage? = null): Boolean {
        val chat = chats.current ?: return false
        val run = running[chat] ?: return false
        if (!canSteer(message)) return false
        if (message != null && !outbox.remove(message)) return false
        val note = message ?: draft.take(draft.text.trim())
        run.guidance.offer(note) {
            // Read the cursor on the watcher thread, before it can poll for the next record.
            val sequence = (run.question as? BbTaskRun)?.lastSequence
            scope.ui {
                if (running[chat] !== run) return@ui
                run.guidance.acknowledge()
                run.message.parts.add(
                    AnswerPart().apply {
                        type = "guidance"
                        bbAfter = sequence
                        text = note.text
                        at = System.currentTimeMillis()
                    }
                )
                chats.save(true)
                scope.changed()
            }
        }
        scope.changed()
        return true
    }

    /** How many agents besides the one of a chat work now. */
    val helpers: Int
        get() =
            running.all.sumOf { r ->
                r.message.parts.count { it.tool == "Agent" && it.state == "run" }
            }

    /** Some answer changes files of the project right here. */
    val changesFiles: Boolean
        get() = running.all.any { !it.inBb || it.message.bbTask?.mirror == true }

    var editing: RequestEdit? = null
        private set

    fun edit(message: Message) {
        val chat = chats.current ?: return
        if (editing != null || message.role != Message.USER || message !in chat.messages) return
        editing = RequestEdit(scope, message)
        scope.changed()
    }

    fun edit(message: PendingMessage) {
        if (editing != null || !outbox.beginEdit(message)) return
        editing = RequestEdit(scope, message.toMessage(), message)
        scope.changed()
    }

    fun cancelEdit() {
        editing?.queued?.let { outbox.finishEdit(it) }
        editing = null
        scope.changed()
    }

    fun sendEdit(edit: RequestEdit): Boolean {
        if (edit !== editing || !edit.ready) return false
        if (edit.queued != null) {
            outbox.finishEdit(edit.queued, edit.draft.take(edit.draft.text.trim()))
            editing = null
            scope.changed()
            return true
        }
        val chat = chats.current ?: return false
        if (!selection.configured) return false
        if (edit.source !in chat.messages) return false
        editing = null
        submit(edit.draft.take(edit.draft.text.trim()))
        return true
    }

    fun submit(text: String, queueOnly: Boolean = false) {
        val words = text.trim()
        if (words.isEmpty() && draft.files.isEmpty()) return
        val message = draft.take(words, selection.takeGrant())
        if (queueOnly) outbox.add(message) else submit(message)
    }

    private fun submit(message: PendingMessage) {
        val chat = chats.current
        if (busy(chat)) outbox.add(message) else send(chat, message)
    }

    /** Work that needs git of this computer: an agent of bb has only a copy of the files. */
    fun submitToLocalModel(text: String) {
        selection.takeGrant()
        selection.useLocalModel()
        submit(text)
    }

    internal fun submitApproved(request: ApprovedRequest, done: (Message, Boolean) -> Unit) =
        editing == null && queue.isEmpty() && models.submitApproved(selection, request, done)

    internal fun submitShared(preview: ContextPreview): Boolean {
        val chat = chats.current ?: return false
        if (busy(chat) || !scope.canRun(chat)) return false
        selection.settle(chat)
        if (!preview.claim(scope, chat, selection, draft)) return false
        send(chat, draft.take(draft.text.trim(), selection.takeGrant()), preview)
        return true
    }

    private fun send(to: Chat?, message: PendingMessage, preview: ContextPreview? = null) {
        val chat =
            to
                ?: Chat().also {
                    it.id = Conversations.newId()
                    selection.writeTo(it)
                    chats.open(it)
                    outbox.began(it)
                }
        if (!scope.canRun(chat)) {
            draft.putBack(listOf(message.withoutGrant()))
            return
        }
        // a chat stays with its provider, whatever becomes the main one later
        selection.settle(chat)
        val server = selection.server(chat.connection)
        val sent =
            if (message.fullOnce != null && message.fullOnce != selection.target(chat)) {
                scope.flash(
                    tr(
                        "The agent changed. Using normal permissions.",
                        "Агент сменился. Действуют обычные права.",
                    )
                )
                message.withoutGrant()
            } else message
        if (server != null) bb.send(chat, sent, server)
        else models.send(chat, sent, preview?.snapshot)
        running[chat]?.let {
            it.target = selection.target(chat)
            it.access = chat.access.ifEmpty { scope.services.settings.value.access }
            it.bbModes = chat.bbModes
        }
        selection.recall()
    }

    /** Takes a waiting message back into the composer. */
    fun unqueue(message: PendingMessage) = outbox.takeBack(message)

    /** bb can accept a task before its first visible step. */
    fun willContinue(answer: Message) = goesOnInBb(answer) || answer.worked

    /** Continues the last answer, or asks for it once more when it has not even begun. */
    fun retry(expected: Message? = null) {
        val chat = chats.current ?: return
        val last = chat.messages.lastOrNull()
        if (scope.taskId != null && last?.bbTask != null) {
            if ((expected == null || last === expected) && !busy(chat)) continueBound?.invoke()
            return
        }
        if (!scope.canRun(chat)) return
        val n = chat.messages.size
        if (busy(chat) || n < 2) return
        val answer = chat.messages[n - 1]
        if (expected != null && answer !== expected) return
        if (answer.analysis)
            return scope.flash(tr("Preview files again.", "Обновите предпросмотр."))
        if (
            answer.bbTask != null &&
                !goesOnInBb(answer) &&
                answer.done &&
                answer.error == null &&
                !answer.stopped
        )
            return
        when {
            goesOnInBb(answer) && scope.taskId == null -> bb.resume(chat, answer)
            answer.worked ->
                send(
                    chat,
                    PendingMessage(
                        tr(
                            "Continue from where you stopped.",
                            "Продолжай с того места, где остановился.",
                        ),
                        emptyList(),
                    ),
                )
            else -> {
                val question = chat.messages[n - 2]
                chat.messages.subList(n - 2, n).clear()
                send(chat, PendingMessage(question.text, emptyList(), question))
            }
        }
    }

    private fun goesOnInBb(answer: Message) = answer.bbTask?.open == true

    /** @param problem what went wrong, for the user */
    internal fun ended(chat: Chat, problem: String?) {
        val run = running.end(chat) ?: return
        val answer = run.message
        if (answer.error == null && !answer.stopped) {
            if (run.stopping && problem != null) answer.stopped = true
            else if (problem != null) answer.error = problem
            else if (!run.builder.finished)
                answer.error =
                    tr("The answer was cut off. Try again.", "Ответ оборвался. Попробуйте ещё раз.")
        }
        answer.finish()
        if (answer.bbTask == null && answer.error == null)
            chat.seen = chat.messages.indexOf(answer) + 1
        chat.updated = System.currentTimeMillis()
        answer.took = chat.updated - answer.started
        chats.save(true)
        outbox.ended(
            chat,
            answer.error == null &&
                !answer.stopped &&
                !run.stopping &&
                answer.bbTask?.worktree.isNullOrBlank(),
            run.guidance.close(),
        )
        filesChanged()
        scope.changed()
    }

    fun stop(chat: Chat? = chats.current) {
        val run = running[chat] ?: return
        if (chat == null || run.stopping) return
        run.stopPreparation()
        run.message.status = tr("Stopping…", "Останавливаю…")
        scope.changed()
        val question = run.question ?: return // the files are still being attached
        val going = { running[chat] === run }
        if (question is BbTaskRun && run.teamTask == null) {
            scope.background({
                if (going()) scope.flash(it)
                question.abort()
            }) {
                question.stop()
            }
        } else {
            scope.background({}) { engine.stop(scope.project, chat.id) }
        }
        scope.later(if (question is BbTaskRun) PATIENCE_WITH_BB else PATIENCE) {
            if (going()) {
                run.teamTask?.abort()
                question.abort()
            }
        }
    }

    fun forget(chat: Chat) {
        if (chat === chats.current) editing = null
        stop(chat)
        outbox.forget(chat)
    }

    /** The user's answer to a request of the agent: "yes", "always" or "no". */
    fun approve(step: AnswerPart, answer: String) {
        val run = running[chats.current] ?: return
        if (
            run.stopping || step.asksForAnswer || step.state != "wait" || step !in run.message.parts
        )
            return
        // a member of the team asks through the engine, also when it works in bb
        if (step.kind.startsWith("bb") && step.parent.isEmpty())
            answerBb(step) {
                it.decide(step.id, answer != "no", step.kind == "bb-grant", answer == "always")
            }
        else answerEngine(step, answer)
    }

    /** A decision is delivered to the waiting agent, outside the normal message queue. */
    fun reply(step: AnswerPart, answers: List<BbReply>) {
        val run = running[chats.current] ?: return
        if (
            run.stopping ||
                !step.asksForAnswer ||
                step.state != "wait" ||
                step !in run.message.parts
        )
            return
        if (step.kind == "question") {
            val reply = answers.singleOrNull() ?: return
            val text = reply.words.trim().ifEmpty { reply.chosen.singleOrNull().orEmpty() }
            if (text.isNotBlank()) answerEngine(step, "reply:" + text)
        } else if (step.parent.isEmpty())
            answerBb(step) { it.reply(step.id, answers, step.kind == "bb-answer") }
        else answerEngine(step, "value:" + BbReplyJson.write(answers))
    }

    private fun answerEngine(step: AnswerPart, answer: String) {
        val chat = chats.current ?: return
        step.state = "run"
        scope.changed()
        scope.background { engine.answer(scope.project, chat.id, step.id, answer) }
    }

    /** The card asks again if the answer did not reach bb. */
    private fun answerBb(step: AnswerPart, tell: (BbTaskRun) -> Unit) {
        val question = running[chats.current]?.question as? BbTaskRun ?: return
        step.state = "run"
        scope.changed()
        scope.background({
            if (step.state == "run") step.state = "wait"
            scope.flash(it)
        }) {
            tell(question)
        }
    }

    /**
     * What was going on when the program has ended is interrupted, but tasks of bb have gone on
     * without it.
     */
    fun restore() {
        val alive = ArrayList<Pair<Chat, Message>>()
        for (chat in chats.all) for (m in chat.messages) if (m.byAgent) {
            if (
                scope.taskId == null &&
                    m.bbTask?.worktree.isNullOrBlank() &&
                    !m.done &&
                    m === chat.messages.last() &&
                    m.bbTask?.let { it.open && selection.server(it.server) != null } == true
            )
                alive.add(chat to m)
            else {
                if (m.bbTask?.worktree?.isNotBlank() == true && m.bbTask?.open == true) {
                    if (m.error == null) m.error = m.bbTask?.uncertainty()
                    m.stopped = false
                } else if (!m.done) m.stopped = true
                m.finish()
            }
        }
        for ((chat, answer) in alive) bb.resume(chat, answer)
    }

    /** bb can continue independently. Reconnect to an open task on restart. */
    fun dispose() {
        val alive =
            running.all
                .filter { it.inBb && it.message.bbTask?.open == true && !it.stopping }
                .map { it.message }
        for (r in running.all) {
            r.preparation.cancel()
            r.teamTask?.abort()
            r.question?.abort()
        }
        for (chat in chats.all) for (m in chat.messages) if (m.byAgent && !m.done && m !in alive) {
            m.stopped = true
            m.finish()
        }
    }

    private companion object {
        /** An agent that does not stop by itself is left after so many milliseconds. */
        const val PATIENCE = 6_000L
        const val PATIENCE_WITH_BB = 20_000L
    }
}
