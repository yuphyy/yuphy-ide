// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.chat

import java.io.IOException
import yuphy.desktop.application.Abortable
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.domain.chat.AccessTarget
import yuphy.desktop.domain.chat.Chat
import yuphy.desktop.domain.chat.Message

/** Where the lead agent's tools work, independently of where its model runs. */
enum class WorkPlace {
    COMPUTER,
    CHAT_FILES,
    BB_COMPUTER,
    BB_COPY,
    BB_PROJECT,
    BB_CHAT;

    companion object {
        fun of(talk: Boolean, server: BbServer?, here: Boolean = false): WorkPlace =
            when {
                server == null -> if (talk) CHAT_FILES else COMPUTER
                !talk && server.mirror -> if (here) BB_COMPUTER else BB_COPY
                talk &&
                    (server.mirror ||
                        server.project.isEmpty() ||
                        server.project == BbServer.PERSONAL) -> BB_CHAT
                else -> BB_PROJECT
            }
    }
}

/** An answer that is being made now. */
class RunningAnswer(val message: Message, val place: WorkPlace, val fullOnce: Boolean) {
    val inBb: Boolean
        get() = message.bbTask != null

    val builder = AnswerBuilder(message)
    internal val guidance = Guidance()
    internal var target: AccessTarget? = null
    internal var access = ""
    internal var bbModes: Map<String, String> = emptyMap()

    /** What is waited for; null while the question is being prepared. */
    @Volatile var question: Abortable? = null

    /** The engine does a task that the agent of bb has given to the team. */
    @Volatile var teamTask: Abortable? = null

    internal val preparation = yuphy.engine.common.Cancel()
    @Volatile var stopping = false

    fun stopPreparation() {
        stopping = true
        preparation.cancel()
        guidance.close()
    }

    fun checkStopped() {
        if (stopping) throw IOException("stopped")
    }
}

/** One answer at a time in every chat. */
class RunningAnswers {
    private val byChat = LinkedHashMap<String, RunningAnswer>()

    val all: Collection<RunningAnswer>
        get() = byChat.values

    operator fun get(chat: Chat?): RunningAnswer? = chat?.let { byChat[it.id] }

    operator fun contains(chat: Chat?): Boolean = get(chat) != null

    fun begin(chat: Chat, message: Message, place: WorkPlace, fullOnce: Boolean) =
        RunningAnswer(message, place, fullOnce).also { byChat[chat.id] = it }

    fun end(chat: Chat): RunningAnswer? = byChat.remove(chat.id)
}
