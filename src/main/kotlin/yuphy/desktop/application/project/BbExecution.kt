// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import com.google.gson.*
import java.time.Instant
import java.util.Timer
import java.util.TimerTask
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import yuphy.desktop.application.bb.BbTaskRun
import yuphy.desktop.application.bb.BoundThread
import yuphy.desktop.application.chat.RunningAnswer
import yuphy.desktop.application.chat.WorkPlace
import yuphy.desktop.common.tr
import yuphy.desktop.domain.bb.*
import yuphy.desktop.domain.chat.Chat
import yuphy.desktop.domain.chat.Message
import yuphy.engine.common.Cancel
import yuphy.engine.common.Secrecy

/** A bound turn uses the dedicated chat and its existing event builder, queue and stop controls. */
internal class BbExecution(private val workspace: Workspace) {
    private val scope = workspace.scope
    private val app = scope.services
    private val answers = workspace.answers
    private val chats = workspace.conversations

    init {
        answers.continueBound = { resume() }
    }

    private fun available(chat: Chat) =
        chat.id == scope.taskId &&
            !scope.disposed &&
            !chat.archived &&
            !workspace.inUse &&
            answers.queue.isEmpty() &&
            answers.editing == null &&
            !workspace.selection.fullOnce

    fun start(plan: BbDispatch, confirmedMode: String): Boolean {
        val chat = workspace.chat ?: return false
        if (
            !available(chat) ||
                confirmedMode != plan.mode ||
                plan.job.id != chat.id ||
                plan.job.dir != scope.base ||
                !plan.configured(app) ||
                BbDispatch.access(app, chat) != plan.access ||
                workspace.draft.files.isNotEmpty() ||
                chat.messages.any { it.bbTask?.open == true } ||
                !plan.claim() ||
                !active.add(scope.base)
        )
            return false
        val request =
            Message().apply {
                role = Message.USER
                text = plan.prompt
            }
        val answer =
            Message().apply {
                role = Message.ASSISTANT
                by = Secrecy.mask(plan.server.title)
                model = Secrecy.mask(plan.server.pick)
                effort = plan.server.effort
                started = System.currentTimeMillis()
                bbTask = plan.receipt()
            }
        chats.add(chat, request, answer)
        startTurn(chat, answer, plan)
        return true
    }

    fun resume(): Boolean {
        val chat = workspace.chat ?: return false
        val answer = chat.messages.lastOrNull() ?: return false
        val task = answer.bbTask ?: return false
        if (
            !available(chat) ||
                BbDispatch.access(app, chat) == null ||
                !task.open ||
                task.worktree != chat.id ||
                !task.dispatched ||
                !BoundThread.validId(task.thread) ||
                !active.add(scope.base)
        )
            return false
        answer.error = null
        answer.stopped = false
        answer.done = false
        startTurn(chat, answer, null)
        return true
    }

    /** Only a human who has checked bb can unlock an unconfirmed external effect. */
    fun release(expected: String): Boolean {
        val chat = workspace.chat ?: return false
        val answer = chat.messages.lastOrNull() ?: return false
        val task = answer.bbTask ?: return false
        if (
            !available(chat) || task.worktree != chat.id || !task.open || task.execution != expected
        )
            return false
        task.open = false
        answer.error =
            tr(
                "Monitoring closed manually. Result unverified.",
                "Наблюдение закрыто вручную. Результат не проверен.",
            )
        answer.finish()
        chats.save(true)
        scope.changed()
        return true
    }

    private fun startTurn(chat: Chat, answer: Message, plan: BbDispatch?) {
        val task = checkNotNull(answer.bbTask)
        val run = answers.running.begin(chat, answer, WorkPlace.BB_COMPUTER, false)
        if (plan == null) run.builder.replayBb(0)
        answer.status = tr("Checking bb workspace…", "Проверяю рабочую папку bb…")
        answer.since = System.currentTimeMillis()
        val copy = Gson().fromJson(Gson().toJson(task), BbTask::class.java)
        val access = BbDispatch.access(app, chat)
        scope.changed()
        scope.execute {
            val failure =
                runCatching {
                        val order =
                            plan
                                ?: BbDispatch.restore(
                                    app,
                                    copy,
                                    checkNotNull(access) { BbDispatch.changed },
                                    Cancel(),
                                )
                        perform(chat, run, copy, order, plan != null)
                    }
                    .exceptionOrNull()
            active.remove(scope.base)
            scope.ui {
                if (answers.running[chat] !== run) return@ui
                task.checked = Instant.now().toString()
                task.open = failure != null && task.dispatched
                if (failure != null) {
                    val reason =
                        when {
                            failure is IllegalStateException && !failure.message.isNullOrBlank() ->
                                Secrecy.mask(failure.message.orEmpty()).take(260)
                            else ->
                                tr(
                                    "Could not verify the bb response.",
                                    "Не удалось проверить ответ bb.",
                                )
                        }
                    if (task.open) {
                        answer.stopped = false
                        answer.error = reason + " " + task.uncertainty()
                    } else if (run.stopping) answer.stopped = true
                    else
                        answer.error =
                            reason + " " + tr("Nothing was sent.", "Ничего не отправлено.")
                }
                answers.ended(chat, null)
            }
        }
    }

    private fun perform(
        chat: Chat,
        run: RunningAnswer,
        copy: BbTask,
        plan: BbDispatch,
        starting: Boolean,
    ) {
        val saved = checkNotNull(run.message.bbTask)
        val question = BbTaskRun(app, plan.server, copy)
        val timer = Timer(true)
        run.question = question
        val bound =
            BoundThread(plan.server, copy, plan.binding.server) { cancel ->
                val sending = starting && copy.thread.isEmpty()
                plan.verify(app, cancel, sending)
                onWindow {
                    check(
                        workspace.chat === chat &&
                            answers.running[chat] === run &&
                            !chat.archived &&
                            chat.messages.lastOrNull() === run.message &&
                            BbDispatch.access(app, chat) == plan.access &&
                            plan.configured(app) &&
                            (!sending ||
                                (!run.stopping &&
                                    workspace.draft.files.isEmpty() &&
                                    !workspace.selection.fullOnce))
                    ) {
                        BbDispatch.changed
                    }
                }
            }
        try {
            timer.schedule(
                object : TimerTask() {
                    override fun run() = question.abort()
                },
                MAX_WATCH_MS,
            )
            run.checkStopped()
            question.runBound(
                bound,
                if (starting) plan.prompt else null,
                {
                    checkpoint {
                        run.checkStopped()
                        check(
                            plan.configured(app) &&
                                BbDispatch.access(app, chat) == plan.access &&
                                !workspace.selection.fullOnce &&
                                workspace.draft.files.isEmpty()
                        ) {
                            BbDispatch.changed
                        }
                        saved.open = true
                        saved.dispatched = true
                        saved.checked = Instant.now().toString()
                    }
                    run.checkStopped()
                },
                { id ->
                    checkpoint {
                        saved.thread = id
                        saved.evidence = plan.stamp(saved)
                        saved.checked = Instant.now().toString()
                    }
                },
            ) { event ->
                val sequence = question.lastSequence
                val clean = masked(event).asJsonObject
                onWindow {
                    check(answers.running[chat] === run)
                    run.builder.beforeBbRecord(sequence)
                    val asks = run.builder.take(clean)
                    if (sequence > saved.last) {
                        saved.last = sequence
                        chats.save()
                    }
                    if (asks) app.callUser()
                    scope.changed()
                }
            }
        } finally {
            timer.cancel()
            question.abort()
        }
    }

    private fun checkpoint(update: () -> Unit) {
        val save = onWindow {
            update()
            chats.checkpoint()
        }
        check(save()) {
            tr(
                "Cannot save the bb task. Check local storage.",
                "Не удалось сохранить задачу bb. Проверьте хранилище.",
            )
        }
    }

    // A bounded hand-off prevents unbounded event queues, including during replay.
    private fun <T> onWindow(block: () -> T): T {
        check(!scope.disposed)
        val reply = CompletableFuture<Result<T>>()
        scope.ui { if (!reply.isDone) reply.complete(runCatching(block)) }
        try {
            return reply.get(10, TimeUnit.SECONDS).getOrThrow()
        } finally {
            reply.cancel(false)
        }
    }

    private fun masked(value: JsonElement): JsonElement =
        when {
            value.isJsonArray -> JsonArray().apply { value.asJsonArray.forEach { add(masked(it)) } }
            value.isJsonObject ->
                JsonObject().apply {
                    value.asJsonObject.entrySet().forEach { add(it.key, masked(it.value)) }
                }
            value.isJsonPrimitive && value.asJsonPrimitive.isString ->
                JsonPrimitive(Secrecy.mask(value.asString))
            else -> value
        }

    private companion object {
        val active = ConcurrentHashMap.newKeySet<java.nio.file.Path>()
        const val MAX_WATCH_MS = 30 * 60_000L
    }
}
