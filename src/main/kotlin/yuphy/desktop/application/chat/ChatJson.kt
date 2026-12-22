package yuphy.desktop.application.chat

import com.google.gson.Gson
import yuphy.desktop.domain.chat.ChatState

/** Chats of a project as they are kept on the disk. */
object ChatJson {
    private val gson = Gson()

    fun read(text: String): ChatState = gson.fromJson(text, ChatState::class.java) ?: ChatState()

    fun write(state: ChatState): String = gson.toJson(state)
}
