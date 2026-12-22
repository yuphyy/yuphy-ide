package yuphy.desktop.application.chat

import java.io.IOException
import yuphy.desktop.application.Abortable
import yuphy.desktop.domain.chat.Chat
import yuphy.desktop.domain.chat.Message

/** An answer that is being made now. */
class RunningAnswer(
    val message: Message,
    /** An agent of bb works on it, on another computer. */
    val inBb: Boolean,
) {
    val builder = AnswerBuilder(message)

    /** What is waited for; null while the question is being prepared. */
    @Volatile var question: Abortable? = null

    /** The engine does a task that the agent of bb has given to the team. */
    @Volatile var teamTask: Abortable? = null

    @Volatile var stopping = false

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

    fun begin(chat: Chat, message: Message, inBb: Boolean) =
        RunningAnswer(message, inBb).also { byChat[chat.id] = it }

    fun end(chat: Chat): RunningAnswer? = byChat.remove(chat.id)
}
