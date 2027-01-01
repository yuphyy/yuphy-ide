// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import yuphy.desktop.common.tr
import yuphy.desktop.domain.chat.AnswerPart
import yuphy.desktop.domain.chat.Chat
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.domain.chat.TokenUsage
import yuphy.engine.agent.OneModel
import yuphy.engine.common.Cancel
import yuphy.engine.common.Secrecy
import yuphy.engine.llm.AnswerListener
import yuphy.engine.llm.LlmClient
import yuphy.engine.llm.LlmException

/** Local preview and an explicit, isolated send. Never enter the ordinary agent queue. */
internal class AttachmentAnalysis(private val w: Workspace) {
    private val scope = w.scope
    var session: AnalysisSession? = null
        private set

    var evidence = listOf<AnalysisItem>()
        private set

    var plan: OneModel? = null
        private set

    var busy = false
        private set

    var started = false
        private set

    var problem = ""
        private set

    var result = ""
        private set

    var progress = ""
        private set

    private var startedAt = 0L
    private var saved: Message? = null
    val partial
        get() = evidence.any { it.source?.partial() != false }

    val pictures
        get() = evidence.any { it.source?.image() == true }

    fun open(choice: AnalysisChoice = AnalysisChoice()) {
        if (busy) return
        close()
        session = AnalysisSession(w, choice)
        scope.changed()
    }

    fun close() {
        session?.cancel?.cancel()
        session = null
        plan = null
        busy = false
        started = false
        evidence = emptyList()
        problem = ""
        result = ""
        progress = ""
        saved = null
        scope.changed()
    }

    fun prepare() {
        val s = session ?: return
        if (busy || started) return
        plan = null
        problem = s.problem().orEmpty()
        if (problem.isNotEmpty()) {
            scope.changed()
            return
        }
        busy = true
        evidence = emptyList()
        progress = tr("Reading locally…", "Читаю на компьютере…")
        scope.changed()
        scope.execute {
            try {
                val preview =
                    s.prepare { items ->
                        scope.ui {
                            if (s === session && !s.cancel.isCancelled) {
                                evidence = items
                                scope.changed()
                            }
                        }
                    }
                scope.ui {
                    if (s !== session || s.cancel.isCancelled) return@ui
                    busy = false
                    progress = ""
                    if (s.current()) plan = preview else problem = changed()
                    scope.changed()
                }
            } catch (e: Exception) {
                finish(s, if (e is LlmException) e.message.orEmpty() else failure(e))
            }
        }
    }

    fun send(
        confirmedPartial: Boolean = false,
        confirmedImage: Boolean = false,
        confirmedCli: Boolean = false,
    ) {
        val s = session ?: return
        val preview = plan ?: return
        if (
            busy ||
                started ||
                partial && !confirmedPartial ||
                pictures && !confirmedImage ||
                s.cli && !confirmedCli
        )
            return
        if (!s.current() || s.problem() != null) {
            problem = changed()
            plan = null
            scope.changed()
            return
        }
        busy = true
        started = true
        startedAt = System.currentTimeMillis()
        progress = tr("Checking the selection…", "Проверяю выбор…")
        scope.changed()
        scope.execute {
            try {
                val client = LlmClient(w.services.httpClient(), w.services)
                val listener =
                    object : AnswerListener {
                        private var seen = 0

                        override fun text(delta: String) {
                            val before = seen
                            seen += delta.length
                            if (before == 0 || before / 512 != seen / 512)
                                notice(tr("Receiving answer", "Получаю ответ") + " · " + seen)
                        }

                        override fun dropped(what: String) = notice(what)

                        override fun toolStarted(name: String) =
                            notice(tr("Checking read request", "Проверяю запрос чтения"))

                        fun notice(message: String) =
                            scope.ui {
                                if (session === s && busy) {
                                    progress = message
                                    scope.changed()
                                }
                            }
                    }
                val answer = preview.run(client, s.keyed(), listener)
                finish(s, "", answer)
            } catch (e: Exception) {
                finish(s, failure(e))
            }
        }
    }

    private fun changed() =
        tr(
            "Selection changed. Reopen the preview.",
            "Выбор изменился. Откройте предпросмотр заново.",
        )

    private fun failure(e: Exception) =
        when {
            e is Cancel.Cancelled ->
                tr(
                    "Stopped. A request may already be billed.",
                    "Остановлено. Возможен расход за отправленный запрос.",
                )
            e is LlmException && e.kind() == LlmException.Kind.CONFIG && e.status() == 0 ->
                e.message.orEmpty()
            e is LlmException && e.kind() == LlmException.Kind.NETWORK ->
                tr("Connection lost. No automatic retry.", "Связь прервалась. Автоповтора нет.")
            e is LlmException && e.status() > 0 ->
                tr("Provider refused the request", "Провайдер отклонил запрос") +
                    " · HTTP " +
                    e.status()
            else ->
                tr(
                    "Analysis stopped. Check the source, connection and response format.",
                    "Анализ остановлен. Проверьте источник, подключение и формат ответа.",
                )
        }

    private fun finish(s: AnalysisSession, error: String, answer: String = "") =
        scope.ui {
            if (session !== s || !busy) return@ui
            busy = false
            progress = ""
            if (!s.current()) {
                problem = changed()
            } else {
                problem = error
                result = answer
                if (started) record(s, false)
            }
            scope.changed()
        }

    fun stop() {
        val s = session ?: return
        if (!busy) return
        val current = s.current()
        s.cancel.cancel()
        busy = false
        problem = failure(Cancel.Cancelled())
        progress = ""
        if (started && current) record(s, true)
        scope.changed()
    }

    private fun record(s: AnalysisSession, stopped: Boolean) {
        val run = plan ?: return
        val count = run.budget().httpAttempts() + run.budget().launches()
        if (count == 0 || saved != null) return
        val chat =
            w.chat
                ?: Chat().also {
                    it.id = s.id
                    w.selection.writeTo(it)
                    w.conversations.open(it)
                    w.answers.outbox.began(it)
                }
        val question =
            Message().also {
                it.role = Message.USER
                it.analysis = true
                it.text = s.savedQuestion
                it.started = startedAt
            }
        val summary = buildString {
            append(problem.ifBlank { tr("Analysis received", "Анализ получен") })
            append(" · " + (if (s.cli) "CLI" else "HTTP") + " × " + count)
            append(tr(" · Answer coverage unknown", " · Охват ответа неизвестен"))
            evidence
                .mapNotNull { it.source }
                .forEachIndexed { i, source ->
                    if (run.submitted(i))
                        append("\nS" + (i + 1) + " · " + source.name() + " · " + source.address())
                }
        }
        val answer =
            Message().also {
                it.role = Message.ASSISTANT
                it.analysis = true
                it.model = w.selection.modelId
                it.effort = w.selection.effort
                it.started = startedAt
                it.took = System.currentTimeMillis() - startedAt
                it.stopped = stopped
                if (!stopped && problem.isNotEmpty()) it.error = problem
                it.done = true
                it.parts.add(
                    AnswerPart().apply {
                        type = "text"
                        text = summary
                    }
                )
                it.usage =
                    TokenUsage().apply {
                        reported = run.tokens()
                        partial = run.partialUsage()
                        input = run.inputTokens()
                        output = run.outputTokens()
                        window = run.cost().window()
                    }
            }
        saved = answer
        w.conversations.add(chat, question, answer)
        w.conversations.save(true)
        if (result.isNotEmpty()) w.draft.take(s.question)
    }

    /** Only a reviewed text summary can enter display history. Never store the raw exchange. */
    fun keep(summary: String) {
        val message = saved ?: return
        if (summary.isBlank() || result.isEmpty() || w.chat?.messages?.lastOrNull() !== message)
            return
        message.parts.add(
            AnswerPart().apply {
                type = "text"
                text = Secrecy.mask(summary.trim())
            }
        )
        w.conversations.save(true)
        close()
    }
}
